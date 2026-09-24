package com.advancedjava.agentscope.lab.eval;

import java.util.List;

/**
 * 一条评测用例：问题、必须出现的关键词（不区分大小写）、是否要求实际调用工具。
 */
public record EvalCase(String id, String question, List<String> mustContain,
                       boolean requireTool) {

    public EvalCase {
        mustContain = mustContain == null ? List.of() : List.copyOf(mustContain);
    }
}
