package com.advancedjava.excel.asyncexport;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

@Service
public class ExportService {
    private static final Logger log = LoggerFactory.getLogger(ExportService.class);
    private static final int MAX_ATTEMPTS = 3;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final Path root;
    private final long threshold, span, retryDelay;
    private final int pageSize, sampleRows;
    private final ThreadPoolExecutor workers, mergers;
    // Demo intentionally supports ONE application instance, with a separate sync admission gate.
    private final Semaphore syncGate = new Semaphore(2);
    private volatile boolean ready;

    public record Filter(@NotNull @Min(1) Long tenantId,
                         @NotNull @Min(1) Long fromId,
                         @NotNull @Min(1) Long toId) { }
    public record OrderRow(long id, String customer, BigDecimal amount) { }
    public record Submission(boolean synchronous, String taskId, Path file) { }
    public record Progress(String id, String status, long expectedRows, int totalShards,
                           long completedShards, long completedRows, String error, String downloadUrl) { }
    private record Detail(String id, String taskId, int shardNo, String filter,
                          long lower, long upper, int attempts) { }
    private record Task(String id, long expectedRows, int mergeAttempts) { }

    public ExportService(JdbcTemplate db, TransactionTemplate tx, ObjectMapper json,
                         @Value("${export.nas-root}") String root,
                         @Value("${export.sync-threshold}") long threshold,
                         @Value("${export.shard-id-span}") long span,
                         @Value("${export.page-size}") int pageSize,
                         @Value("${export.worker-threads}") int threads,
                         @Value("${export.queue-capacity}") int queue,
                         @Value("${export.retry-delay-ms}") long retryDelay,
                         @Value("${export.sample-rows}") int sampleRows) {
        if (threshold < 0 || span <= 0 || pageSize <= 0 || retryDelay < 0)
            throw new IllegalArgumentException("Invalid export configuration");
        this.db = db; this.tx = tx; this.json = json;
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.threshold = threshold; this.span = span; this.pageSize = pageSize;
        this.retryDelay = retryDelay; this.sampleRows = sampleRows;
        this.workers = pool(threads, queue, "export-query-");
        this.mergers = pool(1, 2, "export-merge-");
    }

    private static ThreadPoolExecutor pool(int threads, int queue, String prefix) {
        var sequence = new java.util.concurrent.atomic.AtomicInteger();
        return new ThreadPoolExecutor(threads, threads, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queue), r -> new Thread(r, prefix + sequence.incrementAndGet()),
                new ThreadPoolExecutor.AbortPolicy());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() throws IOException {
        Files.createDirectories(root);
        if (db.queryForObject("SELECT COUNT(*) FROM demo_order", Long.class) == 0 && sampleRows > 0) {
            tx.executeWithoutResult(s -> {
                List<Object[]> rows = new ArrayList<>();
                for (int i = 1; i <= sampleRows; i++) {
                    rows.add(new Object[]{(long)i, 1L, "客户-" + i, BigDecimal.valueOf(i, 2)});
                    if (rows.size() == 500) {
                        db.batchUpdate("INSERT INTO demo_order VALUES (?,?,?,?)", rows); rows.clear();
                    }
                }
                if (!rows.isEmpty()) db.batchUpdate("INSERT INTO demo_order VALUES (?,?,?,?)", rows);
            });
        }
        // Crash recovery is valid ONLY when the previous process is gone and no second instance exists.
        // A crashed attempt still consumes its attempt budget; recovery never silently resets attempts.
        db.update("UPDATE export_detail SET status=CASE WHEN attempts>=? THEN 'FAILED' ELSE 'PENDING' END, " +
                "error_message='Previous process interrupted',next_run_at=CURRENT_TIMESTAMP " +
                "WHERE status='RUNNING'", MAX_ATTEMPTS);
        db.update("UPDATE export_task SET status=CASE WHEN merge_attempts>=? THEN 'FAILED' ELSE 'RUNNING' END, " +
                "error_message='Previous merge interrupted',next_run_at=CURRENT_TIMESTAMP " +
                "WHERE status='MERGING'", MAX_ATTEMPTS);
        ready = true;
    }

