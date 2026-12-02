package com.advancedjava.rag;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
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
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 生产形态的 RAG：向量化、向量库、生成全是 HTTP API，代码只负责"调什么、传什么"。
 *
 * <p>两条链路，对应真实系统里的两个服务：
 * <pre>
 *   写入（离线/定时跑）  文档 → 切块 → 批量 embedding → upsert 向量库
 *   查询（在线接口）    问题 → embedding → 检索 topK → 拼 prompt → LLM 流式
 * </pre>
 *
 * <p>默认 {@code MOCK=true}：不连任何服务，把每一步真实的 HTTP 请求原样打印出来。
 * 想真跑就把 {@code MOCK=false}，再填 4 个地址（协议都是通用的）：
 * <pre>
 *   EMBED_BASE_URL   OpenAI 兼容，如 阿里百炼 compatible-mode/v1、硅基流动
 *   VECTOR_URL       向量库，Qdrant/Milvus 都是 REST；换库只改这一个方法
 *   LLM_BASE_URL     OpenAI 兼容，如 DeepSeek、通义、OpenAI
 *
 * DOCS_DIR 可选：指向一个 md 目录就换成真实语料，不设则用 3 条内置样例。
 * </pre>
 *
 * 运行：mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.rag.RagProductionDemo
 */
public class RagProductionDemo {

    // ===== 配置：生产从配置中心来，这里读环境变量 =====
    static final boolean MOCK = Boolean.parseBoolean(env("MOCK", "true"));
    static final String EMBED_BASE = env("EMBED_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode/v1");
    static final String EMBED_KEY = env("EMBED_API_KEY", "");
    static final String EMBED_MODEL = env("EMBED_MODEL", "text-embedding-v3");
    static final String VECTOR_URL = env("VECTOR_URL", "http://127.0.0.1:6333");
    static final String COLLECTION = env("COLLECTION", "kb_docs");
    static final String LLM_BASE = env("LLM_BASE_URL", "https://api.deepseek.com/v1");
    static final String LLM_KEY = env("LLM_API_KEY", "");
    static final String LLM_MODEL = env("LLM_MODEL", "deepseek-chat");

    static final int BATCH = 16;          // 一次 embedding 带多少条：越大越省钱，越容易超时
    static final int TOP_K = 3;           // 召回几条进上下文
    static final double MIN_SCORE = 0.3;  // 低于这个分数不进上下文，宁缺毋滥

    static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /** 切片。id 是文档+序号的 UUID：同一段内容重复导入会覆盖，不会堆重复数据。 */
    record Chunk(String id, String source, String heading, String text) {
    }

    /** 检索结果，带回来源，方便前端展示引用。 */
    record Hit(double score, String source, String text) {
    }

    static List<Chunk> chunks = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        // 【1】离线：切块
        chunks = load(env("DOCS_DIR", ""));
        System.out.println("【1】切块：" + chunks.size() + " 个");

        // 【2】离线：向量化 + 写库（可定时跑，也可由上传事件触发）
        System.out.println("\n【2】写入链路");
        ingest();

        // 【3】在线：检索
        String question = args.length > 0 ? String.join(" ", args) : "线程池的核心线程会被回收吗";
        System.out.println("\n【3】查询链路：" + question);
        List<Hit> hits = search(question);

