package com.advancedjava.agentscope.lab.loop;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 最终答案契约：{"answer":"...","citations":["chunk-id",...]}。
 *
 * <p>解析容忍模型包裹的 ```json 代码围栏（面试考点03：稳定输出 JSON 的兜底手段之一），
 * 但字段类型与非空必须严格，失败信息会回传给模型做一次修复。
 */
public record FinalAnswer(String answer, List<String> citations) {

    public FinalAnswer {
        citations = citations == null ? List.of() : List.copyOf(citations);
    }

    public static FinalAnswer parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("内容为空");
        }
        String text = stripFence(raw.trim());
        JSONObject obj;
        try {
            obj = JSON.parseObject(text);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("JSON 解析失败: " + e.getMessage());
        }
        if (obj == null) {
            throw new IllegalArgumentException("不是 JSON 对象");
        }
        Object answer = obj.get("answer");
        if (!(answer instanceof String s) || s.isBlank()) {
            throw new IllegalArgumentException("缺少非空 answer 字段");
        }
        List<String> citations = new ArrayList<>();
        Object rawCitations = obj.get("citations");
        if (rawCitations != null) {
            if (!(rawCitations instanceof JSONArray arr)) {
                throw new IllegalArgumentException("citations 必须是数组");
            }
            for (Object one : arr) {
                if (!(one instanceof String id)) {
                    throw new IllegalArgumentException("citations 必须是字符串数组");
                }
                citations.add(id);
            }
        }
        return new FinalAnswer(s, citations);
    }

    private static String stripFence(String text) {
        if (text.startsWith("```")) {
            return text.replaceFirst("^```[a-zA-Z]*\\s*", "")
                    .replaceFirst("```\\s*$", "")
                    .trim();
        }
        return text;
    }
}
