package com.advancedjava.agentscope.lab.eval;

import java.util.List;

/**
 * 评测报告：通过率、引用有效率、平均轮次/工具调用、Token 总量。
 * mode 标识"完整工具"或"无工具基线"，两者对比即为 RAG 增益。
 */
public record EvalReport(String mode, int total, int passed, double passRate,
                         double citationValidRate, double avgRounds,
                         double avgToolCalls, int totalTokens,
                         List<CaseResult> results) {

    public EvalReport {
        results = results == null ? List.of() : List.copyOf(results);
    }

    /** 打印人读报告（演示直接输出） */
    public String format() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("【%s】通过 %d/%d (%.1f%%) | 引用有效 %.0f%% | "
                        + "平均轮次 %.1f | 平均工具 %.1f | Tokens %d%n",
                mode, passed, total, passRate * 100,
                citationValidRate * 100, avgRounds, avgToolCalls, totalTokens));
        for (CaseResult r : results) {
            sb.append(r.passed() ? "  ✓ " : "  ✗ ").append(r.evalCase().id());
            if (!r.passed()) {
                sb.append(" — ").append(r.reason());
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
