package com.advancedjava.rag;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Python 负责解析 + 切分，Java 负责检索 + 生成。
 *
 * <p>契约只有一行：Python 产出 {@code chunks.jsonl}，每行一个 chunk：
 * <pre>
 * {"id":"…","source":"samples/sample.docx","heading_path":["线程池参数","队列选择"],
 *  "text":"线程池参数\n队列选择\n\n队列决定…","body":"队列决定…","tokens":52,
 *  "kind":"text|table|code","meta":{}}
 * </pre>
 *
 * <p>为什么这么分：解析和切分是文档工程（python-docx / python-pptx / openpyxl 生态成熟，
 * Docling、Unstructured 也都在这边）；检索和生成是服务端工程（线程池、连接池、限流、
 * 缓存、鉴权、监控都在 JVM 里）。两边用一个 jsonl 解耦，各自换实现互不影响。
 *
 * <p>运行前先跑 Python 侧：
 * <pre>
 *   python3 tools/rag_ingest/make_samples.py
 *   python3 tools/rag_ingest/ingest.py tools/rag_ingest/samples -o out/chunks.jsonl
 *   mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.rag.RagFromPythonDemo
 * </pre>
 *
 * <p>默认用本地哈希向量（不花一分钱、离线可跑）；设置了 LLM_API_KEY 就真调大模型。
 */
public class RagFromPythonDemo {

    static final int DIM = 512;
    static final int TOP_K = 3;
    static final double MIN_SCORE = 0.15;

    static final String CHUNKS_FILE = System.getenv().getOrDefault("CHUNKS_FILE", "out/chunks.jsonl");
    static final String LLM_BASE = System.getenv().getOrDefault("LLM_BASE_URL", "https://api.deepseek.com/v1");
    static final String LLM_KEY = System.getenv().getOrDefault("LLM_API_KEY", "");
    static final String LLM_MODEL = System.getenv().getOrDefault("LLM_MODEL", "deepseek-chat");

    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** Python 侧产出的 chunk，字段一一对应。 */
    record Chunk(String id, String source, List<String> headingPath, String text, String body,
                 String kind, int tokens, double[] vector) {
    }

    record Hit(Chunk chunk, double score) {
    }

    public static void main(String[] args) throws Exception {
        Path file = Path.of(CHUNKS_FILE);
        if (!Files.exists(file)) {
            System.out.println("没找到 " + file.toAbsolutePath());
            System.out.println("先跑：python3 tools/rag_ingest/ingest.py tools/rag_ingest/samples -o out/chunks.jsonl");
            return;
        }

        // 【1】读 Python 的产物。Java 完全不需要知道原文件是 md / docx / pptx / xlsx
        List<Chunk> raw = load(file);
        // 同一份知识常常同时存在 md / docx / 导出的 pdf —— 正文一样就只留一份，否则上下文里全是重复
        List<Chunk> chunks = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Chunk chunk : raw) {
            if (seen.add(chunk.body().replaceAll("\\s+", ""))) {
                chunks.add(chunk);
            }
        }
        System.out.println("【1】载入 " + raw.size() + " 个 chunk，去重后 " + chunks.size()
                + "（来源格式：" + chunks.stream().map(c -> suffix(c.source())).distinct().sorted().toList() + "）");

        // 【2】向量化：演示用本地哈希，生产换成 embedding API（见 RagProductionDemo.embed）
        List<double[]> vectors = chunks.stream().map(c -> embed(c.text())).toList();
        System.out.println("【2】向量化完成，维度 " + DIM);

        String question = args.length > 0 ? String.join(" ", args) : "哪个线程池用了无界队列，会有什么问题";
        System.out.println("\n【3】检索：" + question);
        List<Hit> hits = search(question, chunks, vectors);
        for (Hit hit : hits) {
            System.out.printf("  %.3f  %s%n", hit.score(),
                    String.join(" > ", hit.chunk().headingPath()) + "   [" + shortName(hit.chunk().source()) + "]");
            System.out.println("        " + oneLine(hit.chunk().body(), 90));
        }

