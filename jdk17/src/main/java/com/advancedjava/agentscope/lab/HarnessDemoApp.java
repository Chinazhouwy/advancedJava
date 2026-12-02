package com.advancedjava.agentscope.lab;

import com.advancedjava.agentscope.lab.eval.EvalCase;
import com.advancedjava.agentscope.lab.eval.EvalReport;
import com.advancedjava.agentscope.lab.eval.EvalRunner;
import com.advancedjava.agentscope.lab.loop.AgentLoop;
import com.advancedjava.agentscope.lab.loop.LoopBudget;
import com.advancedjava.agentscope.lab.loop.LoopResult;
import com.advancedjava.agentscope.lab.memory.CheckpointStore;
import com.advancedjava.agentscope.lab.memory.Recovery;
import com.advancedjava.agentscope.lab.model.ChatMessage;
import com.advancedjava.agentscope.lab.model.DeepSeekGateway;
import com.advancedjava.agentscope.lab.model.ModelGateway;
import com.advancedjava.agentscope.lab.model.ToolSpec;
import com.advancedjava.agentscope.lab.rag.Chunk;
import com.advancedjava.agentscope.lab.rag.KnowledgeBase;
import com.advancedjava.agentscope.lab.rag.LlmReranker;
import com.advancedjava.agentscope.lab.tool.CalculatorTool;
import com.advancedjava.agentscope.lab.tool.KnowledgeReadTool;
import com.advancedjava.agentscope.lab.tool.KnowledgeSearchTool;
import com.advancedjava.agentscope.lab.tool.ToolRegistry;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 全流程演示：RAG 问答 → 记忆压缩 → 评测对比 → 断点恢复。
 *
 * <p>运行前置：{@code set -a; source .env; set +a}
 * <p>运行命令：{@code mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.agentscope.lab.HarnessDemoApp}
 */
public final class HarnessDemoApp {

    private static final String SYSTEM_PROMPT = """
            你是面试知识库助手，只能依据工具返回的资料回答。
            需要资料时先调用 knowledge_search，需要正文时用返回的 id 调用 knowledge_read。
            证据足够后只输出一行 f：{"answer":"...","citations":["chunk-id",...]}
            citations 必须来自实际读取过的 id；资料不足时在 answer 中明确说明缺口。
            输出纪律：禁止任何前后缀文字、寒暄、解释或 Markdown 围栏，JSON 之外不得输出任何字符。
            """;

    private HarnessDemoApp() {
    }

