package com.advancedjava.agentscope.lab.loop;

import com.advancedjava.agentscope.lab.memory.CheckpointStore;
import com.advancedjava.agentscope.lab.memory.MessageHistory;
import com.advancedjava.agentscope.lab.model.ChatMessage;
import com.advancedjava.agentscope.lab.model.ModelGateway;
import com.advancedjava.agentscope.lab.model.ModelResponse;
import com.advancedjava.agentscope.lab.model.ToolCall;
import com.advancedjava.agentscope.lab.model.ToolResult;
import com.advancedjava.agentscope.lab.model.ToolSpec;
import com.advancedjava.agentscope.lab.tool.ToolExecution;
import com.advancedjava.agentscope.lab.tool.ToolRegistry;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 手写 Agent 主循环：模型提议 → 预算/签名校验 → 执行或复用 → 结果回填 →
 * 直到产出合法 JSON 答案或预算耗尽。
 *
 * <p>职责边界（面试表述）：模型只负责"提议下一步"，
 * 循环负责预算、校验、持久化与终止判定——这些是 Harness 的核心，不外包给框架。
 */
public class AgentLoop {

    private final String systemPrompt;
    private final ModelGateway gateway;
    private final ToolRegistry registry;
    private final LoopBudget budget;
    private final CheckpointStore store;          // 可为 null（纯测试场景）
    private final Map<String, String> recovered;  // 恢复来的只读工具结果缓存
    private final MessageHistory history;

    public AgentLoop(String systemPrompt, ModelGateway gateway, ToolRegistry registry,
                     LoopBudget budget, CheckpointStore store,
                     Map<String, String> recoveredToolResults) {
        this.systemPrompt = systemPrompt;
        this.gateway = gateway;
        this.registry = registry;
        this.budget = budget;
        this.store = store;
        this.recovered = recoveredToolResults == null ? Map.of() : recoveredToolResults;
        this.history = new MessageHistory(gateway);
    }

    /** 供演示使用：直接访问消息历史（注入历史、观察压缩效果） */
    public MessageHistory history() {
        return history;
    }

