package com.advancedjava.agentscope.lab.model;

import io.agentscope.core.message.Msg;
import io.agentscope.core.message.MsgRole;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import org.junit.Test;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 内部消息 → agentscope Msg 的翻译测试（不触发网络）。
 */
public class AgentScopeTranslatorTest {

    @Test
    public void shouldTranslateAllFourRoles() {
        List<Msg> msgs = AgentScopeTranslator.toMsgs(List.of(
                ChatMessage.system("你是助手"),
                ChatMessage.user("问题"),
                ChatMessage.assistantCalls(
                        List.of(new ToolCall("c1", "knowledge_search", "{\"query\":\"x\"}"))),
                ChatMessage.toolResults(
                        List.of(new ToolResult("c1", "knowledge_search", "命中1条")))));

        assertThat(msgs.size(), is(4));
        assertThat(msgs.get(0).getRole(), is(MsgRole.SYSTEM));
        assertThat(msgs.get(0).getTextContent(), is("你是助手"));
        assertThat(msgs.get(1).getRole(), is(MsgRole.USER));
        assertThat(msgs.get(1).getTextContent(), is("问题"));

        assertThat(msgs.get(2).hasContentBlocks(ToolUseBlock.class), is(true));
        ToolUseBlock call = msgs.get(2).getFirstContentBlock(ToolUseBlock.class);
        assertThat(call.getName(), is("knowledge_search"));
        assertThat(call.getId(), is("c1"));

        ToolResultBlock result = msgs.get(3).getFirstContentBlock(ToolResultBlock.class);
        assertThat(msgs.get(3).getRole(), is(MsgRole.TOOL));
        assertThat(result.getId(), is("c1"));
        assertThat(result.getName(), is("knowledge_search"));
    }

    @Test
    public void shouldTranslateEmptyToolsToNullSchema() {
        assertThat(AgentScopeTranslator.toSchemas(List.of()), is(nullValue()));
        assertThat(AgentScopeTranslator.toSchemas(null), is(nullValue()));
    }

    @Test
    public void shouldTranslateToolSpecToSchema() {
        var schemas = AgentScopeTranslator.toSchemas(List.of(
                new ToolSpec("calculator", "算术计算",
                        java.util.Map.of("type", "object"))));
        assertThat(schemas.size(), is(1));
        assertThat(schemas.get(0).getName(), is("calculator"));
        assertThat(schemas.get(0).getDescription(), is("算术计算"));
    }
}