    public static void main(String[] args) throws Exception {
        banner("1. 构建模型与知识库");
        ModelGateway gateway = new DeepSeekGateway(
                envOrDefault("DEMO_AI_BASE_URL", "https://api.deepseek.com"),
                apiKey(),
                envOrDefault("DEMO_AI_MODEL", "deepseek-chat"));
        Path knowledge = Paths.get("src/main/resources/knowledge");
        if (!Files.isDirectory(knowledge)) {
            knowledge = Paths.get("jdk17").resolve(knowledge);
        }
        KnowledgeBase kb = KnowledgeBase.load(knowledge);
        LlmReranker reranker = new LlmReranker(gateway);
        ToolRegistry registry = new ToolRegistry()
                .register(new KnowledgeSearchTool(kb, reranker))
                .register(new KnowledgeReadTool(kb))
                .register(new CalculatorTool());
        List<String> toolNames = registry.specs().stream()
                .map(ToolSpec::name)
                .toList();
        System.out.println("知识库: " + kb.chunks().size() + " 个切块");
        System.out.println("工具: " + toolNames);

        banner("2. 检查点与恢复信息");
        CheckpointStore store = new CheckpointStore(
                Paths.get(".agentscope/workspace/harness-lab/checkpoint.jsonl"));
        Recovery recovery = store.analyze();
        System.out.println("历史事件: " + store.replay().size() + " 条");
        System.out.println("可复用只读工具结果: " + recovery.reusableToolResults().size() + " 条");
        System.out.println("疑似已计费未完成轮次: " + recovery.maybeBilledModelCalls());
        System.out.println("（第二次运行本程序时，此处会显示上次的残留状态）");

        LoopBudget budget = LoopBudget.defaults();

        banner("3. 演示一：RAG + 工具循环问答");
        AgentLoop loop = new AgentLoop(SYSTEM_PROMPT, gateway, registry,
                budget, store, recovery.reusableToolResults());
        LoopResult r1 = loop.run("Checkpoint 机制是什么？断点恢复时已经成功执行的只读工具要不要重跑？");
        r1.trace().forEach(line -> System.out.println("   " + line));
        System.out.println("   终止: " + r1.stopReason()
                + " | 轮次 " + r1.rounds()
                + " | 工具 " + r1.toolCalls()
                + " | tokens " + r1.totalTokens());
        System.out.println("   答案: " + r1.answer());
        for (String id : r1.citations()) {
            String title = kb.byId(id).map(Chunk::title).orElse("⚠ 无效引用");
            System.out.println("   引用: " + id + " → " + title);
        }

        banner("4. 演示二：记忆压缩");
        AgentLoop loop2 = new AgentLoop(SYSTEM_PROMPT, gateway, registry,
                budget, null, Map.of());
        for (int i = 1; i <= 8; i++) {
            loop2.history().add(ChatMessage.user("历史问题" + i));
            loop2.history().add(ChatMessage.assistant("历史回答" + i));
        }
        System.out.println("   注入 16 条历史后 size=" + loop2.history().size());
        LoopResult r2 = loop2.run("根据知识库，Unigram 分词用什么算法找最优路径？");
        System.out.println("   本轮结束后 size=" + loop2.history().size()
                + "（第 17 条触发压缩：旧消息摘要 1 条 + 保留最近 6 条）");
        r2.trace().stream()
                .filter(t -> t.contains("记忆压缩"))
                .forEach(t -> System.out.println("   " + t));
        System.out.println("   答案: " + r2.answer());

        banner("5. 演示三：评测（完整工具 vs 无工具基线）");
        List<EvalCase> cases = List.of(
                new EvalCase("c1-计算器", "用计算器算 (2+3)*4 等于多少？",
                        List.of("20"), true),
                new EvalCase("c2-私有事实", "根据知识库内部规范，单次任务工具调用上限是多少次？",
                        List.of("12"), true),
                new EvalCase("c3-检索问答", "根据知识库，PDF 处理建议按什么切块？",
                        List.of("标题"), true),
                new EvalCase("c4-常识兜底", "ReAct 这个词是哪两个单词的缩写？",
                        List.of("Reasoning", "Acting"), false));
        EvalReport full = new EvalRunner(SYSTEM_PROMPT, gateway, registry, budget, kb)
                .run("完整工具", cases);
        EvalReport baseline = new EvalRunner(SYSTEM_PROMPT, gateway,
                new ToolRegistry(), budget, null)
                .run("无工具基线", cases);
        System.out.print(full.format());
        System.out.print(baseline.format());
        System.out.println("观察：c1-c3 依赖工具或私有语料，基线必然失败；"
                + "c4 是模型常识，两边都能过——差值即工具加 RAG 的增益。");

        banner("6. 演示四：进程级恢复");
        Recovery after = store.analyze();
        System.out.println("本次运行后检查点事件总数: " + store.replay().size());
        System.out.println("可复用工具结果: " + after.reusableToolResults().size() + " 条");
        System.out.println("（完全退出进程再重跑，第 2 步的残留状态与缓存命中会展示断点恢复效果）");
    }

    private static void banner(String title) {
        System.out.println("\n===== " + title + " =====");
    }

    /**
     * 模型凭证：依次探测 DEMO_AI_API_KEY、SPRING_AI_OPENAI_API_KEY，
     * 用第一个能通过 /models 鉴权的（.env 里的 key 换过且会失效，代码不用改）。
     */
    private static String apiKey() {
        List<String> candidates = List.of("DEMO_AI_API_KEY", "SPRING_AI_OPENAI_API_KEY");
        for (String name : candidates) {
            String key = System.getenv(name);
            if (key == null || key.isBlank()) {
                continue;
            }
            if (probeApiKey(key)) {
                System.out.println("模型凭证来源: " + name + "（鉴权通过）");
                return key;
            }
            System.out.println("模型凭证 " + name + " 鉴权失败，尝试下一个候选");
        }
        throw new IllegalStateException(
                "没有可用的模型 API Key，请在 .env 中配置 " + candidates);
    }

    /** 轻量鉴权探测：GET /models，200 视为可用 */
    private static boolean probeApiKey(String apiKey) {
        String baseUrl = envOrDefault("DEMO_AI_BASE_URL", "https://api.deepseek.com");
        try {
            HttpClient client = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/models"))
                    .header("Authorization", "Bearer " + apiKey)
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    private static String envOrDefault(String name, String def) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? def : value;
    }
}
