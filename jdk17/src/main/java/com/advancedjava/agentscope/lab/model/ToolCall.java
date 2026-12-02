package com.advancedjava.agentscope.lab.model;

/**
 * 模型发起的一次工具调用：id 用于与结果配对，argumentsJson 为原始参数 JSON。
 */
public record ToolCall(String id, String name, String argumentsJson) {
}