        StringBuilder context = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            System.out.printf("  [%d] 分数 %.3f  %s%n", i + 1, hits.get(i).score(), hits.get(i).text());
            context.append('[').append(i + 1).append("] ").append(hits.get(i).text()).append('\n');
        }

        String prompt = "资料：\n" + context + "\n问题：" + question;
        System.out.println("\n【4】拼好的提示词\n" + prompt);

        // 【4】在线：生成
        System.out.println("\n【5】生成（流式）");
        chat(prompt);
    }

    /** 读目录下的 md/txt 并切块；目录不存在就用内置样例，保证 demo 随时能跑。 */
    static List<Chunk> load(String dir) throws Exception {
        List<String[]> docs = new ArrayList<>();   // [来源, 正文]
        if (!dir.isBlank() && Files.isDirectory(Path.of(dir))) {
            try (Stream<Path> files = Files.walk(Path.of(dir))) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                    String name = file.getFileName().toString().toLowerCase();
                    if (name.endsWith(".md") || name.endsWith(".txt")) {
                        docs.add(new String[]{Path.of(dir).relativize(file).toString(), Files.readString(file, StandardCharsets.UTF_8)});
                    }
                }
            }
        }
        if (docs.isEmpty()) {
            for (String sample : SAMPLE) {
                docs.add(new String[]{"sample.md", sample});
            }
        }

        List<Chunk> result = new ArrayList<>();
        for (String[] doc : docs) {
            String[] pieces = doc[1].split("\n\n");
            for (int i = 0; i < pieces.length; i++) {
                String text = pieces[i].strip();
                if (text.isEmpty()) {
                    continue;
                }
                String id = UUID.nameUUIDFromBytes((doc[0] + "#" + i).getBytes(StandardCharsets.UTF_8)).toString();
                result.add(new Chunk(id, doc[0], heading(text), text));
            }
        }
        return result;
    }

    /** 批量向量化 → 写向量库。生产里这段是独立的同步任务，失败可重试，靠稳定 id 保证幂等。 */
    static void ingest() throws Exception {
        for (int from = 0; from < chunks.size(); from += BATCH) {
            List<Chunk> batch = chunks.subList(from, Math.min(from + BATCH, chunks.size()));
            JSONArray vectors = embed(batch.stream().map(Chunk::text).toList());

            JSONArray points = new JSONArray();
            for (int i = 0; i < batch.size(); i++) {
                Chunk chunk = batch.get(i);
                points.add(new JSONObject()
                        .fluentPut("id", chunk.id())
                        .fluentPut("vector", vectors.getJSONArray(i))
                        .fluentPut("payload", new JSONObject()
                                .fluentPut("text", chunk.text())
                                .fluentPut("source", chunk.source())
                                .fluentPut("heading", chunk.heading())));
            }
            put("/collections/" + COLLECTION + "/points?wait=true",
                    new JSONObject().fluentPut("points", points));
        }
    }

    /** OpenAI 兼容的 /v1/embeddings，一次问一批。 */
    static JSONArray embed(List<String> texts) throws Exception {
        JSONObject body = new JSONObject().fluentPut("model", EMBED_MODEL).fluentPut("input", texts);
        if (MOCK) {
            trace("POST", EMBED_BASE + "/embeddings", body);
            JSONArray data = new JSONArray();
            for (int i = 0; i < texts.size(); i++) {
                data.add(new JSONObject().fluentPut("index", i).fluentPut("embedding", new JSONArray(List.of(0.01, -0.02, 0.03))));
            }
            return data;
        }
        JSONArray vectors = new JSONArray();
        JSONArray data = call("POST", EMBED_BASE + "/embeddings", body, EMBED_KEY).getJSONArray("data");
        for (int i = 0; i < data.size(); i++) {
            vectors.add(data.getJSONObject(i).getJSONArray("embedding"));
        }
        return vectors;
    }

    /** 向量库检索。换成 Milvus/ES 就是改这一个方法里的 URL 和字段名。 */
    static List<Hit> search(String question) throws Exception {
        JSONObject body = new JSONObject()
                .fluentPut("query", embed(List.of(question)).getJSONArray(0))
                .fluentPut("limit", TOP_K)
                .fluentPut("with_payload", true)
                .fluentPut("score_threshold", MIN_SCORE);

        List<Hit> hits = new ArrayList<>();
        if (MOCK) {
            trace("POST", VECTOR_URL + "/collections/" + COLLECTION + "/points/query", body);
            // MOCK 没有真模型，用字面重合度假装相似度，保证打印出来的结果说得通
            List<Chunk> ranked = chunks.stream()
                    .sorted((a, b) -> Double.compare(mockScore(b.text(), question), mockScore(a.text(), question)))
                    .limit(TOP_K)
                    .toList();
            for (Chunk c : ranked) {
                double score = mockScore(c.text(), question);
                if (score >= MIN_SCORE) {
                    hits.add(new Hit(score, c.source(), c.text()));
                }
            }
            return hits;
        }
        JSONObject result = call("POST", VECTOR_URL + "/collections/" + COLLECTION + "/points/query", body, null);
        JSONArray points = result.getJSONObject("result").getJSONArray("points");
        for (int i = 0; i < points.size(); i++) {
            JSONObject point = points.getJSONObject(i);
            JSONObject payload = point.getJSONObject("payload");
            hits.add(new Hit(point.getDoubleValue("score"), payload.getString("source"), payload.getString("text")));
        }
        return hits;
    }

    /** /v1/chat/completions，stream=true，逐行读 SSE 的 data: 事件。 */
    static void chat(String prompt) throws Exception {
        JSONArray messages = new JSONArray();
        messages.add(new JSONObject().fluentPut("role", "system")
                .fluentPut("content", "只依据资料回答，用[1][2]标注依据，资料里没有就说不知道。"));
        messages.add(new JSONObject().fluentPut("role", "user").fluentPut("content", prompt));

        JSONObject body = new JSONObject()
                .fluentPut("model", LLM_MODEL)
                .fluentPut("stream", true)
                .fluentPut("temperature", 0.2)
                .fluentPut("messages", messages);

        if (MOCK) {
            trace("POST", LLM_BASE + "/chat/completions", body);
            System.out.println("\n（演示回答）核心线程默认常驻、不会被回收，只有 allowCoreThreadTimeOut(true) 后才会按 keepAliveTime 退出 [1]。");
            return;
        }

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
                    JSONArray choices = JSON.parseObject(line.substring(5).strip()).getJSONArray("choices");
                    String delta = choices.getJSONObject(0).getJSONObject("delta").getString("content");
                    if (delta != null) {
                        System.out.print(delta);
                        System.out.flush();
                    }
                } catch (RuntimeException ignored) {
                    // 心跳行/空行
                }
            });
        }
        System.out.println();
    }

    static void put(String path, JSONObject body) throws Exception {
        if (MOCK) {
            trace("PUT", VECTOR_URL + path, body);
        } else {
            call("PUT", VECTOR_URL + path, body, null);
        }
    }

    /** 最小 HTTP 封装：真实项目用官方 SDK，这里为了让"发了什么"一眼可见。 */
    static JSONObject call(String method, String url, JSONObject body, String key) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofMinutes(2));
        if (key != null && !key.isBlank()) {
            builder.header("Authorization", "Bearer " + key);
        }
        HttpRequest request = builder.method(method,
                HttpRequest.BodyPublishers.ofString(body.toJSONString(), StandardCharsets.UTF_8)).build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() >= 300) {
            throw new IllegalStateException(url + " -> " + response.statusCode() + " " + abbreviate(response.body(), 200));
        }
        return response.body().isBlank() ? new JSONObject() : JSON.parseObject(response.body());
    }

    /** MOCK 模式：把真实会发出的请求打出来，这就是"生产里怎么用"。 */
    static void trace(String method, String url, JSONObject body) {
        System.out.printf("  → %s %s%n", method, url);
        System.out.println("    " + abbreviate(body.toJSONString(), 200));
    }

    /** MOCK 专用：用二字重合度冒充余弦相似度，只为让 demo 输出自洽。 */
    static double mockScore(String text, String question) {
        int hit = 0;
        for (int i = 0; i + 1 < question.length(); i++) {
            if (text.contains(question.substring(i, i + 2))) {
                hit++;
            }
        }
        return Math.min(0.95, 0.30 + 0.1 * hit);
    }

    static String heading(String block) {
        String first = block.split("\n")[0];
        return first.startsWith("#") ? first.replace("#", "").strip() : "";
    }

    static String abbreviate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…(" + text.length() + " 字符)";
    }

    static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    /** 没有 docs 目录时用的样例，形态和真实文档一致。 */
    static final List<String> SAMPLE = List.of(
        "线程池的核心线程默认不会被回收。核心线程创建后即使空闲也常驻，"
            + "只有调用 allowCoreThreadTimeOut(true) 后，空闲超过 keepAliveTime 才会退出。",
        "线程池的任务提交流程：线程数少于 corePoolSize 时直接新建核心线程；"
            + "核心线程满了进 workQueue 排队；队列满了才扩到 maximumPoolSize；两者都满才走拒绝策略。",
        "MySQL 的联合索引遵循最左前缀原则。查询条件跳过第一列，后续列无法用于定位，索引失效；"
            + "范围查询之后的列也用不上索引。");
}
