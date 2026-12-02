package com.advancedjava.agentscope.lab.tool;

import com.advancedjava.agentscope.lab.model.ToolSpec;
import com.advancedjava.agentscope.lab.rag.Chunk;
import com.advancedjava.agentscope.lab.rag.KnowledgeBase;
import com.advancedjava.agentscope.lab.rag.LlmReranker;
import com.advancedjava.agentscope.lab.rag.ScoredChunk;

import java.util.List;
import java.util.Map;

/**
 * 知识检索工具：BM25 轻量召回 Top10 → LLM 精排 Top3（复刻 STRATEGY 04 两层结构）。
 *
 * <p>是否检索由模型自主决定——RAG 做成工具而非预检索，正是"模型决定何时查"的考点。
 */
public class KnowledgeSearchTool implements Tool {

    /** 轻量召回条数 */
    private static final int RECALL_TOP = 10;

    private final KnowledgeBase kb;
    private final LlmReranker reranker;

    public KnowledgeSearchTool(KnowledgeBase kb, LlmReranker reranker) {
        this.kb = kb;
        this.reranker = reranker;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec(
                "knowledge_search",
                "按关键词检索知识库，返回最相关的候选资料编号（先召回后重排）",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "query", Map.of(
                                        "type", "string",
                                        "description", "检索关键词，中文或英文"),
                                "top_k", Map.of(
                                        "type", "integer",
                                        "description", "返回条数，默认3，最大5")),
                        "required", List.of("query")));
    }

    @Override
    public String execute(Map<String, Object> args) {
        Object raw = args.get("query");
        if (raw == null || String.valueOf(raw).isBlank()) {
            throw new IllegalArgumentException("query 不能为空");
        }
        String query = String.valueOf(raw);
        int topN = args.get("top_k") instanceof Number num
                ? Math.max(1, Math.min(5, num.intValue())) : 3;

        List<ScoredChunk> recalled = kb.index().search(query, RECALL_TOP);
        if (recalled.isEmpty()) {
            return "未检索到相关资料，可换关键词重试或直接说明资料缺口。";
        }

        LlmReranker.RerankResult rr = reranker.rerank(query, recalled, topN);
        StringBuilder sb = new StringBuilder("重排理由: ").append(rr.reason()).append('\n');
        int rank = 1;
        for (Chunk c : rr.chunks()) {
            double score = recalled.stream()
                    .filter(s -> s.chunk().id().equals(c.id()))
                    .mapToDouble(ScoredChunk::score)
                    .findFirst()
                    .orElse(0);
            sb.append(rank++).append(". id=").append(c.id())
                    .append(" score=").append(String.format("%.2f", score))
                    .append(" title=").append(c.title())
                    .append(" snippet=").append(clip(c.text(), 80))
                    .append('\n');
        }
        return sb.toString();
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
