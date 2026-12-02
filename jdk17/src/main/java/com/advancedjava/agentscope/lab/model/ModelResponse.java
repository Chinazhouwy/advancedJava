package com.advancedjava.agentscope.lab.model;

import java.util.List;

/**
 * 模型一次响应：纯文本，或一组工具调用；附带 token 用量。
 */
public record ModelResponse(String content, List<ToolCall> toolCalls,
                            int inputTokens, int outputTokens) {

    public ModelResponse {
        content = content == null ? "" : content;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    /** 构造纯文本响应 */
    public static ModelResponse text(String content) {
        return new ModelResponse(content, List.of(), 0, 0);
    }
}
