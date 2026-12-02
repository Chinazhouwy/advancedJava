package com.advancedjava.agentscope.lab.memory;

import com.advancedjava.agentscope.lab.model.ChatMessage;
import com.advancedjava.agentscope.lab.model.FakeModel;
import org.junit.Test;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 记忆压缩测试：阈值触发、保留尾部、摘要请求内容、摘要失败降级。
 */
public class MessageHistoryTest {

    @Test
    public void shouldNotCompactBelowThreshold() {
        FakeModel fake = new FakeModel();
        MessageHistory history = new MessageHistory(fake);
        for (int i = 0; i < 16; i++) {
            assertFalse(history.add(ChatMessage.user("消息" + i)));
        }
        assertThat(history.size(), is(16));
        assertThat(fake.calls().isEmpty(), is(true));
    }

    @Test
    public void shouldCompactAtSeventeenthMessageAndKeepLastSix() {
        FakeModel fake = new FakeModel(FakeModel.text("第1至11条的摘要内容"));
        MessageHistory history = new MessageHistory(fake);
        for (int i = 0; i < 16; i++) {
            history.add(ChatMessage.user("消息" + i));
        }

        boolean compacted = history.add(ChatMessage.user("消息16"));

        assertTrue(compacted);
        assertThat(history.size(), is(7));
        assertThat(history.all().get(0).content(), startsWith("[记忆摘要]"));
        assertThat(history.all().get(0).content(), containsString("第1至11条的摘要内容"));
        // 最近 6 条原样保留
        assertThat(history.all().get(6).content(), is("消息16"));
        assertThat(history.all().get(1).content(), is("消息11"));
        // 摘要请求里包含最早的消息
        var summaryCall = fake.calls().get(0);
        assertThat(summaryCall.get(1).content(), containsString("消息0"));
    }

    @Test
    public void shouldKeepHistoryWhenSummaryFails() {
        FakeModel fake = new FakeModel(); // 空脚本 → chat 抛异常
        MessageHistory history = new MessageHistory(fake);
        for (int i = 0; i < 16; i++) {
            history.add(ChatMessage.user("消息" + i));
        }

        boolean compacted = history.add(ChatMessage.user("消息16"));

        assertFalse(compacted);
        assertThat(history.size(), is(17)); // 降级：原历史保持不变，不阻断对话
    }
}
