package com.advancedjava.agentscope.lab.model;

import java.util.List;

/**
 * 模型对话消息（内部统一表示）。
 *
 * <p>role 取值：system / user / assistant / tool；
 * assistant 消息可携带 toolCalls，tool 消息携带与之对应的 toolResults。
 */
public record ChatMessage(String role, String content,
                          List<ToolCall> toolCalls, List<ToolResult> toolResults) {

    public ChatMessage {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        toolResults = toolResults == null ? List.of() : List.copyOf(toolResults);
    }

    public static ChatMessage system(String content) {
        return new ChatMessage("system", content, null, null);
    }

    public static ChatMessage user(String content) {
        return new ChatMessage("user", content, null, null);
    }

    public static ChatMessage assistant(String content) {
        return new ChatMessage("assistant", content, null, null);
    }

    /** 携带工具调用的 assistant 消息 */
    public static ChatMessage assistantCalls(List<ToolCall> calls) {
        return new ChatMessage("assistant", "", calls, null);
    }

    /** 工具结果消息（role=tool） */
    public static ChatMessage toolResults(List<ToolResult> results) {
        return new ChatMessage("tool", "", null, results);
    }
}
