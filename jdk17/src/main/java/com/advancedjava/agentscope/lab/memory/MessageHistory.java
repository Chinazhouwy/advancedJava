package com.advancedjava.agentscope.lab.memory;

import com.advancedjava.agentscope.lab.model.ChatMessage;
import com.advancedjava.agentscope.lab.model.ModelGateway;
import com.advancedjava.agentscope.lab.model.ModelResponse;

import java.util.ArrayList;
import java.util.List;

/**
 * 对话消息历史：超过阈值（16 条）触发一次压缩——
 * 旧消息让模型摘要为 1 条，保留最近 6 条，避免上下文无限膨胀。
 *
 * <p>摘要调用失败时降级为不压缩（保持原历史），保证主流程不被记忆故障打断。
 */
public class MessageHistory {

    /** 触发压缩的消息条数阈值（超过才压缩） */
    static final int TRIGGER_THRESHOLD = 16;

    /** 压缩后保留的最近消息条数 */
    static final int KEEP_RECENT = 6;

    private static final String SUMMARY_SYSTEM =
            "你是对话记忆压缩器。把给定对话历史压缩为摘要，保留用户关键事实、"
                    + "已确认结论与未决问题，100字以内，直接输出摘要正文。";

    private final List<ChatMessage> messages = new ArrayList<>();
    private final ModelGateway gateway;

    public MessageHistory(ModelGateway gateway) {
        this.gateway = gateway;
    }

    /**
     * 追加一条消息；若触发压缩且摘要成功返回 true。
     */
    public boolean add(ChatMessage message) {
        messages.add(message);
        return maybeCompact();
    }

    boolean maybeCompact() {
        if (messages.size() <= TRIGGER_THRESHOLD) {
            return false;
        }
        List<ChatMessage> older = new ArrayList<>(
                messages.subList(0, messages.size() - KEEP_RECENT));
        String digest = older.stream()
                .map(this::render)
                .reduce((a, b) -> a + "\n" + b)
                .orElse("");
        try {
            ModelResponse resp = gateway.chat(
                    List.of(ChatMessage.system(SUMMARY_SYSTEM),
                            ChatMessage.user(digest)),
                    List.of());
            String summary = "[记忆摘要] " + resp.content().trim();
            messages.subList(0, messages.size() - KEEP_RECENT).clear();
            messages.add(0, ChatMessage.assistant(summary));
            return true;
        } catch (RuntimeException e) {
            return false; // 摘要失败降级：保持原历史，不阻断对话
        }
    }

    /** 不可变快照，供网关调用使用 */
    public List<ChatMessage> all() {
        return List.copyOf(messages);
    }

    public int size() {
        return messages.size();
    }

    private String render(ChatMessage m) {
        StringBuilder sb = new StringBuilder(m.role()).append(": ");
        if (m.content() != null && !m.content().isBlank()) {
            sb.append(clip(m.content(), 300));
        }
        for (var call : m.toolCalls()) {
            sb.append("[调用 ").append(call.name()).append(']');
        }
        for (var result : m.toolResults()) {
            sb.append("[结果 ").append(clip(result.output(), 100)).append(']');
        }
        return sb.toString();
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
