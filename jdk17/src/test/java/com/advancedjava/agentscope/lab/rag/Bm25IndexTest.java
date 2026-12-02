package com.advancedjava.agentscope.lab.rag;

import org.junit.Test;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * BM25 检索：命中排序、零命中返回空、按 id 查询、中文二元组分词。
 */
public class Bm25IndexTest {

    private static Chunk chunk(String id, String text) {
        return new Chunk(id, "doc", id, text);
    }

    private Bm25Index sampleIndex() {
        return Bm25Index.build(List.of(
                chunk("a", "Checkpoint 机制负责保存执行状态，断点恢复后从检查点继续"),
                chunk("b", "RAG 检索增强生成，先召回再重排"),
                chunk("c", "线程池核心参数与拒绝策略")));
    }

    @Test
    public void shouldRankMatchingChunkFirst() {
        List<ScoredChunk> hits = sampleIndex().search("断点恢复 Checkpoint", 3);

        assertThat(hits.get(0).chunk().id(), is("a"));
        assertThat(hits.get(0).score() > 0, is(true));
    }

    @Test
    public void shouldReturnEmptyWhenNothingMatches() {
        assertThat(sampleIndex().search("量子引力波方程", 5).isEmpty(), is(true));
    }

    @Test
    public void shouldLookupChunkById() {
        Bm25Index index = sampleIndex();

        assertThat(index.byId("b").isPresent(), is(true));
        assertThat(index.byId("b").get().text(), containsString("召回"));
        assertThat(index.byId("zz").isPresent(), is(false));
        assertThat(index.chunks().size(), is(3));
    }

    @Test
    public void shouldTokenizeChineseIntoBigramsAndLatinIntoWords() {
        assertThat(Bm25Index.tokenize("断点恢复"),
                is(List.of("断点", "点恢", "恢复")));
        assertThat(Bm25Index.tokenize("Hello世界"),
                is(List.of("hello", "世界")));
    }
}
