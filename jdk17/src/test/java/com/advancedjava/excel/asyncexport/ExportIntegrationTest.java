package com.advancedjava.excel.asyncexport;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;

import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

@SpringBootTest(classes = ExportApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.location=classpath:/async-excel-export/application.yml",
        "spring.datasource.url=jdbc:h2:mem:asyncexporttest;DB_CLOSE_DELAY=-1",
        "export.nas-root=./target/async-excel-export/test-nas", "export.sample-rows=200",
        "export.sync-threshold=10", "export.shard-id-span=30", "export.page-size=7",
        "export.poll-ms=50", "export.retry-delay-ms=50"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExportIntegrationTest {
    @Autowired ExportService service;
    @Autowired JdbcTemplate db;
    @Autowired org.springframework.context.ApplicationContext context;
    @Autowired org.springframework.boot.test.web.client.TestRestTemplate http;

    @Test void applicationIsIsolatedAndHttpExportWorks() {
        assertThat(context.getEnvironment().getProperty("spring.application.name")).isNull();
        assertThat(context.containsBean("redisTemplate")).isFalse();
        assertThat(context.containsBean("entityManagerFactory")).isFalse();
        assertThat(context.containsBean("openAiChatModel")).isFalse();
        assertThat(context.containsBean("globalTransactionScanner")).isFalse();
        var response = http.postForEntity("/exports", new ExportService.Filter(1L, 1L, 2L), byte[].class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType().toString())
                .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(response.getBody()).isNotEmpty();
    }

    @Test void smallRequestReturnsExcelWithoutCreatingTask() throws Exception {
        var s = service.submit(new ExportService.Filter(1L, 1L, 10L));
        assertThat(s.synchronous()).isTrue();
        try (var workbook = new XSSFWorkbook(s.file().toFile())) {
            assertThat(workbook.getSheetAt(0).getLastRowNum()).isEqualTo(10);
            assertThat(workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue()).isEqualTo("1");
        } finally { Files.deleteIfExists(s.file()); }
        assertThat(s.taskId()).isNull();
    }

    @Test void largeRequestCreatesShardsAndMergesInOrderWithoutDuplicates() throws Exception {
        var s = service.submit(new ExportService.Filter(1L, 11L, 200L));
        assertThat(s.synchronous()).isFalse();
        await().atMost(30, TimeUnit.SECONDS).untilAsserted(() ->
                assertThat(service.progress(s.taskId()).status()).isEqualTo("SUCCESS"));
        var p = service.progress(s.taskId());
        assertThat(p.completedRows()).isEqualTo(190);
        assertThat(p.completedShards()).isEqualTo(p.totalShards());
        try (var workbook = new XSSFWorkbook(service.download(s.taskId()).toFile())) {
            var sheet = workbook.getSheetAt(0);
            assertThat(sheet.getLastRowNum()).isEqualTo(190);
            Set<Long> ids = new HashSet<>();
            for (int i=1;i<=190;i++) {
                long id=Long.parseLong(sheet.getRow(i).getCell(0).getStringCellValue());
                assertThat(id).isEqualTo(10L+i); ids.add(id);
            }
            assertThat(ids).hasSize(190);
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM export_detail WHERE task_id=? AND file_path IS NULL",
                Long.class, s.taskId())).isZero();
    }

    @Test void emptyTenantExportsHeaderOnly() throws Exception {
        var s=service.submit(new ExportService.Filter(2L, 1L, 200L));
        try (var workbook=new XSSFWorkbook(s.file().toFile())) {
            assertThat(workbook.getSheetAt(0).getLastRowNum()).isZero();
        } finally { Files.deleteIfExists(s.file()); }
    }

    @Test void invalidRangeIsRejected() {
        assertThatThrownBy(() -> service.submit(new ExportService.Filter(1L, 50L, 10L)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
