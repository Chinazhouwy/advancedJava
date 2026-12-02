package com.advancedjava.agentscope.lab.tool;

import com.advancedjava.agentscope.lab.model.ToolSpec;
import com.advancedjava.agentscope.lab.rag.Chunk;
import com.advancedjava.agentscope.lab.rag.KnowledgeBase;

import java.util.List;
import java.util.Map;

/**
 * 知识阅读工具：按 id 取回切块全文，是 citations 引用凭证的来源。
 */
public class KnowledgeReadTool implements Tool {

    private final KnowledgeBase kb;

    public KnowledgeReadTool(KnowledgeBase kb) {
        this.kb = kb;
    }

    @Override
    public ToolSpec spec() {
        return new ToolSpec(
                "knowledge_read",
                "按 id 读取资料完整正文（调用 knowledge_search 获得 id 后使用）",
                Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "chunk_id", Map.of(
                                        "type", "string",
                                        "description", "资料编号，如 ckpt#0")),
                        "required", List.of("chunk_id")));
    }

    @Override
    public String execute(Map<String, Object> args) {
        String id = String.valueOf(args.get("chunk_id"));
        Chunk c = kb.byId(id)
                .orElseThrow(() -> new IllegalArgumentException("资料不存在: " + id));
        return "id: " + c.id()
                + "\ndoc: " + c.doc()
                + "\ntitle: " + c.title()
                + "\n\n" + c.text();
    }
}
