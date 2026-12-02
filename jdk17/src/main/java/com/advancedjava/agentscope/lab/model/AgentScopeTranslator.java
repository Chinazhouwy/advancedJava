package com.advancedjava.agentscope.lab.model;

import com.alibaba.fastjson2.JSON;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.model.ToolSchema;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * 内部统一消息 → agentscope 类型的翻译器。
 *
 * <p>每条消息只调用一次 content(...)，多块内容先收集再整体传入，
 * 避免 builder 覆盖/追加语义带来的歧义。
 */
public final class AgentScopeTranslator {

    private AgentScopeTranslator() {
    }

    /** 翻译工具描述；空工具集返回 null（OpenAI 协议省略 tools 字段） */
    public static List<ToolSchema> toSchemas(List<ToolSpec> tools) {
        if (tools == null || tools.isEmpty()) {
            return null;
        }
        List<ToolSchema> schemas = new ArrayList<>();
        for (ToolSpec t : tools) {
            schemas.add(ToolSchema.builder()
                    .name(t.name())
                    .description(t.description())
                    .parameters(new HashMap<>(t.parameters()))
                    .build());
        }
        return schemas;
    }

    /** 翻译消息列表为 agentscope Msg 列表 */
    public static List<Msg> toMsgs(List<ChatMessage> messages) {
        List<Msg> msgs = new ArrayList<>();
        for (ChatMessage m : messages) {
            Msg.Builder builder = Msg.builder().role(toRole(m.role()));
            List<ContentBlock> blocks = toBlocks(m);
            if (blocks.isEmpty()) {
                builder.textContent(m.content() == null ? "" : m.content());
            } else {
                builder.content(blocks);
            }
            msgs.add(builder.build());
        }
        return msgs;
    }

    private static MsgRole toRole(String role) {
        return switch (role) {
            case "system" -> MsgRole.SYSTEM;
            case "user" -> MsgRole.USER;
            case "tool" -> MsgRole.TOOL;
            default -> MsgRole.ASSISTANT;
        };
    }

    private static List<ContentBlock> toBlocks(ChatMessage m) {
        List<ContentBlock> blocks = new ArrayList<>();
        if ("tool".equals(m.role())) {
            for (ToolResult r : m.toolResults()) {
                blocks.add(ToolResultBlock.text(r.output()).withIdAndName(r.callId(), r.name()));
            }
            return blocks;
        }
        if (m.content() != null && !m.content().isBlank()) {
            blocks.add(TextBlock.builder().text(m.content()).build());
        }
        for (ToolCall c : m.toolCalls()) {
            String json = c.argumentsJson() == null || c.argumentsJson().isBlank()
                    ? "{}" : c.argumentsJson();
            blocks.add(ToolUseBlock.builder()
                    .id(c.id())
                    .name(c.name())
                    .input(JSON.parseObject(json))
                    .build());
        }
        return blocks;
    }
}
