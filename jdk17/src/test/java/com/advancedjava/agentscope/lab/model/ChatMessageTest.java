package com.advancedjava.agentscope.lab.model;

import org.junit.Test;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 对话消息工厂方法测试。
 */
public class ChatMessageTest {

    @Test
    public void shouldCreateFourKindOfMessages() {
        assertThat(ChatMessage.system("s").role(), is("system"));
        assertThat(ChatMessage.user("q").role(), is("user"));
        assertThat(ChatMessage.assistant("a").content(), is("a"));
        ChatMessage toolMsg = ChatMessage.toolResults(
                List.of(new ToolResult("call_1", "search", "ok")));
        assertThat(toolMsg.role(), is("tool"));
        assertThat(toolMsg.toolResults().get(0).output(), is("ok"));
    }

    @Test
    public void shouldTolerateNullLists() {
        ChatMessage m = new ChatMessage("assistant", null, null, null);
        assertThat(m.toolCalls().isEmpty(), is(true));
        assertThat(m.toolResults().isEmpty(), is(true));
        assertThat(m.content(), is(nullValue()));
    }
}
