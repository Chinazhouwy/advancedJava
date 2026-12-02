package com.advancedjava.agentscope.lab.model;

import java.util.Map;

/**
 * 工具的模型可见描述：名称、用途、JSON Schema 参数定义。
 */
public record ToolSpec(String name, String description, Map<String, Object> parameters) {

    public ToolSpec {
        parameters = parameters == null ? Map.of() : parameters;
    }
}