        // 【4】拼提示词：带来源和标题路径，LLM 才可能给出可核查的引用
        StringBuilder context = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            Chunk c = hits.get(i).chunk();
            context.append('[').append(i + 1).append("] 来源：").append(shortName(c.source()))
                    .append(" / ").append(String.join(" > ", c.headingPath())).append('\n')
                    .append(c.body()).append("\n\n");
        }
        String prompt = "资料：\n" + context + "问题：" + question;
        System.out.println("\n【4】提示词长度 " + prompt.length() + " 字符\n" + prompt);

        // 【5】生成
        System.out.println("【5】生成");
        chat(prompt);
    }

    static List<Chunk> load(Path file) throws Exception {
        List<Chunk> chunks = new ArrayList<>();
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            lines.filter(line -> !line.isBlank()).forEach(line -> {
                JSONObject json = JSON.parseObject(line);
                List<String> path = new ArrayList<>();
                if (json.getJSONArray("heading_path") != null) {
                    json.getJSONArray("heading_path").forEach(o -> path.add(String.valueOf(o)));
                }
                chunks.add(new Chunk(
                        json.getString("id"),
                        json.getString("source"),
                        path,
                        json.getString("text"),
                        json.getString("body"),
                        json.getString("kind"),
                        json.getIntValue("tokens"),
                        null));
            });
        }
        return chunks;
    }

    /** 演示用向量化：ASCII 词 + 中文二元组，带符号哈希到 512 维，再归一化。 */
    static double[] embed(String text) {
        double[] vector = new double[DIM];
        String lower = text.toLowerCase(Locale.ROOT);
        for (String word : lower.split("[^\\p{IsAlphabetic}\\p{IsDigit}]+")) {
            if (!word.isEmpty() && word.chars().allMatch(c -> c < 128)) {
                add(vector, word, 1.0);
            }
        }
        String han = lower.replaceAll("[^\\p{IsHan}]", " ");
        for (String run : han.split(" ")) {
            for (int i = 0; i + 1 < run.length(); i++) {
                add(vector, run.substring(i, i + 2), 1.0);
            }
        }
        double norm = 0;
        for (double v : vector) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int i = 0; i < DIM; i++) {
                vector[i] /= norm;
            }
        }
        return vector;
    }

    static void add(double[] vector, String token, double weight) {
        int hash = token.hashCode();
        int index = Math.floorMod(hash, DIM);
        vector[index] += (hash & 1) == 0 ? weight : -weight;
    }

    static List<Hit> search(String question, List<Chunk> chunks, List<double[]> vectors) {
        double[] query = embed(question);
        List<Hit> hits = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            double score = 0;
            double[] v = vectors.get(i);
            for (int d = 0; d < DIM; d++) {
                score += query[d] * v[d];
            }
            if (score >= MIN_SCORE) {
                hits.add(new Hit(chunks.get(i), score));
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed());
        return hits.subList(0, Math.min(TOP_K, hits.size()));
    }

    static void chat(String prompt) throws Exception {
        if (LLM_KEY.isBlank()) {
            System.out.println("\n（未设置 LLM_API_KEY，跳过真实调用。生产里就是下面这一次流式请求）");
            System.out.println("  POST " + LLM_BASE + "/chat/completions  model=" + LLM_MODEL + "  stream=true");
            return;
        }
        JSONObject body = new JSONObject().fluentPut("model", LLM_MODEL).fluentPut("stream", true)
                .fluentPut("temperature", 0.2)
                .fluentPut("messages", List.of(
                        new JSONObject().fluentPut("role", "system")
                                .fluentPut("content", "只依据资料回答，用[1][2]标注依据，资料没有就说不知道。"),
                        new JSONObject().fluentPut("role", "user").fluentPut("content", prompt)));

        HttpRequest request = HttpRequest.newBuilder(URI.create(LLM_BASE + "/chat/completions"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + LLM_KEY)
                .timeout(Duration.ofMinutes(3))
                .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8))
                .build();
        HttpResponse<Stream<String>> response = HTTP.send(request, HttpResponse.BodyHandlers.ofLines());
        try (Stream<String> lines = response.body()) {
            lines.forEach(line -> {
                if (!line.startsWith("data:") || line.contains("[DONE]")) {
                    return;
                }
                try {
                    String delta = JSON.parseObject(line.substring(5).strip())
                            .getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("delta").getString("content");
                    if (delta != null) {
                        System.out.print(delta);
                        System.out.flush();
                    }
                } catch (RuntimeException ignored) {
                    // 心跳行
                }
            });
        }
        System.out.println();
    }

    static String suffix(String source) {
        int dot = source.lastIndexOf('.');
        return dot < 0 ? source : source.substring(dot + 1);
    }

    static String shortName(String source) {
        int slash = source.lastIndexOf('/');
        return slash < 0 ? source : source.substring(slash + 1);
    }

    static String oneLine(String text, int max) {
        String flat = text.replaceAll("\\s+", " ").strip();
        return flat.length() <= max ? flat : flat.substring(0, max) + "…";
    }
}
