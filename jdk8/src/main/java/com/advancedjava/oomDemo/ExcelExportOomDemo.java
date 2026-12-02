package com.advancedjava.oomDemo;

import com.advancedjava.oomDemo.model.Order;
import com.advancedjava.oomDemo.model.OrderItem;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Excel 批量导出导致 OOM —— 复刻真实线上事故。
 *
 * <p>场景来源：运营在后台点「导出物流查询结果」，40 万行数据，
 * 堆峰值 1.8GB，直接 {@code java.lang.OutOfMemoryError: Java heap space}，
 * 「导出按钮点一次崩一次」。
 *
 * <p><b>为什么这个场景值得单独拿出来讲</b>：它不是简单的"对象忘了释放"，
 * 而是<b>三段合理代码叠加</b>造成的，每一段单独看都没错：
 *
 * <pre>
 *   ① SELECT * 全量查询      ->  40 万个实体对象常驻堆里
 *   ② new XSSFWorkbook()     ->  POI 的 XSSF 是 DOM 模型，
 *                                每一行、每一个单元格都在内存里建对象树
 *   ③ workbook.write(os)     ->  写出时还要再扩容一次内部字节缓冲
 *
 *   ① + ② + ③ 同时存在于一个请求的生命周期内 = OOM
 * </pre>
 *
 * <p><b>复现方式（JDK8 + CMS，重点观察 Full GC）</b>：
 *
 * <pre>
 * ./scripts/reproduce-excel-oom.sh 250000 512m
 * </pre>
 *
 * <p><b>看点</b>：
 * <ol>
 *   <li>导出过程中老年代单调上涨，CMS 从"偶尔一次"变成"几乎停不下来"；</li>
 *   <li>大概率出现 {@code Concurrent Mode Failure} 或 {@code Promotion Failed} —— 这才是
 *       CMS 下 Full GC 最常见、也最伤性能的两个真凶（不是"堆满了"）；</li>
 *   <li>OOM 后把 heap dump 丢进 MAT，能看到两条清晰的支配链：
 *       {@code ArrayList → Order}（自己的全量查询结果）和
 *       {@code XSSFWorkbook → XSSFSheet → XSSFRow → XSSFCell}（POI 的 DOM 树）。</li>
 * </ol>
 *
 * <p><b>修复方向</b>（对应真实事故的改法）：
 * <ul>
 *   <li>查询改主键游标分页（{@code WHERE id > lastId ORDER BY id LIMIT 2000}），
 *       别用 {@code LIMIT offset, size}，翻到后面会全表扫；</li>
 *   <li>写入换 {@code SXSSFWorkbook}（SAX 式滑动窗口），内存只保留窗口内的行；</li>
 *   <li>导出任务别在 Web 请求线程里同步跑，异步 + 落文件 + 下载链接；</li>
 *   <li>并发导出要限流，否则几个大导出同时跑，谁也活不下来。</li>
 * </ul>
 */
public final class ExcelExportOomDemo {

    private static final int MB = 1024 * 1024;

    /** 表头，同时也是导出列的定义。 */
    private static final String[] COLUMNS = {
            "订单号", "用户ID", "收货地址", "件数", "金额(元)",
            "订单状态", "备注", "创建时间", "主商品", "优惠ID"
    };

    /** 收货地址池 —— 真实数据里地址重复率高，POI 共享字符串表能省一部分。 */
    private static final String[] ADDRESS_POOL = {
            "浙江省杭州市余杭区文一西路969号", "广东省深圳市南山区科技园南路55号",
            "北京市海淀区中关村大街1号", "上海市浦东新区张江高科技园区博云路2号",
            "江苏省南京市玄武区珠江路1号", "四川省成都市高新区天府大道中段1号",
            "湖北省武汉市洪山区珞喻路1037号", "陕西省西安市雁塔区高新路25号"
    };

    private static final String[] SKU_POOL = {
            "小米移动电源3 10000mAh", "罗技M330静音鼠标", "得力A4复印纸70g",
            "南极人纯棉四件套", "飞利浦电动牙刷HX3216", "安佳全脂牛奶1L"
    };

