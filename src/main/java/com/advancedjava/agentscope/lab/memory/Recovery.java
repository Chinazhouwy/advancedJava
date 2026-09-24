package com.advancedjava.agentscope.lab.memory;

import java.util.List;
import java.util.Map;

/**
 * 恢复分析结果：
 * reusableToolResults —— 键为 "工具名|参数"，重启后可直接复用、不重复执行；
 * maybeBilledModelCalls —— 发出请求但未记录响应的模型轮次，重启后可能重复计费，需向调用方说明。
 */
public record Recovery(Map<String, String> reusableToolResults,
                       List<String> maybeBilledModelCalls) {
}
