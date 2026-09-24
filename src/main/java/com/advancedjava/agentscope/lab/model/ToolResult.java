package com.advancedjava.agentscope.lab.model;

/**
 * 一次工具调用的执行结果，通过 callId 回填给模型。
 */
public record ToolResult(String callId, String name, String output) {
}
