package com.advancedjava.excel.asyncexport;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

@RestController
@RequestMapping("/exports")
public class ExportController {
    private final ExportService service;
    private final ObjectMapper json;
    public ExportController(ExportService service, ObjectMapper json) {
        this.service = service; this.json = json;
    }

    @PostMapping
    public void create(@Valid @RequestBody ExportService.Filter filter, HttpServletResponse response) throws IOException {
        ExportService.Submission s = service.submit(filter);
        if (s.synchronous()) {
            try { send(s.file(), response); }
            finally { Files.deleteIfExists(s.file()); }
        } else {
            response.setStatus(202);
            response.setContentType("application/json;charset=UTF-8");
            response.setHeader("Location", "/exports/" + s.taskId());
            json.writeValue(response.getOutputStream(), Map.of("taskId", s.taskId(), "mode", "ASYNC",
                    "statusUrl", "/exports/" + s.taskId()));
        }
    }

    @GetMapping("/{id}")
    public ExportService.Progress status(@PathVariable String id) { return service.progress(id); }

    @GetMapping("/{id}/file")
    public void download(@PathVariable String id, HttpServletResponse response) throws IOException {
        send(service.download(id), response);
    }

    private void send(Path path, HttpServletResponse response) throws IOException {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename=orders.xlsx");
        response.setContentLengthLong(Files.size(path));
        Files.copy(path, response.getOutputStream());
    }

    @ExceptionHandler(EmptyResultDataAccessException.class)
    public ResponseEntity<?> notFound() { return ResponseEntity.status(404).body(Map.of("error", "任务不存在")); }
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> badRequest(IllegalArgumentException e) { return ResponseEntity.badRequest().body(Map.of("error", e.getMessage())); }
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<?> conflict(IllegalStateException e) { return ResponseEntity.status(409).body(Map.of("error", e.getMessage())); }
    @ExceptionHandler(RejectedExecutionException.class)
    public ResponseEntity<?> busy(RejectedExecutionException e) { return ResponseEntity.status(429).body(Map.of("error", e.getMessage())); }
}
