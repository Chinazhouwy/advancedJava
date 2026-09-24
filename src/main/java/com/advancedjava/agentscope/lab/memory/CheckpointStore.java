package com.advancedjava.agentscope.lab.memory;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * JSONL 检查点存储：每个事件一行，进程退出后可完整重放。
 *
 * <p>恢复策略：只读工具结果以"工具名|参数"为键持久化，重启后直接复用、不重跑；
 * 悬挂的 model_call（有请求无响应）标记为可能重复计费的轮次。
 */
public class CheckpointStore {

    private final Path file;
    private final String runId = UUID.randomUUID().toString().substring(0, 8);

    public CheckpointStore(Path file) {
        this.file = file;
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new IllegalStateException("无法创建检查点目录: " + file, e);
        }
    }

    /** 追加一条事件（同步写，保证崩溃前落盘） */
    public synchronized void append(String type, Map<String, Object> data) {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("ts", Instant.now().toString());
        event.put("runId", runId);
        event.put("type", type);
        event.put("data", data);
        try {
            Files.write(file, (JSON.toJSONString(event) + "\n").getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException("检查点写入失败: " + file, e);
        }
    }

    /** 重放全部事件；文件不存在返回空列表（且不创建文件） */
    public List<CheckpointEvent> replay() {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            List<CheckpointEvent> events = new ArrayList<>();
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                JSONObject obj = JSON.parseObject(line);
                JSONObject data = obj.getJSONObject("data");
                events.add(new CheckpointEvent(
                        obj.getString("ts"),
                        obj.getString("runId"),
                        obj.getString("type"),
                        data == null ? Map.of() : data));
            }
            return events;
        } catch (IOException e) {
            throw new IllegalStateException("检查点读取失败: " + file, e);
        }
    }

    /** 重放分析：可复用的工具结果 + 疑似已计费但未完成的模型轮次 */
    public Recovery analyze() {
        Map<String, String> reusable = new LinkedHashMap<>();
        List<String> maybeBilled = new ArrayList<>();
        boolean waitingResponse = false;
        int callRound = -1;
        String callRun = null;
        for (CheckpointEvent e : replay()) {
            Map<String, Object> d = e.data();
            switch (e.type()) {
                case "model_call" -> {
                    waitingResponse = true;
                    callRound = asInt(d.get("round"));
                    callRun = e.runId();
                }
                case "model_response" -> waitingResponse = false;
                case "tool_result" -> {
                    Object key = d.get("key");
                    Object output = d.get("output");
                    if (key != null && output != null) {
                        reusable.put(String.valueOf(key), String.valueOf(output));
                    }
                }
                default -> {
                    // 其余事件类型不参与恢复分析
                }
            }
        }
        if (waitingResponse) {
            maybeBilled.add(callRun + "#round-" + callRound);
        }
        return new Recovery(Map.copyOf(reusable), List.copyOf(maybeBilled));
    }

    private static int asInt(Object v) {
        return v instanceof Number n ? n.intValue() : -1;
    }
}
