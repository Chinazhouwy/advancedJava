package com.advancedjava.agentscope.lab.loop;

/**
 * 循环终止原因。每种都必须是可解释的——演示时向面试官说明触发条件。
 */
public enum StopReason {
    /** 模型给出了合法 JSON 最终答案 */
    COMPLETED,
    /** 轮次预算耗尽 */
    ROUND_LIMIT,
    /** 工具调用次数预算耗尽 */
    TOOL_LIMIT,
    /** 总时限耗尽 */
    TIMEOUT,
    /** 连续两次同参数工具调用，判定空转 */
    REPEATED_TOOL,
    /** 最终答案 JSON 修复 1 次后仍不合法 */
    BAD_JSON,
    /** 模型网关异常（重试后仍失败） */
    ERROR
}