    private static final String[] STATUS_POOL = {"CREATED", "PAID", "SHIPPED", "DELIVERED", "CLOSED"};

    private static final String[] REMARK_POOL = {
            "", "", "", "尽快发货", "工作日送达，周末家中无人", "需要发票", "请放快递柜"
    };

    private ExcelExportOomDemo() {
    }

    public static void main(String[] args) throws Exception {
        int rowCount = args.length > 0 ? Integer.parseInt(args[0]) : 250000;
        String outputPath = args.length > 1 ? args[1] : "logs/oom/export.xlsx";
        boolean stylePerRow = args.length > 2 && "style-per-row".equals(args[2]);

        System.out.println("================ Excel 导出 OOM 复现 ================");
        System.out.printf("目标行数 : %d%n", rowCount);
        System.out.printf("输出文件 : %s%n", outputPath);
        System.out.printf("逐行建样式: %s%n", stylePerRow ? "是（经典反模式，见下方说明）" : "否");
        printHeap("JVM 启动");

        // ================= 雷 ①：SELECT * 全量查询 =================
        long t0 = System.currentTimeMillis();
        List<Order> orders = queryAllOrders(rowCount);
        System.out.printf("%n[1/3] SELECT * 全量查询完成：%d 行，耗时 %d ms%n",
                orders.size(), System.currentTimeMillis() - t0);
        printHeap("全量查询后");

        // ================= 雷 ②：XSSFWorkbook 在内存构建整棵树 =================
        long t1 = System.currentTimeMillis();
        XSSFWorkbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet("订单导出");

        CellStyle headerStyle = buildHeaderStyle(workbook);
        CellStyle bodyStyle = stylePerRow ? null : buildBodyStyle(workbook);

        Row header = sheet.createRow(0);
        for (int c = 0; c < COLUMNS.length; c++) {
            Cell cell = header.createCell(c);
            cell.setCellValue(COLUMNS[c]);
            cell.setCellStyle(headerStyle);
        }

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        for (int i = 0; i < orders.size(); i++) {
            Order order = orders.get(i);
            Row row = sheet.createRow(i + 1);

            row.createCell(0).setCellValue(order.getOrderNo());
            row.createCell(1).setCellValue(order.getUserId());
            row.createCell(2).setCellValue(order.getReceiverAddress());
            row.createCell(3).setCellValue(totalQuantity(order));
            row.createCell(4).setCellValue(order.getAmountFen() / 100.0);
            row.createCell(5).setCellValue(order.getStatus());
            row.createCell(6).setCellValue(order.getRemark());
            row.createCell(7).setCellValue(sdf.format(new Date(order.getCreateTime())));
            row.createCell(8).setCellValue(firstSkuName(order));
            row.createCell(9).setCellValue(firstPromotionId(order));

            if (stylePerRow) {
                // 经典反模式：每行都 createCellStyle()。
                // POI 的 CellStyle 是 workbook 级别的对象，不是行级别的，
                // 这么写会产生几十万个 XSSFCellStyle，并且每个都挂进 workbook 的 stylesSource，
                // 即使这行数据已经不需要了也回收不掉。
                for (int c = 0; c < COLUMNS.length; c++) {
                    row.getCell(c).setCellStyle(workbook.createCellStyle());
                }
            } else {
                for (int c = 0; c < COLUMNS.length; c++) {
                    row.getCell(c).setCellStyle(bodyStyle);
                }
            }

            if ((i + 1) % 50000 == 0) {
                System.out.printf("      已写入 %d / %d 行%n", i + 1, orders.size());
                printHeap("写入中");
            }
        }
        System.out.printf("%n[2/3] workbook DOM 树构建完成，耗时 %d ms%n", System.currentTimeMillis() - t1);
        printHeap("DOM 树构建后");

        // ================= 雷 ③：一次性写出（还多复制一份字节） =================
        long t2 = System.currentTimeMillis();
        // 真实系统里几乎都这么写，理由听起来都很正当：
        //   - 想先算出文件大小，好给前端一个进度条；
        //   - 想先校验再决定是否直接塞进 HTTP response；
        //   - 图省事，一步写到 response 流里怕出错没法重试。
        // 代价是：整个 xlsx 的字节数组在堆里又完整存在一份。
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(16 * MB);
        workbook.write(buffer);
        byte[] bytes = buffer.toByteArray();
        printHeap("写出到内存缓冲后");

        try (OutputStream os = new FileOutputStream(outputPath)) {
            os.write(bytes);
        }
        workbook.close();
        System.out.printf("%n[3/3] 写出完成，耗时 %d ms，文件大小 %d bytes%n",
                System.currentTimeMillis() - t2, bytes.length);
        printHeap("导出结束");
        System.out.println("导出成功（如果这里没 OOM，说明行数还不够，加大行数或调小 -Xmx 再试）");
    }

