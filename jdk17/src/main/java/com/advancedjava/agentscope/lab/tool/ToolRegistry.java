package com.advancedjava.agentscope.lab.tool;

import com.advancedjava.agentscope.lab.model.ToolSpec;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具注册表：未知工具拒绝、参数 JSON 解析、必填参数校验、异常兜底、输出截断。
 *
 * <p>所有失败路径都返回结构化的 ToolExecution 而非抛异常——错误信息会作为
 * 工具结果回填给模型，给它一次自我纠正的机会。
 */
public class ToolRegistry {

    /** 单个工具输出给模型的最大字符数，防止撑爆上下文 */
    static final int MAX_OUTPUT_CHARS = 2000;

    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public ToolRegistry register(Tool tool) {
        String name = tool.spec().name();
        if (tools.putIfAbsent(name, tool) != null) {
            throw new IllegalArgumentException("重复注册工具: " + name);
        }
        return this;
    }

    /** 全部工具的模型可见描述 */
    public List<ToolSpec> specs() {
        List<ToolSpec> specs = new ArrayList<>();
        tools.values().forEach(t -> specs.add(t.spec()));
        return specs;
    }

    /**
     * 执行工具（永不抛异常）。
     *
     * @param name          工具名
     * @param argumentsJson 模型给出的参数 JSON
     */
    public ToolExecution execute(String name, String argumentsJson) {
        Tool tool = tools.get(name);
        if (tool == null) {
            return ToolExecution.error("unknown tool: " + name);
        }

        Map<String, Object> args;
        try {
            JSONObject parsed = argumentsJson == null || argumentsJson.isBlank()
                    ? JSON.parseObject("{}") : JSON.parseObject(argumentsJson);
            args = parsed == null ? Map.of() : parsed;
        } catch (RuntimeException e) {
            return ToolExecution.error("参数不是合法 JSON: " + e.getMessage());
        }

        Object required = tool.spec().parameters().get("required");
        if (required instanceof Collection<?> req) {
            for (Object key : req) {
                String k = String.valueOf(key);
                if (!args.containsKey(k)) {
                    return ToolExecution.error("缺少必填参数: " + k);
                }
            }
        }

        try {
            String out = tool.execute(args);
            if (out == null) {
                out = "";
            }
            if (out.length() > MAX_OUTPUT_CHARS) {
                out = out.substring(0, MAX_OUTPUT_CHARS) + "…[truncated]";
            }
            return ToolExecution.ok(out);
        } catch (Exception e) {
            return ToolExecution.error("工具执行异常: " + e.getMessage());
        }
    }
}
