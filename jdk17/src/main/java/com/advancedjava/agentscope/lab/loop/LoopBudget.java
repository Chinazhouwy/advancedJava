package com.advancedjava.agentscope.lab.loop;

/**
 * 循环预算：轮次、工具调用次数、总时限（毫秒）。任一耗尽即终止并返回对应原因。
 */
public record LoopBudget(int maxRounds, int maxToolCalls, long timeoutMillis) {

    /** spec 默认预算：8 轮、12 次工具、60 秒 */
    public static LoopBudget defaults() {
        return new LoopBudget(8, 12, 60_000L);
    }
}
