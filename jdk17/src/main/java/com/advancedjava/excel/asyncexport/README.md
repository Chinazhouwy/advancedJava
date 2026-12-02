# 异步 Excel 导出示例

普通 Java package，与其他练习共用根 Maven 项目；不是子模块。需要 JDK 17+（还需满足仓库其余依赖的 JDK 要求）。从仓库根目录执行：

```bash
mvn -pl jdk17 compile exec:java -Dexec.mainClass=com.advancedjava.excel.asyncexport.ExportApplication
mvn -pl jdk17 test -Dtest=ExportIntegrationTest
```

默认监听 `127.0.0.1:8087`，本地 H2 数据保存在 `./data/exportdb`，导出文件在 `./data/nas`；测试使用内存 H2 和 `target/async-excel-export/test-nas`。仅支持单实例，不需要外部数据库、Redis、AI API 或 Seata 服务。

入口只显式导入本包组件和 Web/JDBC 等必要自动配置，不扫描其他 demo。启动及测试只加载独立的[配置](../../../../../resources/async-excel-export/application.yml)，SQL 初始化明确指向独立的[schema](../../../../../resources/async-excel-export/schema.sql)，不改变根 application.yml。命令行可覆盖配置，例如 `-Dexec.args="--server.port=8088"`。

```bash
# 小请求直接返回 xlsx（默认阈值 1000 行）
curl -H 'Content-Type: application/json' -d '{"tenantId":1,"fromId":1,"toId":10}' http://127.0.0.1:8087/exports -o orders.xlsx
# 大请求返回 HTTP 202 和 taskId
curl -H 'Content-Type: application/json' -d '{"tenantId":1,"fromId":1,"toId":20000}' http://127.0.0.1:8087/exports
# 查询 /exports/{taskId}，SUCCESS 后下载 /exports/{taskId}/file
```

保留原示例的同步/异步分流、持久化分片任务、有界线程池、游标分页、重试与重启恢复、JSONL 分片和 SXSSF 顺序合并行为。源数据假设插入后不变；启动恢复要求旧进程已退出。不是多实例生产调度系统。

测试覆盖小请求、异步分片顺序/去重、空租户、无效范围，以及真实 HTTP 导出和应用配置隔离。根测试依赖保留 Vintage 引擎，避免引入 JUnit 5 后遗漏原有 JUnit 4 测试。
