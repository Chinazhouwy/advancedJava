package com.advancedjava.agentscope.lab.eval;

import com.advancedjava.agentscope.lab.loop.AgentLoop;
import com.advancedjava.agentscope.lab.loop.LoopBudget;
import com.advancedjava.agentscope.lab.loop.LoopResult;
import com.advancedjava.agentscope.lab.loop.StopReason;
import com.advancedjava.agentscope.lab.model.ModelGateway;
import com.advancedjava.agentscope.lab.rag.KnowledgeBase;
import com.advancedjava.agentscope.lab.tool.ToolRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 评测执行器：每条用例独立 history 跑一次完整循环，按关键词/工具/引用判定通过。
 *
 * <p>基线模式（空 ToolRegistry + kb 置空）与完整模式跑同一批用例，
 * 差值即为"工具+RAG"带来的增益——这是 spec 里的关工具基线设计。
 */
public class EvalRunner {

    private final String systemPrompt;
    private final ModelGateway gateway;
    private final ToolRegistry registry;
    private final LoopBudget budget;
    private final KnowledgeBase kb; // 可为 null：基线模式不做引用校验

    public EvalRunner(String systemPrompt, ModelGateway gateway, ToolRegistry registry,
                      LoopBudget budget, KnowledgeBase kb) {
        this.systemPrompt = systemPrompt;
        this.gateway = gateway;
        this.registry = registry;
        this.budget = budget;
        this.kb = kb;
    }

    public EvalReport run(String mode, List<EvalCase> cases) {
        List<CaseResult> results = new ArrayList<>();
        int passed = 0;
        int totalTokens = 0;
        int totalCitations = 0;
        int validCitations = 0;
        double roundsSum = 0;
        double toolSum = 0;

        for (EvalCase c : cases) {
            AgentLoop loop = new AgentLoop(systemPrompt, gateway, registry,
                    budget, null, Map.of());
            LoopResult r = loop.run(c.question());

            String reason = null;
            if (r.stopReason() != StopReason.COMPLETED) {
                reason = "终止原因 " + r.stopReason();
            } else {
                String answer = r.answer() == null ? "" : r.answer();
                String lower = answer.toLowerCase();
                for (String must : c.mustContain()) {
                    if (!lower.contains(must.toLowerCase())) {
                        reason = "答案缺少关键词 [" + must + "]";
                        break;
                    }
                }
                if (reason == null && c.requireTool() && r.toolCalls() == 0) {
                    reason = "要求实际调用工具但未发生";
                }
                if (reason == null && kb != null && !r.citations().isEmpty()) {
                    totalCitations += r.citations().size();
                    for (String id : r.citations()) {
                        if (kb.byId(id).isPresent()) {
                            validCitations++;
                        } else {
                            reason = "引用了不存在的 chunk: " + id;
                            break;
                        }
                    }
                }
            }

            boolean ok = reason == null;
            if (ok) {
                passed++;
            }
            results.add(new CaseResult(c, ok, reason,
                    r.rounds(), r.toolCalls(), r.totalTokens()));
            totalTokens += r.totalTokens();
            roundsSum += r.rounds();
            toolSum += r.toolCalls();
        }

        int n = cases.size();
        return new EvalReport(
                mode,
                n,
                passed,
                n == 0 ? 0 : (double) passed / n,
                totalCitations == 0 ? 1.0 : (double) validCitations / totalCitations,
                n == 0 ? 0 : roundsSum / n,
                n == 0 ? 0 : toolSum / n,
                totalTokens,
                results);
    }
}
