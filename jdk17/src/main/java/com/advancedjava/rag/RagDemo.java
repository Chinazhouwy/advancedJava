package com.advancedjava.rag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * RAG 最小演示：切块 → 向量化 → 检索 → 拼提示词 → 生成。
 *
 * 全程离线、零依赖，最后一步用"摘抄最相关片段"代替大模型，
 * 看清楚数据怎么流动就够了；真接模型只是把拼好的 prompt 发出去拿回答。
 *
 * 运行：mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.rag.RagDemo
 */
public class RagDemo {

    /** 1. 知识库。真实项目里是文档库/数据库，这里三条就够演示。 */
    static final String[] DOCS = {
        "线程池的核心线程默认不会被回收。核心线程创建后即使空闲也常驻，"
            + "只有调用 allowCoreThreadTimeOut(true) 后，空闲超过 keepAliveTime 才会退出。",

        "线程池的任务提交流程：线程数少于 corePoolSize 时直接新建核心线程；"
            + "核心线程满了进 workQueue 排队；队列满了才扩到 maximumPoolSize；"
            + "两者都满才走拒绝策略。用无界队列时最大线程数永远不会生效。",

        "MySQL 的联合索引遵循最左前缀原则。查询条件跳过了索引的第一列，"
            + "后续列无法用于定位，索引失效；范围查询之后的列也用不上索引。"
    };

    /** 一个切片 = 一段文本 + 它的向量。 */
    record Chunk(String text, double[] vector) {
    }

    public static void main(String[] args) {
        // 2. 切块 + 向量化，建索引
        List<Chunk> index = new ArrayList<>();
        for (String doc : DOCS) {
            for (String piece : doc.split("\n\n")) {
                index.add(new Chunk(piece, embed(piece)));
            }
        }
        System.out.println("索引就绪：" + index.size() + " 个切片");

        // 3. 检索：问题也向量化，和每个切片算余弦相似度，取最高的两个
        String question = args.length > 0 ? String.join(" ", args) : "线程池的核心线程会被回收吗";
        double[] q = embed(question);
        List<Chunk> ranked = new ArrayList<>(index);
        ranked.sort(Comparator.comparingDouble((Chunk c) -> cosine(q, c.vector())).reversed());

        System.out.println("\n问题：" + question + "\n命中：");
        for (int i = 0; i < 2; i++) {
            System.out.printf("  [%d] 相似度 %.3f  %s%n", i + 1,
                    cosine(q, ranked.get(i).vector()), ranked.get(i).text());
        }

        // 4. 拼提示词：把命中片段塞进上下文，编号方便模型注明依据
        StringBuilder prompt = new StringBuilder("只依据资料回答，资料里没有就说不知道。\n资料：\n");
        for (int i = 0; i < 2; i++) {
            prompt.append('[').append(i + 1).append("] ").append(ranked.get(i).text()).append('\n');
        }
        prompt.append("问题：").append(question).append('\n');
        System.out.println("\n—— 送给模型的提示词 ——\n" + prompt);

        // 5. 生成：这里用最相关片段代替 LLM，换成 HTTP 调模型就是完整的 RAG
        System.out.println("—— 回答（演示：直接摘抄，真实项目此处调 LLM）——");
        System.out.println(ranked.get(0).text());
    }

    /**
     * 向量化：把文本切成词，每个词哈希到某一维上 +1，最后归一化。
     * 生产里换成真实的 embedding 模型（接口一样：文本进、向量出）。
     */
    static double[] embed(String text) {
        double[] vector = new double[256];
        for (String word : text.split("[^\\p{IsHan}\\w]+")) {
            if (word.isBlank()) {
                continue;
            }
            // 中文没有空格，长串按两个字切开
            List<String> parts = new ArrayList<>();
            if (word.length() > 2 && word.codePoints().allMatch(c -> c >= 0x4E00 && c <= 0x9FFF)) {
                for (int i = 0; i + 1 < word.length(); i++) {
                    parts.add(word.substring(i, i + 2));
                }
            } else {
                parts.add(word);
            }
            for (String part : parts) {
                vector[Math.floorMod(part.hashCode(), vector.length)] += 1;
            }
        }
        double norm = Math.sqrt(Arrays.stream(vector).map(v -> v * v).sum());
        if (norm > 0) {
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= norm;
            }
        }
        return vector;
    }

    /** 余弦相似度：两个向量夹角越小越相关。 */
    static double cosine(double[] a, double[] b) {
        double dot = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
        }
        return dot;
    }
}