    /**
     * 执行一轮完整任务。
     *
     * @param userText 用户输入
     * @return 循环结果（永远不抛异常——失败以 StopReason 表达）
     */
    public LoopResult run(String userText) {
        List<String> trace = new ArrayList<>();
        long start = System.currentTimeMillis();
        int rounds = 0;
        int toolCalls = 0;
        int inputTokens = 0;
        int outputTokens = 0;
        String lastContent = "";
        String lastSignature = null;
        boolean repairing = false;
        event("turn_start", "question", clip(userText, 200));

        if (history.add(ChatMessage.user(userText))) {
            trace.add("记忆压缩已触发（超过 16 条，旧消息摘要为 1 条）");
            event("compaction", "size", history.size());
        }

        for (int round = 1; round <= budget.maxRounds(); round++) {
            if (System.currentTimeMillis() - start > budget.timeoutMillis()) {
                return finish(StopReason.TIMEOUT, null, List.of(), lastContent,
                        rounds, toolCalls, inputTokens, outputTokens, trace, "时限耗尽");
            }
            rounds = round;

            List<ChatMessage> messages = new ArrayList<>();
            messages.add(ChatMessage.system(systemPrompt));
            messages.addAll(history.all());
            List<ToolSpec> tools = registry.specs();

            event("model_call", "round", round);
            ModelResponse resp;
            try {
                resp = gateway.chat(messages, tools);
            } catch (RuntimeException e) {
                String err = "模型调用失败: " + e.getMessage();
                trace.add("第" + round + "轮 " + err);
                return finish(StopReason.ERROR, null, List.of(), err,
                        rounds, toolCalls, inputTokens, outputTokens, trace, "网关异常");
            }
            inputTokens += resp.inputTokens();
            outputTokens += resp.outputTokens();
            lastContent = resp.content();
            event("model_response", "round", round,
                    "content", clip(resp.content(), 200),
                    "toolCalls", resp.toolCalls().size());
            trace.add("第" + round + "轮 模型响应：工具调用 "
                    + resp.toolCalls().size() + " 个 / 文本 " + clip(resp.content(), 60));

            // —— 无工具调用：尝试解析最终答案 JSON ——
            if (resp.toolCalls().isEmpty()) {
                try {
                    FinalAnswer fa = FinalAnswer.parse(resp.content());
                    history.add(ChatMessage.assistant(resp.content()));
                    trace.add("第" + round + "轮 获得合法 JSON 最终答案");
                    return finish(StopReason.COMPLETED, fa.answer(), fa.citations(),
                            resp.content(), rounds, toolCalls, inputTokens, outputTokens,
                            trace, "完成");
                } catch (RuntimeException parseEx) {
                    if (repairing) {
                        return finish(StopReason.BAD_JSON, null, List.of(), resp.content(),
                                rounds, toolCalls, inputTokens, outputTokens, trace,
                                "JSON 修复失败: " + parseEx.getMessage());
                    }
                    repairing = true;
                    history.add(ChatMessage.assistant(resp.content()));
                    history.add(ChatMessage.user("你的输出不是合法 JSON（"
                            + parseEx.getMessage()
                            + "）。请只输出 {\"answer\":\"...\",\"citations\":[...]} 格式的 JSON。"));
                    trace.add("第" + round + "轮 JSON 修复：带错误信息要求模型重发（修复计入轮次预算）");
                    continue;
                }
            }

            // —— 有工具调用：预算/缓存/重复校验后执行，并回填结果 ——
            // 注意：OpenAI 协议要求每个 tool_call_id 都有一条对应的 tool 消息，
            // 同一轮多个并行调用必须逐条回填，不能合并成一条。
            history.add(ChatMessage.assistantCalls(resp.toolCalls()));
            for (ToolCall call : resp.toolCalls()) {
                String signature = call.name() + "|" + call.argumentsJson();

                if (recovered.containsKey(signature)) {
                    addToolResult(new ToolResult(call.id(), call.name(), recovered.get(signature)));
                    trace.add("第" + round + "轮 命中恢复缓存，跳过重跑：" + call.name());
                    continue;
                }
                if (toolCalls >= budget.maxToolCalls()) {
                    addToolResult(new ToolResult(call.id(), call.name(), "SKIPPED: 工具调用预算耗尽"));
                    return finish(StopReason.TOOL_LIMIT, null, List.of(), lastContent,
                            rounds, toolCalls, inputTokens, outputTokens, trace,
                            "工具预算 " + budget.maxToolCalls() + " 次耗尽");
                }
                if (signature.equals(lastSignature)) {
                    addToolResult(new ToolResult(call.id(), call.name(),
                            "SKIPPED: 检测到与上一次完全相同的重复调用"));
                    return finish(StopReason.REPEATED_TOOL, null, List.of(), lastContent,
                            rounds, toolCalls, inputTokens, outputTokens, trace,
                            "重复检测：连续两次同参数调用 " + call.name());
                }
                lastSignature = signature;

                event("tool_exec", "round", round, "key", signature);
                ToolExecution execution = registry.execute(call.name(), call.argumentsJson());
                event("tool_result", "key", signature, "output", execution.output());
                addToolResult(new ToolResult(call.id(), call.name(), execution.output()));
                toolCalls++;
                trace.add("第" + round + "轮 工具 " + call.name()
                        + " → " + (execution.success() ? "成功" : "失败")
                        + "：" + clip(execution.output(), 80));
            }
        }
        return finish(StopReason.ROUND_LIMIT, null, List.of(), lastContent,
                rounds, toolCalls, inputTokens, outputTokens, trace,
                "轮次预算 " + budget.maxRounds() + " 轮耗尽");
    }

    /** 逐条回填工具结果：一条 tool_call 对应一条 tool 消息 */
    private void addToolResult(ToolResult result) {
        history.add(ChatMessage.toolResults(List.of(result)));
    }

    private LoopResult finish(StopReason reason, String answer, List<String> citations,
                              String raw, int rounds, int toolCalls,
                              int in, int out, List<String> trace, String why) {
        trace.add("终止：" + why + "（" + reason + "）");
        event("turn_end", "stopReason", reason.name(), "rounds", rounds);
        return new LoopResult(reason, answer, citations, raw,
                rounds, toolCalls, in, out, trace);
    }

    /** 检查点事件（store 可空）；kv 为 key,value 交替 */
    private void event(String type, Object... kv) {
        if (store == null) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            data.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        store.append(type, data);
    }

    private static String clip(String s) {
        return clip(s, 200);
    }

    private static String clip(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