    public Submission submit(Filter f) throws IOException {
        validate(f);
        String condition = "tenant_id=? AND id>=? AND id<=?";
        Long high = db.queryForObject("SELECT MAX(id) FROM demo_order WHERE " + condition,
                Long.class, f.tenantId(), f.fromId(), f.toId());
        long maxId = high == null ? f.fromId() - 1 : high;
        long count = db.queryForObject("SELECT COUNT(*) FROM demo_order WHERE " + condition,
                Long.class, f.tenantId(), f.fromId(), maxId);
        if (count <= threshold) {
            if (!syncGate.tryAcquire()) throw new RejectedExecutionException("同步导出繁忙，请稍后重试");
            Path file = Files.createTempFile(root, "sync-", ".xlsx");
            try (ExcelSink excel = new ExcelSink()) {
                scan(f, f.fromId() - 1, maxId, excel::append);
                excel.write(file);
                return new Submission(true, null, file);
            } catch (Exception e) {
                Files.deleteIfExists(file);
                throw e;
            } finally { syncGate.release(); }
        }
        long width = maxId - f.fromId() + 1;
        long number = (width - 1) / span + 1;
        if (number > 10000) throw new IllegalArgumentException("分片超过10000，请缩小范围或增大分片ID跨度");
        String id = UUID.randomUUID().toString();
        String filter = json.writeValueAsString(f);
        tx.executeWithoutResult(s -> {
            db.update("INSERT INTO export_task(id,filter_json,snapshot_max_id,expected_rows,total_shards,status," +
                            "next_run_at,created_at,updated_at) VALUES (?,?,?,?,?,'PENDING',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                    id, filter, maxId, count, (int)number);
            long lower = f.fromId() - 1;
            for (int i = 0; i < number; i++) {
                long upper = lower + Math.min(span, maxId - lower);
                db.update("INSERT INTO export_detail(id,task_id,shard_no,filter_json,lower_exclusive,upper_inclusive," +
                                "status,next_run_at,updated_at) VALUES (?,?,?,?,?,?,'PENDING',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                        UUID.randomUUID().toString(), id, i, filter, lower, upper);
                lower = upper;
            }
        });
        // No in-memory callback is needed for durability: the scheduler sees committed PENDING rows.
        return new Submission(false, id, null);
    }

    private void validate(Filter f) {
        if (f == null || f.tenantId() == null || f.fromId() == null || f.toId() == null ||
                f.tenantId() < 1 || f.fromId() < 1 || f.toId() < f.fromId())
            throw new IllegalArgumentException("tenantId/fromId 必须大于0，toId必须不小于fromId");
    }

    @Scheduled(fixedDelayString = "${export.poll-ms}")
    public void dispatch() {
        if (!ready) return;
        try {
            dispatchQueries();
            dispatchMerges();
        } catch (Exception e) { log.error("Export dispatcher error; will retry on next tick", e); }
    }

    private void dispatchQueries() {
        List<Detail> candidates = db.query("SELECT d.* FROM export_detail d JOIN export_task t ON t.id=d.task_id " +
                        "WHERE d.status='PENDING' AND d.next_run_at<=CURRENT_TIMESTAMP " +
                        "AND t.status IN ('PENDING','RUNNING') ORDER BY t.created_at,d.shard_no LIMIT 16",
                (rs,n) -> new Detail(rs.getString("id"), rs.getString("task_id"), rs.getInt("shard_no"),
                        rs.getString("filter_json"), rs.getLong("lower_exclusive"),
                        rs.getLong("upper_inclusive"), rs.getInt("attempts")));
        for (Detail d : candidates) {
            int changed = db.update("UPDATE export_detail SET status='RUNNING',attempts=attempts+1," +
                    "updated_at=CURRENT_TIMESTAMP WHERE id=? AND status='PENDING'", d.id());
            if (changed == 0) continue;
            db.update("UPDATE export_task SET status='RUNNING',updated_at=CURRENT_TIMESTAMP WHERE id=? AND status='PENDING'", d.taskId());
            try {
                CompletableFuture.runAsync(() -> exportPart(d), workers)
                        .whenComplete((ignored, error) -> {
                            if (error != null) log.error("Unexpected worker failure for {}", d.id(), error);
                        });
            } catch (RejectedExecutionException rejected) {
                // Queue is full: do NOT lose the persisted task or count this as a business failure.
                db.update("UPDATE export_detail SET status='PENDING',attempts=attempts-1 WHERE id=? AND status='RUNNING'", d.id());
                break;
            }
        }
    }

    private void exportPart(Detail d) {
        Path tmp = root.resolve(d.taskId()).resolve("part-" + d.shardNo() + ".jsonl.tmp");
        Path target = tmp.resolveSibling("part-" + d.shardNo() + ".jsonl");
        try {
            Files.createDirectories(tmp.getParent());
            Filter filter = json.readValue(d.filter(), Filter.class);
            long[] count = {0};
            try (BufferedWriter out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                scan(filter, d.lower(), d.upper(), row -> {
                    try { out.write(json.writeValueAsString(row)); out.newLine(); count[0]++; }
                    catch (IOException e) { throw new UncheckedIOException(e); }
                });
            }
            publish(tmp, target);
            db.update("UPDATE export_detail SET status='SUCCESS',row_count=?,file_path=?,error_message=NULL," +
                    "updated_at=CURRENT_TIMESTAMP WHERE id=? AND status='RUNNING'", count[0], target.toString(), d.id());
        } catch (Exception e) {
            log.warn("Shard {} failed", d.id(), e);
            db.update("UPDATE export_detail SET status=?,error_message=?,next_run_at=?,updated_at=CURRENT_TIMESTAMP " +
                            "WHERE id=? AND status='RUNNING'",
                    d.attempts() + 1 >= MAX_ATTEMPTS ? "FAILED" : "PENDING", message(e), later(), d.id());
        } finally { deleteQuietly(tmp); }
    }

    private void dispatchMerges() {
        db.update("UPDATE export_task SET status='FAILED',error_message='分片重试耗尽，请检查明细表',updated_at=CURRENT_TIMESTAMP " +
                "WHERE status IN ('PENDING','RUNNING') AND EXISTS " +
                "(SELECT 1 FROM export_detail d WHERE d.task_id=export_task.id AND d.status='FAILED')");
        List<Task> tasks = db.query("SELECT t.* FROM export_task t WHERE t.status='RUNNING' " +
                        "AND t.next_run_at<=CURRENT_TIMESTAMP AND NOT EXISTS " +
                        "(SELECT 1 FROM export_detail d WHERE d.task_id=t.id AND d.status<>'SUCCESS') LIMIT 4",
                (rs,n) -> new Task(rs.getString("id"), rs.getLong("expected_rows"), rs.getInt("merge_attempts")));
        for (Task t : tasks) {
            if (db.update("UPDATE export_task SET status='MERGING',merge_attempts=merge_attempts+1 " +
                    "WHERE id=? AND status='RUNNING'", t.id()) == 0) continue;
            try { mergers.execute(() -> merge(t)); }
            catch (RejectedExecutionException e) {
                db.update("UPDATE export_task SET status='RUNNING',merge_attempts=merge_attempts-1 WHERE id=? AND status='MERGING'", t.id());
                break;
            }
        }
    }

    private void merge(Task t) {
        Path target = root.resolve(t.id()).resolve("result.xlsx");
        Path tmp = target.resolveSibling("result.xlsx.tmp");
        try (ExcelSink excel = new ExcelSink()) {
            List<String> parts = db.queryForList("SELECT file_path FROM export_detail WHERE task_id=? " +
                    "AND status='SUCCESS' ORDER BY shard_no", String.class, t.id());
            long count = 0;
            for (String part : parts) {
                try (BufferedReader in = Files.newBufferedReader(Path.of(part), StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = in.readLine()) != null) {
                        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Merge interrupted");
                        excel.append(json.readValue(line, OrderRow.class)); count++;
                    }
                }
            }
            if (count != t.expectedRows()) throw new IOException("行数不一致: expected=" + t.expectedRows() + ", actual=" + count);
            excel.write(tmp);
            publish(tmp, target);
            db.update("UPDATE export_task SET status='SUCCESS',file_path=?,error_message=NULL,updated_at=CURRENT_TIMESTAMP " +
                    "WHERE id=? AND status='MERGING'", target.toString(), t.id());
        } catch (Exception e) {
            log.warn("Merge {} failed", t.id(), e);
            db.update("UPDATE export_task SET status=?,error_message=?,next_run_at=?,updated_at=CURRENT_TIMESTAMP " +
                            "WHERE id=? AND status='MERGING'",
                    t.mergeAttempts() + 1 >= MAX_ATTEMPTS ? "FAILED" : "RUNNING", message(e), later(), t.id());
        } finally { deleteQuietly(tmp); }
    }

    private void scan(Filter filter, long lower, long upper, Consumer<OrderRow> consumer) {
        long cursor = lower;
        while (cursor < upper) {
            if (Thread.currentThread().isInterrupted()) throw new CancellationException("Query interrupted");
            List<OrderRow> page = db.query("SELECT id,customer,amount FROM demo_order " +
                            "WHERE tenant_id=? AND id>? AND id<=? ORDER BY id LIMIT ?",
                    (rs,n) -> new OrderRow(rs.getLong(1), rs.getString(2), rs.getBigDecimal(3)),
                    filter.tenantId(), cursor, upper, pageSize);
            if (page.isEmpty()) break;
            page.forEach(consumer);
            cursor = page.get(page.size() - 1).id();
        }
    }

    public Progress progress(String id) {
        return db.queryForObject("SELECT * FROM export_task WHERE id=?", (rs,n) -> {
            String state = rs.getString("status");
            long[] done = db.queryForObject("SELECT COUNT(*),COALESCE(SUM(row_count),0) FROM export_detail " +
                    "WHERE task_id=? AND status='SUCCESS'", (r,i) -> new long[]{r.getLong(1),r.getLong(2)}, id);
            return new Progress(id, state, rs.getLong("expected_rows"), rs.getInt("total_shards"),
                    done[0], done[1], rs.getString("error_message"),
                    state.equals("SUCCESS") ? "/exports/" + id + "/file" : null);
        }, id);
    }

    public Path download(String id) {
        Progress p = progress(id);
        if (!p.status().equals("SUCCESS")) throw new IllegalStateException("导出尚未成功: " + p.status());
        return Path.of(Objects.requireNonNull(db.queryForObject("SELECT file_path FROM export_task WHERE id=?", String.class, id)));
    }

    private static void publish(Path tmp, Path target) throws IOException {
        // Same filesystem + atomic rename. Deliberately fail instead of exposing a half-written file.
        Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
    private Timestamp later() { return Timestamp.from(Instant.now().plusMillis(retryDelay)); }
    private static String message(Exception e) {
        String s = e.getClass().getSimpleName() + ": " + e.getMessage();
        return s.substring(0, Math.min(s.length(), 1000));
    }
    private static void deleteQuietly(Path p) {
        try { Files.deleteIfExists(p); } catch (IOException e) { log.warn("Cannot delete temporary file {}", p, e); }
    }

    @PreDestroy
    public void close() {
        ready = false;
        workers.shutdown(); mergers.shutdown();
        try {
            if (!workers.awaitTermination(30, TimeUnit.SECONDS)) workers.shutdownNow();
            if (!mergers.awaitTermination(30, TimeUnit.SECONDS)) mergers.shutdownNow();
        } catch (InterruptedException e) {
            workers.shutdownNow(); mergers.shutdownNow(); Thread.currentThread().interrupt();
        }
    }

    // One writer per workbook. Numeric identifiers/money are exported as strings to preserve precision.
    private static final class ExcelSink implements AutoCloseable {
        private final SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        private Sheet sheet;
        private int nextRow, sheetNumber;
        ExcelSink() { workbook.setCompressTempFiles(true); newSheet(); }
        private void newSheet() {
            sheet = workbook.createSheet("数据" + (++sheetNumber));
            Row header = sheet.createRow(0);
            String[] names = {"ID", "客户", "金额"};
            for (int i = 0; i < names.length; i++) header.createCell(i).setCellValue(names[i]);
            nextRow = 1;
        }
        void append(OrderRow value) {
            // Includes header: Excel limit is 1,048,576 rows per sheet.
            if (nextRow >= 1_048_576) newSheet();
            Row row = sheet.createRow(nextRow++);
            row.createCell(0).setCellValue(Long.toString(value.id()));
            row.createCell(1).setCellValue(value.customer());
            row.createCell(2).setCellValue(value.amount().toPlainString());
        }
        void write(Path path) throws IOException {
            try (OutputStream out = Files.newOutputStream(path)) { workbook.write(out); }
        }
        public void close() throws IOException {
            try { workbook.close(); } finally { workbook.dispose(); }
        }
    }
}
