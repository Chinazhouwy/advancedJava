package com.advancedjava.agentscope.lab.tool;

import com.advancedjava.agentscope.lab.model.FakeModel;
import com.advancedjava.agentscope.lab.rag.Chunk;
import com.advancedjava.agentscope.lab.rag.KnowledgeBase;
import com.advancedjava.agentscope.lab.rag.LlmReranker;
import org.junit.Test;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 知识检索/阅读工具：检索命中带 id、未知 id 报错、缺参数拒绝。
 */
public class KnowledgeToolsTest {

    private KnowledgeBase kb() {
        return new KnowledgeBase(List.of(
                new Chunk("ckpt#0", "ckpt", "Checkpoint机制",
                        "Checkpoint 机制用于保存执行状态，断点恢复后继续执行"),
                new Chunk("rag#0", "rag", "RAG两层结构",
                        "RAG 先召回再重排，轻量召回交给精排")));
    }

    private KnowledgeSearchTool searchTool(FakeModel fake) {
        return new KnowledgeSearchTool(kb(), new LlmReranker(fake));
    }

    @Test
    public void shouldSearchReturnCandidateIds() {
        // 单候选 ≤ topN 时精排透传，不消耗模型脚本
        KnowledgeSearchTool tool = searchTool(new FakeModel());

        String out = tool.execute(Map.of("query", "断点恢复"));

        assertThat(out, containsString("id=ckpt#0"));
        assertThat(out, containsString("Checkpoint机制"));
        assertThat(out, containsString("重排理由"));
    }

    @Test
    public void shouldSearchExplainWhenNothingFound() {
        String out = searchTool(new FakeModel()).execute(Map.of("query", "量子引力波"));

        assertThat(out, containsString("未检索到相关资料"));
    }

    @Test
    public void shouldSearchRejectBlankQuery() {
        try {
            searchTool(new FakeModel()).execute(Map.of("query", "  "));
            fail("空白 query 应抛异常");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("query 不能为空"));
        }
    }

    @Test
    public void shouldReadReturnFullChunkText() {
        KnowledgeReadTool tool = new KnowledgeReadTool(kb());

        String out = tool.execute(Map.of("chunk_id", "ckpt#0"));

        assertThat(out, containsString("id: ckpt#0"));
        assertThat(out, containsString("断点恢复后继续执行"));
    }

    @Test
    public void shouldRejectUnknownChunkId() {
        try {
            new KnowledgeReadTool(kb()).execute(Map.of("chunk_id", "no-such"));
            fail("未知 id 应抛异常");
        } catch (IllegalArgumentException e) {
            assertThat(e.getMessage(), containsString("资料不存在"));
        }
    }
}
