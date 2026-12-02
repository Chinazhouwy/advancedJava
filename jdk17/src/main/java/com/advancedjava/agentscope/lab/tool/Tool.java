package com.advancedjava.agentscope.lab.tool;

import com.advancedjava.agentscope.lab.model.ToolSpec;

import java.util.Map;

/**
 * 工具接口：模型只看到 spec 描述；执行、校验与截断由注册表统一兜底。
 */
public interface Tool {

    /** 模型可见的工具描述 */
    ToolSpec spec();

    /**
     * 执行工具。
     *
     * @param args 已通过必填参数校验的实参
     * @return 给模型看的结果文本
     * @throws Exception 任何失败都转为错误结果回填，不向外抛
     */
    String execute(Map<String, Object> args) throws Exception;
}
