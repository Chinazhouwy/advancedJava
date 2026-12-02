package com.advancedjava.agentscope.lab.model;

import com.alibaba.fastjson2.JSON;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.OpenAIChatModel;
import io.agentscope.core.model.ToolSchema;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * DeepSeek 网关：唯一允许触碰 agentscope 框架与网络的类。
 *
 * <p>内置退避重试（最多 2 次，线性间隔），重试等待时间计入外层任务时限预算。
 */
public class DeepSeekGateway implements ModelGateway {

    private static final int MAX_RETRY = 2;

    private final OpenAIChatModel model;

    public DeepSeekGateway(String baseUrl, String apiKey, String modelName) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException(
                    "缺少 DEMO_AI_API_KEY，请先执行: set -a; source .env; set +a");
        }
        this.model = OpenAIChatModel.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName(modelName)
                .stream(false)
                .build();
    }

    @Override
    public ModelResponse chat(List<ChatMessage> messages, List<ToolSpec> tools) {
        var msgs = AgentScopeTranslator.toMsgs(messages);
        List<ToolSchema> schemas = AgentScopeTranslator.toSchemas(tools);

        List<ChatResponse> responses = null;
        RuntimeException last = null;
        for (int attempt = 0; attempt <= MAX_RETRY; attempt++) {
            try {
                responses = model.stream(msgs, schemas, GenerateOptions.builder().build())
                        .collectList()
                        .block(Duration.ofSeconds(90));
                break;
            } catch (RuntimeException e) {
                last = e;
                if (attempt == MAX_RETRY) {
                    break;
                }
                try {
                    Thread.sleep(1000L * (attempt + 1));
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("等待模型重试被中断", ie);
                }
            }
        }
        if (responses == null) {
            throw new IllegalStateException(
                    "模型调用失败（已重试 " + MAX_RETRY + " 次）: " + last.getMessage(), last);
        }
        return merge(responses);
    }

    /** 合并（可能分片的）流式响应为单个 ModelResponse */
    private ModelResponse merge(List<ChatResponse> responses) {
        if (responses.isEmpty()) {
            throw new IllegalStateException("模型无响应");
        }
        StringBuilder text = new StringBuilder();
        List<ToolCall> calls = new ArrayList<>();
        int in = 0;
        int out = 0;
        for (ChatResponse r : responses) {
            ChatUsage usage = r.getUsage();
            if (usage != null) {
                in += usage.getInputTokens();
                out += usage.getOutputTokens();
            }
            List<ContentBlock> blocks = r.getContent();
            if (blocks == null) {
                continue;
            }
            for (ContentBlock b : blocks) {
                if (b instanceof TextBlock t) {
                    text.append(t.getText());
                } else if (b instanceof ToolUseBlock tu) {
                    String args = tu.getInput() == null
                            ? "{}" : JSON.toJSONString(tu.getInput());
                    calls.add(new ToolCall(tu.getId(), tu.getName(), args));
                }
            }
        }
        return new ModelResponse(text.toString(), calls, in, out);
    }
}
