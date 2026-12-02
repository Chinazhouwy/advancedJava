package com.advancedjava.agentscope.lab.rag;

import com.advancedjava.agentscope.lab.model.ChatMessage;
import com.advancedjava.agentscope.lab.model.ModelGateway;
import com.advancedjava.agentscope.lab.model.ModelResponse;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * LLM 精排：把轻量召回的少量候选交给大模型重排顺序并给出理由。
 *
 * <p>输出不可解析或调用失败时降级回召回顺序——检索链路永远不能因精排挂掉而中断。
 */
public class LlmReranker {

    private static final String SYSTEM =
            "你是检索重排器。从候选资料中选出与问题最相关的至多 N 条（N 由用户消息给出）。"
                    + "只输出一行 JSON：{\"ids\":[\"...\"],\"reason\":\"一句话理由\"}，"
                    + "ids 按相关度从高到低，只能使用给出的 id。";

    private final ModelGateway gateway;

    public LlmReranker(ModelGateway gateway) {
        this.gateway = gateway;
    }

    /**
     * @param query      用户问题
     * @param candidates 召回候选（按召回分数降序）
     * @param topN       精排后保留条数
     */
    public RerankResult rerank(String query, List<ScoredChunk> candidates, int topN) {
        if (candidates.size() <= topN) {
            List<Chunk> chunks = candidates.stream()
                    .map(ScoredChunk::chunk)
                    .limit(topN)
                    .toList();
            return new RerankResult(chunks, "候选不足，直接透传", false);
        }

        StringBuilder user = new StringBuilder("问题: ").append(query)
                .append("\nN=").append(topN).append("\n候选资料:\n");
        for (ScoredChunk c : candidates) {
            user.append("- id=").append(c.chunk().id())
                    .append(" | ").append(c.chunk().title())
                    .append(" | ").append(clip(c.chunk().text(), 120))
                    .append('\n');
        }

        ModelResponse resp;
        try {
            resp = gateway.chat(
                    List.of(ChatMessage.system(SYSTEM), ChatMessage.user(user.toString())),
                    List.of());
        } catch (RuntimeException e) {
            return fallback(candidates, topN, "LLM 调用失败，回退召回顺序: " + e.getMessage());
        }

        try {
            JSONObject obj = JSON.parseObject(stripFence(resp.content()));
            JSONArray ids = obj == null ? null : obj.getJSONArray("ids");
            if (ids == null || ids.isEmpty()) {
                throw new IllegalArgumentException("ids 为空");
            }
            List<Chunk> ordered = new ArrayList<>();
            for (Object o : ids) {
                String id = String.valueOf(o);
                candidates.stream()
                        .filter(c -> c.chunk().id().equals(id))
                        .map(ScoredChunk::chunk)
                        .findFirst()
                        .ifPresent(ch -> {
                            if (!ordered.contains(ch)) {
                                ordered.add(ch);
                            }
                        });
            }
            // 未被点到名的候选按原召回顺序补足 topN
            for (ScoredChunk c : candidates) {
                if (ordered.size() >= topN) {
                    break;
                }
                if (!ordered.contains(c.chunk())) {
                    ordered.add(c.chunk());
                }
            }
            String reason = obj.containsKey("reason")
                    ? String.valueOf(obj.get("reason")) : "";
            return new RerankResult(ordered, reason, true);
        } catch (RuntimeException e) {
            return fallback(candidates, topN, "LLM 重排输出不可解析，回退召回顺序: " + e.getMessage());
        }
    }

    private RerankResult fallback(List<ScoredChunk> candidates, int topN, String reason) {
        List<Chunk> chunks = candidates.stream()
                .map(ScoredChunk::chunk)
                .limit(topN)
                .toList();
        return new RerankResult(chunks, reason, false);
    }

    private static String stripFence(String text) {
        String t = text == null ? "" : text.trim();
        if (t.startsWith("```")) {
            t = t.replaceFirst("^```[a-zA-Z]*\\s*", "")
                    .replaceFirst("```\\s*$", "")
                    .trim();
        }
        return t;
    }

    private static String clip(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    /** 精排结果：顺序、理由、是否真正走了 LLM（false 表示透传或降级） */
    public record RerankResult(List<Chunk> chunks, String reason, boolean usedLlm) {

        public RerankResult {
            chunks = chunks == null ? List.of() : List.copyOf(chunks);
        }
    }
}
