package com.advancedjava.agentscope.lab.rag;

import com.advancedjava.agentscope.lab.model.FakeModel;
import org.junit.Test;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * LLM 精排：按模型给出的顺序重排、垃圾输出降级回退、候选不足不调模型。
 */
public class LlmRerankerTest {

    private static final Chunk CHUNK_A = new Chunk("a", "doc", "主题A", "内容A");
    private static final Chunk CHUNK_B = new Chunk("b", "doc", "主题B", "内容B");

    private static List<ScoredChunk> candidates() {
        return List.of(new ScoredChunk(CHUNK_A, 3.0), new ScoredChunk(CHUNK_B, 2.0));
    }

    @Test
    public void shouldReorderAccordingToModelOutput() {
        FakeModel fake = new FakeModel(FakeModel.text(
                "{\"ids\":[\"b\",\"a\"],\"reason\":\"b更贴切\"}"));
        LlmReranker reranker = new LlmReranker(fake);

        LlmReranker.RerankResult result = reranker.rerank("问题", candidates(), 1);

        assertThat(result.chunks().get(0).id(), is("b"));
        assertThat(result.usedLlm(), is(true));
        assertThat(result.reason(), is("b更贴切"));
    }

    @Test
    public void shouldFallbackWhenModelReturnsGarbage() {
        FakeModel fake = new FakeModel(FakeModel.text("完全不是JSON"));
        LlmReranker reranker = new LlmReranker(fake);

        LlmReranker.RerankResult result = reranker.rerank("问题", candidates(), 1);

        assertThat(result.usedLlm(), is(false));
        assertThat(result.chunks().get(0).id(), is("a")); // 原召回顺序
        assertThat(result.reason(), containsString("回退"));
    }

    @Test
    public void shouldPassThroughWhenCandidatesDoNotExceedTopN() {
        FakeModel fake = new FakeModel(); // 空脚本：不应调用模型
        LlmReranker reranker = new LlmReranker(fake);

        LlmReranker.RerankResult result = reranker.rerank("问题", candidates(), 5);

        assertThat(result.chunks().size(), is(2));
        assertThat(result.usedLlm(), is(false));
        assertThat(fake.calls().isEmpty(), is(true));
    }
}
