package com.advancedjava.agentscope.lab.tool;

import com.advancedjava.agentscope.lab.model.ToolSpec;

import java.util.List;
import java.util.Map;

/**
 * 计算器工具：演示最小输入契约——单个必填字符串参数，失败信息对模型可读。
 */
public class CalculatorTool implements Tool {

    @Override
    public ToolSpec spec() {
        return new ToolSpec(
                "calculator",
                "计算算术表达式，支持加减乘除、括号和小数",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "expression", Map.of(
                                        "type", "string",
                                        "description", "算术表达式，例如 (2+3)*4")),
                        "required", List.of("expression")));
    }

    @Override
    public String execute(Map<String, Object> args) {
        Object raw = args.get("expression");
        String expr = raw == null ? "" : String.valueOf(raw).trim();
        if (expr.isEmpty()) {
            throw new IllegalArgumentException("expression 不能为空");
        }
        return ExprParser.format(new ExprParser(expr).parse());
    }
}