    // ------------------------------------------------------------------
    // 模拟数据访问层
    // ------------------------------------------------------------------

    /**
     * 模拟 {@code SELECT * FROM orders} 全量查询。
     *
     * <p>真实事故里这一步常由 MyBatis/JdbcTemplate 完成，
     * 返回的是完整实体列表，几十万个对象在此期间全部可达。
     */
    private static List<Order> queryAllOrders(int count) {
        List<Order> orders = new ArrayList<Order>(count);
        long now = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            String orderNo = "SO" + (202600000000L + i);
            long userId = 100000L + (i % 5000);
            int itemCount = 1 + (i % 4);
            long amount = 0L;

            Order order = new Order(
                    orderNo,
                    userId,
                    0L,
                    now - (i % 2592000) * 1000L,
                    ADDRESS_POOL[i % ADDRESS_POOL.length],
                    REMARK_POOL[i % REMARK_POOL.length]);

            for (int k = 0; k < itemCount; k++) {
                String skuName = SKU_POOL[(i + k) % SKU_POOL.length];
                long price = 1000L + ((i + k) % 50) * 500L;
                OrderItem item = new OrderItem(
                        "SKU" + ((i + k) % 200),
                        skuName,
                        1 + ((i + k) % 3),
                        price,
                        "PROMO" + ((i + k) % 20));
                order.addItem(item);
                amount += price;
            }
            order.setStatus(STATUS_POOL[i % STATUS_POOL.length]);
            order.addTrace("CREATE");
            order.addTrace("PAY");
            orders.add(order);
        }
        return orders;
    }

    private static int totalQuantity(Order order) {
        int q = 0;
        for (OrderItem item : order.getItems()) {
            q += item.getQuantity();
        }
        return q;
    }

    private static String firstSkuName(Order order) {
        return order.getItems().isEmpty() ? "" : order.getItems().get(0).getSkuName();
    }

    private static String firstPromotionId(Order order) {
        return order.getItems().isEmpty() ? "" : order.getItems().get(0).getPromotionId();
    }

    // ------------------------------------------------------------------
    // 样式
    // ------------------------------------------------------------------

    /** 正确做法：workbook 级别只建一次表头样式，所有表头单元格复用。 */
    private static CellStyle buildHeaderStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    /** 正确做法：正文字体样式同样只建一次。 */
    private static CellStyle buildBodyStyle(XSSFWorkbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setFontHeightInPoints((short) 10);
        style.setFont(font);
        return style;
    }

    // ------------------------------------------------------------------
    // 观测辅助
    // ------------------------------------------------------------------

    /** 打印当前堆占用，方便和 GC 日志的时间线对上。 */
    private static void printHeap(String stage) {
        Runtime rt = Runtime.getRuntime();
        long max = rt.maxMemory();
        long used = rt.totalMemory() - rt.freeMemory();
        System.out.printf("    [%-12s] 已用堆 %5d MB / %5d MB (%5.1f%%)%n",
                stage, used / MB, max / MB, max == 0 ? 0.0 : 100.0 * used / max);
    }
}
