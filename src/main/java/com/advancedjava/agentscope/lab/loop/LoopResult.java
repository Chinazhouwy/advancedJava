package com.advancedjava.agentscope.lab.loop;

import java.util.List;

/**
 * 循环结果：终止原因、答案与引用、预算消耗、可打印的执行轨迹。
 * 非 COMPLETED 时 answer 为 null，rawContent 保留最后一轮模型原文（部分结果）。
 */
public record LoopResult(StopReason stopReason, String answer, List<String> citations,
                         String rawContent, int rounds, int toolCalls,
                         int inputTokens, int outputTokens, List<String> trace) {

    public LoopResult {
        citations = citations == null ? List.of() : List.copyOf(citations);
        trace = trace == null ? List.of() : List.copyOf(trace);
    }

    public int totalTokens() {
        return inputTokens + outputTokens;
    }
}
