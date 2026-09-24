package com.advancedjava.agentscope.lab.eval;

/**
 * 单条用例的执行结果：是否通过、失败原因、预算消耗。
 */
public record CaseResult(EvalCase evalCase, boolean passed, String reason,
                         int rounds, int toolCalls, int tokens) {
}
