package com.advancedjava.agentscope.lab.eval;

import com.advancedjava.agentscope.lab.loop.LoopBudget;
import com.advancedjava.agentscope.lab.model.FakeModel;
import com.advancedjava.agentscope.lab.rag.Chunk;
import com.advancedjava.agentscope.lab.rag.KnowledgeBase;
import com.advancedjava.agentscope.lab.tool.CalculatorTool;
import com.advancedjava.agentscope.lab.tool.ToolRegistry;
import org.junit.Test;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 评测执行器：通过判定、指标聚合、无效引用、基线（无工具）对比。
 */
public class EvalRunnerTest {

    private static final String FINAL_OK =
            "{\"answer\":\"结果是20\",\"citations\":[\"k#0\"]}";

    private KnowledgeBase kb() {
        return new KnowledgeBase(List.of(
                new Chunk("k#0", "k", "工具规范", "单次任务工具调用上限 12 次")));
    }

    private EvalCase calcCase() {
        return new EvalCase("c1", "算 (2+3)*4", List.of("20"), true);
    }

    @Test
    public void shouldPassWhenAnswerContainsKeywordsAndCitationsValid() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("calculator", "{\"expression\":\"(2+3)*4\"}"),
                FakeModel.text(FINAL_OK));
        EvalRunner runner = new EvalRunner("sys", fake,
                new ToolRegistry().register(new CalculatorTool()),
                LoopBudget.defaults(), kb());

        EvalReport report = runner.run("完整工具", List.of(calcCase()));

        assertThat(report.total(), is(1));
        assertThat(report.passed(), is(1));
        assertThat(report.passRate(), is(1.0));
        assertThat(report.citationValidRate(), is(1.0));
        assertThat(report.avgRounds(), is(2.0));
        assertThat(report.avgToolCalls(), is(1.0));
        assertThat(report.format(), containsString("通过 1/1"));
    }

    @Test
    public void shouldFailWhenAnswerMissesKeyword() {
        FakeModel fake = new FakeModel(FakeModel.text(
                "{\"answer\":\"无关回答\",\"citations\":[]}"));
        EvalRunner runner = new EvalRunner("sys", fake,
                new ToolRegistry().register(new CalculatorTool()),
                LoopBudget.defaults(), kb());

        EvalReport report = runner.run("完整工具", List.of(
                new EvalCase("c2", "问", List.of("Viterbi"), false)));

        assertThat(report.passed(), is(0));
        assertThat(report.passRate(), is(0.0));
        assertThat(report.results().get(0).reason(),
                containsString("缺少关键词 [Viterbi]"));
    }

    @Test
    public void shouldFailOnInvalidCitation() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("calculator", "{\"expression\":\"(2+3)*4\"}"),
                FakeModel.text("{\"answer\":\"20\",\"citations\":[\"no-such-id\"]}"));
        EvalRunner runner = new EvalRunner("sys", fake,
                new ToolRegistry().register(new CalculatorTool()),
                LoopBudget.defaults(), kb());

        EvalReport report = runner.run("完整工具", List.of(calcCase()));

        assertThat(report.passed(), is(0));
        assertThat(report.results().get(0).reason(), containsString("引用了不存在的 chunk"));
        assertThat(report.citationValidRate(), is(0.0));
    }

    @Test
    public void shouldFailToolRequiredCaseInBaselineMode() {
        // 基线：空工具注册表，即便模型答对关键词，未调用工具也要判失败
        FakeModel fake = new FakeModel(FakeModel.text(
                "{\"answer\":\"结果是20\",\"citations\":[]}"));
        EvalRunner baseline = new EvalRunner("sys", fake, new ToolRegistry(),
                LoopBudget.defaults(), null);

        EvalReport report = baseline.run("无工具基线", List.of(calcCase()));

        assertThat(report.passed(), is(0));
        assertThat(report.results().get(0).reason(), containsString("未发生"));
        assertThat(report.avgToolCalls(), is(0.0));
    }

    @Test
    public void shouldAggregateMetricsAcrossCases() {
        FakeModel fake = new FakeModel(
                FakeModel.toolCall("calculator", "{\"expression\":\"(2+3)*4\"}"),
                FakeModel.text(FINAL_OK),
                FakeModel.text("{\"answer\":\"没有这个词\",\"citations\":[]}"));
        EvalRunner runner = new EvalRunner("sys", fake,
                new ToolRegistry().register(new CalculatorTool()),
                LoopBudget.defaults(), kb());

        EvalReport report = runner.run("完整工具", List.of(
                calcCase(),
                new EvalCase("c2", "问", List.of("Viterbi"), false)));

        assertThat(report.total(), is(2));
        assertThat(report.passed(), is(1));
        assertThat(report.passRate(), is(0.5));
        assertThat(report.avgRounds(), is(1.5)); // (2 + 1) / 2
        assertThat(report.format(), containsString("通过 1/2"));
    }
}
