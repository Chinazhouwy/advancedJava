package com.advancedjava.agentscope.lab.rag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * BM25 轻量召回索引（k1=1.5, b=0.75）。
 *
 * <p>分词策略：中文按二元组（bigram）切分、英文数字整词小写——零外部依赖即可
 * 让"断点恢复"命中"断点""恢复"等子串，是中文 RAG 不引分词库的最简可行方案。
 */
public class Bm25Index {

    private static final double K1 = 1.5;
    private static final double B = 0.75;

    private final List<Chunk> chunks;
    private final List<Map<String, Integer>> tfs;
    private final Map<String, Set<Integer>> postings;
    private final double avgLen;

    private Bm25Index(List<Chunk> chunks, List<Map<String, Integer>> tfs,
                      Map<String, Set<Integer>> postings, double avgLen) {
        this.chunks = chunks;
        this.tfs = tfs;
        this.postings = postings;
        this.avgLen = avgLen;
    }

    public static Bm25Index build(List<Chunk> chunks) {
        List<Map<String, Integer>> tfs = new ArrayList<>();
        Map<String, Set<Integer>> postings = new HashMap<>();
        long totalTokens = 0;
        for (int i = 0; i < chunks.size(); i++) {
            Map<String, Integer> tf = new HashMap<>();
            for (String token : tokenize(chunks.get(i).text())) {
                tf.merge(token, 1, Integer::sum);
            }
            tfs.add(tf);
            totalTokens += tf.values().stream().mapToInt(Integer::intValue).sum();
            for (String term : tf.keySet()) {
                postings.computeIfAbsent(term, k -> new HashSet<>()).add(i);
            }
        }
        double avg = chunks.isEmpty() ? 1.0 : Math.max(1.0, (double) totalTokens / chunks.size());
        return new Bm25Index(chunks, tfs, postings, avg);
    }

    /**
     * 查询并返回按分数降序的前 topK 条（零分不返回）。
     */
    public List<ScoredChunk> search(String query, int topK) {
        List<String> queryTerms = tokenize(query);
        if (chunks.isEmpty() || queryTerms.isEmpty()) {
            return List.of();
        }
        int n = chunks.size();
        Map<Integer, Double> scores = new HashMap<>();
        for (String term : queryTerms) {
            Set<Integer> docs = postings.get(term);
            if (docs == null || docs.isEmpty()) {
                continue;
            }
            double df = docs.size();
            double idf = Math.log(1 + (n - df + 0.5) / (df + 0.5));
            for (int docId : docs) {
                Map<String, Integer> tf = tfs.get(docId);
                double freq = tf.get(term);
                double len = tf.values().stream().mapToInt(Integer::intValue).sum();
                double denom = freq + K1 * (1 - B + B * len / avgLen);
                scores.merge(docId, idf * freq * (K1 + 1) / denom, Double::sum);
            }
        }
        List<ScoredChunk> result = new ArrayList<>();
        scores.entrySet().stream()
                .filter(e -> e.getValue() > 0)
                .sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                .limit(topK)
                .forEach(e -> result.add(new ScoredChunk(chunks.get(e.getKey()), e.getValue())));
        return result;
    }

    public Optional<Chunk> byId(String id) {
        return chunks.stream().filter(c -> c.id().equals(id)).findFirst();
    }

    public List<Chunk> chunks() {
        return List.copyOf(chunks);
    }

    /**
     * 中文取二元组、英文数字取整词小写；标点与空白丢弃。
     */
    static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        String s = text == null ? "" : text.toLowerCase();
        int i = 0;
        int n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (isCjk(c)) {
                int start = i;
                while (i < n && isCjk(s.charAt(i))) {
                    i++;
                }
                String run = s.substring(start, i);
                if (run.length() == 1) {
                    tokens.add(run);
                } else {
                    for (int j = 0; j + 2 <= run.length(); j++) {
                        tokens.add(run.substring(j, j + 2));
                    }
                }
            } else if (Character.isLetterOrDigit(c)) {
                int start = i;
                // 注意：汉字在 Java 里也满足 isLetterOrDigit，这里必须排除 CJK
                while (i < n && Character.isLetterOrDigit(s.charAt(i)) && !isCjk(s.charAt(i))) {
                    i++;
                }
                tokens.add(s.substring(start, i));
            } else {
                i++;
            }
        }
        return tokens;
    }

    private static boolean isCjk(char c) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS;
    }
}
