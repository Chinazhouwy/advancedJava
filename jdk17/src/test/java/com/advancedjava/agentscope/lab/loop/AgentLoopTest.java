package com.advancedjava.agentscope.lab.loop;

import com.advancedjava.agentscope.lab.model.ChatMessage;
import com.advancedjava.agentscope.lab.model.FakeModel;
import com.advancedjava.agentscope.lab.model.ModelResponse;
import com.advancedjava.agentscope.lab.model.ToolCall;
import com.advancedjava.agentscope.lab.tool.CalculatorTool;
import com.advancedjava.agentscope.lab.tool.ToolRegistry;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 手写主循环测试：全离线（FakeModel），覆盖正常链、JSON修复、
 * 预算耗尽、未知工具、重复检测、网关错误。
 */
public class AgentLoopTest {

    private static final String FINAL_JSON =
            "{\"answer\":\"等于14\",\"citations\":[\"x#0\"]}";

    private AgentLoop loop(FakeModel fake, ToolRegistry registry, LoopBudget budget) {
        return new AgentLoop("系统提示", fake, registry, budget, null, Map.of());
    }

    private ToolRegistry calculatorRegistry() {
        return new ToolRegistry().register(new CalculatorTool());
    }

    @Test
    public void shouldCompleteWhenModelAnswersDirectly() {
        FakeModel fake = new FakeModel(FakeModel.text(
                "{\"answer\":\"你好\",\"citations\":[]}"));

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults()).run("你好");

        assertThat(result.stopReason(), is(StopReason.COMPLETED));
        assertThat(result.answer(), is("你好"));
        assertThat(result.rounds(), is(1));
        assertThat(result.toolCalls(), is(0));
    }

    @Test
    public void shouldExecuteToolChainAndReturnCitations() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("calculator", "{\"expression\":\"2+3*4\"}"),
                FakeModel.text(FINAL_JSON));

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults())
                .run("(2+3)*4 等于多少");

        assertThat(result.stopReason(), is(StopReason.COMPLETED));
        assertThat(result.answer(), is("等于14"));
        assertThat(result.citations(), is(List.of("x#0")));
        assertThat(result.toolCalls(), is(1));
        assertThat(result.rounds(), is(2));
        // 第二次调用的历史里，工具结果 "14" 已回填
        List<ChatMessage> secondCall = fake.calls().get(1);
        ChatMessage toolMsg = secondCall.get(secondCall.size() - 1);
        assertThat(toolMsg.role(), is("tool"));
        assertThat(toolMsg.toolResults().get(0).output(), is("14"));
    }

    @Test
    public void shouldRepairInvalidJsonOnce() {
        FakeModel fake = new FakeModel(
                FakeModel.text("这不是JSON"),
                FakeModel.text("{\"answer\":\"修复后\",\"citations\":[]}"));

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults())
                .run("问");

        assertThat(result.stopReason(), is(StopReason.COMPLETED));
        assertThat(result.answer(), is("修复后"));
        assertThat(fake.calls().size(), is(2));
        // 修复请求包含明确的错误信息
        List<ChatMessage> secondCall = fake.calls().get(1);
        boolean hasRepairRequest = secondCall.stream()
                .anyMatch(m -> "user".equals(m.role())
                        && m.content() != null && m.content().contains("不是合法 JSON"));
        assertTrue(hasRepairRequest);
    }

    @Test
    public void shouldStopWithBadJsonWhenRepairFails() {
        FakeModel fake = new FakeModel(
                FakeModel.text("第一次乱码"),
                FakeModel.text("第二次乱码"));

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults())
                .run("问");

        assertThat(result.stopReason(), is(StopReason.BAD_JSON));
        assertThat(result.answer(), is(nullValue()));
        assertThat(result.rawContent(), is("第二次乱码"));
        assertThat(fake.calls().size(), is(2)); // 修复只给 1 次机会
    }

    @Test
    public void shouldStopWhenRoundBudgetExhausted() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("calculator", "{\"expression\":\"1+1\"}"),
                FakeModel.toolCall("calculator", "{\"expression\":\"2+2\"}"),
                FakeModel.text(FINAL_JSON)); // 第三次调用不应发生
        LoopBudget tight = new LoopBudget(2, 12, 60_000);

        LoopResult result = loop(fake, calculatorRegistry(), tight).run("算");

        assertThat(result.stopReason(), is(StopReason.ROUND_LIMIT));
        assertThat(result.rounds(), is(2));
        assertThat(result.toolCalls(), is(2));
        assertThat(fake.calls().size(), is(2));
    }

    @Test
    public void shouldStopWhenToolBudgetExhausted() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("calculator", "{\"expression\":\"1+1\"}"),
                FakeModel.toolCall("calculator", "{\"expression\":\"2+2\"}"),
                FakeModel.text(FINAL_JSON));
        LoopBudget tight = new LoopBudget(8, 1, 60_000);

        LoopResult result = loop(fake, calculatorRegistry(), tight).run("算");

        assertThat(result.stopReason(), is(StopReason.TOOL_LIMIT));
        assertThat(result.toolCalls(), is(1)); // 只执行了 1 次，第 2 次被预算拦截
        assertThat(result.rounds(), is(2));
    }

    @Test
    public void shouldSelfCorrectOnUnknownTool() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("no_such_tool", "{}"),
                FakeModel.text("{\"answer\":\"换个方式答\",\"citations\":[]}"));

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults())
                .run("问");

        assertThat(result.stopReason(), is(StopReason.COMPLETED));
        // 第二轮历史里带着 unknown tool 错误，模型据此自纠
        List<ChatMessage> secondCall = fake.calls().get(1);
        ChatMessage toolMsg = secondCall.get(secondCall.size() - 1);
        assertThat(toolMsg.toolResults().get(0).output(), containsString("unknown tool"));
    }

    @Test
    public void shouldStopOnRepeatedIdenticalToolCall() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("calculator", "{\"expression\":\"1+1\"}"),
                FakeModel.toolCall("calculator", "{\"expression\":\"1+1\"}"),
                FakeModel.text(FINAL_JSON)); // 不应到达

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults())
                .run("算");

        assertThat(result.stopReason(), is(StopReason.REPEATED_TOOL));
        assertThat(result.toolCalls(), is(1)); // 第二次相同调用未执行
        assertThat(fake.calls().size(), is(2));
    }

    @Test
    public void shouldStopOnErrorWhenGatewayThrows() {
        FakeModel fake = new FakeModel(); // 空脚本 → chat 抛异常

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults())
                .run("问");

        assertThat(result.stopReason(), is(StopReason.ERROR));
        assertThat(result.rawContent(), containsString("模型调用失败"));
    }

    @Test
    public void shouldReplyOneToolMessagePerParallelCall() {
        // 一轮里两个并行 tool_calls：OpenAI 协议要求两条 tool 消息一一对应
        ModelResponse parallel = new ModelResponse("", List.of(
                new ToolCall("c1", "calculator", "{\"expression\":\"1+1\"}"),
                new ToolCall("c2", "calculator", "{\"expression\":\"2+2\"}")), 10, 5);
        FakeModel fake = new FakeModel(parallel, FakeModel.text(FINAL_JSON));

        LoopResult result = loop(fake, calculatorRegistry(), LoopBudget.defaults())
                .run("并行算两题");

        assertThat(result.stopReason(), is(StopReason.COMPLETED));
        assertThat(result.toolCalls(), is(2));
        List<ChatMessage> secondCall = fake.calls().get(1);
        long toolMessages = secondCall.stream()
                .filter(m -> "tool".equals(m.role()))
                .count();
        assertThat(toolMessages, is(2L));
    }
}
