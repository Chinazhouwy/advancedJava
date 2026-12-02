package com.advancedjava.agentscope.lab.rag;

import org.junit.Test;

import java.nio.file.Paths;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 知识库装载真实语料目录（surefire 工作目录 = 项目根）。
 */
public class KnowledgeBaseTest {

    @Test
    public void shouldLoadRealKnowledgeDirectory() throws Exception {
        KnowledgeBase kb = KnowledgeBase.load(
                Paths.get("src/main/resources/knowledge"));

        assertThat(kb.chunks().size(), greaterThanOrEqualTo(30));

        List<ScoredChunk> hits = kb.index().search("checkpoint 断点恢复", 3);
        assertThat(hits.isEmpty(), is(false));
        String firstId = hits.get(0).chunk().id();
        assertThat(kb.byId(firstId).isPresent(), is(true));
    }

    @Test
    public void shouldResolvePrivateFactForEvalCase() throws Exception {
        KnowledgeBase kb = KnowledgeBase.load(
                Paths.get("src/main/resources/knowledge"));

        List<ScoredChunk> hits = kb.index().search("工具调用上限 多少次", 3);
        boolean foundTwelve = hits.stream().anyMatch(h ->
                kb.byId(h.chunk().id()).get().text().contains("12 次"));
        assertTrue("私有事实应可被检索命中", foundTwelve);
    }

    @Test(expected = IllegalArgumentException.class)
    public void shouldRejectMissingDirectory() throws Exception {
        KnowledgeBase.load(Paths.get("src/main/resources/knowledge-not-exist"));
    }
}
