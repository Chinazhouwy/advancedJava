package com.advancedjava.agentscope.lab.memory;

import java.util.Map;

/**
 * 一条 JSONL 检查点事件：时间戳、进程内序号、类型与数据。
 */
public record CheckpointEvent(String ts, String runId, String type, Map<String, Object> data) {
}
