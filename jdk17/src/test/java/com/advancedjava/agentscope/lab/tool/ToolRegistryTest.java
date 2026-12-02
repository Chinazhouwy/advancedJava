package com.advancedjava.agentscope.lab.tool;

import com.advancedjava.agentscope.lab.model.ToolSpec;
import org.junit.Test;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 工具注册表：未知工具、参数校验、异常兜底、输出截断。
 */
public class ToolRegistryTest {

    private ToolRegistry newRegistry() {
        return new ToolRegistry().register(new CalculatorTool());
    }

    @Test
    public void shouldRejectUnknownTool() {
        ToolExecution r = newRegistry().execute("no_such_tool", "{}");
        assertThat(r.success(), is(false));
        assertThat(r.output(), containsString("unknown tool"));
        assertThat(r.output(), containsString("no_such_tool"));
    }

    @Test
    public void shouldRejectMissingRequiredArgument() {
        ToolExecution r = newRegistry().execute("calculator", "{}");
        assertThat(r.success(), is(false));
        assertThat(r.output(), containsString("缺少必填参数: expression"));
    }

    @Test
    public void shouldRejectInvalidArgumentJson() {
        ToolExecution r = newRegistry().execute("calculator", "{bad json");
        assertThat(r.success(), is(false));
        assertThat(r.output(), containsString("参数不是合法 JSON"));
    }

    @Test
    public void shouldCalculateExpression() {
        ToolExecution r = newRegistry().execute("calculator", "{\"expression\":\"2+3*4\"}");
        assertThat(r.success(), is(true));
        assertThat(r.output(), is("14"));
    }

    @Test
    public void shouldWrapBrokenExpressionAsErrorResult() {
        ToolExecution r = newRegistry().execute("calculator", "{\"expression\":\"2+\"}");
        assertThat(r.success(), is(false));
        assertThat(r.output(), containsString("工具执行异常"));
        assertThat(r.output(), containsString("表达式不完整"));
    }

    @Test
    public void shouldTruncateLongOutput() {
        Tool huge = new Tool() {
            @Override
            public ToolSpec spec() {
                return new ToolSpec("huge", "返回超长内容", Map.of("type", "object"));
            }

            @Override
            public String execute(Map<String, Object> args) {
                return "x".repeat(3000);
            }
        };
        ToolExecution r = new ToolRegistry().register(huge).execute("huge", "{}");
        assertThat(r.success(), is(true));
        assertThat(r.output().endsWith("[truncated]"), is(true));
        assertThat(r.output().length() < 2100, is(true));
    }

    @Test
    public void shouldRejectDuplicateRegistration() {
        ToolRegistry registry = new ToolRegistry().register(new CalculatorTool());
        try {
            registry.register(new CalculatorTool());
            fail("重复注册应抛异常");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("calculator"));
        }
    }
}
