package com.advancedjava.agentscope.lab.tool;

/**
 * 工具执行结果：success 区分正常输出与错误信息；两者都会回填给模型供其自纠。
 */
public record ToolExecution(boolean success, String output) {

    public static ToolExecution ok(String output) {
        return new ToolExecution(true, output);
    }

    public static ToolExecution error(String message) {
        return new ToolExecution(false, "ERROR: " + message);
    }
}
