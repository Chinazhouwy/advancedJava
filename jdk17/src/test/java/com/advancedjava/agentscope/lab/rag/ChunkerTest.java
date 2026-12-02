package com.advancedjava.agentscope.lab.rag;

import org.junit.Test;

import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * 标题切块：按 # 分块、50 字重叠、无标题回退文档名、空块跳过。
 */
public class ChunkerTest {

    private final Chunker chunker = new Chunker();

    @Test
    public void shouldSplitByHeadings() {
        String md = "# 第一章\n内容甲\n# 第二章\n内容乙\n";

        List<Chunk> chunks = chunker.chunk("doc", md);

        assertThat(chunks.size(), is(2));
        assertThat(chunks.get(0).id(), is("doc#0"));
        assertThat(chunks.get(0).title(), is("第一章"));
        assertThat(chunks.get(0).text(), containsString("内容甲"));
        assertThat(chunks.get(1).id(), is("doc#1"));
        assertThat(chunks.get(1).title(), is("第二章"));
        assertThat(chunks.get(1).text(), containsString("内容乙"));
    }

    @Test
    public void shouldKeepFiftyCharOverlapBetweenChunks() {
        String body = "A".repeat(60);
        String md = "# t1\n" + body + "\n# t2\n短内容\n";

        List<Chunk> chunks = chunker.chunk("doc", md);

        // 下一块以前一块尾部 50 字开头（60 - 50 = 10）
        assertThat(chunks.get(1).text(), startsWith(body.substring(10)));
    }

    @Test
    public void shouldUseDocNameAsTitleWithoutHeading() {
        List<Chunk> chunks = chunker.chunk("readme", "没有标题的正文");

        assertThat(chunks.size(), is(1));
        assertThat(chunks.get(0).title(), is("readme"));
    }

    @Test
    public void shouldSkipEmptySections() {
        String md = "# 空章节\n\n# 有内容\n正文";

        List<Chunk> chunks = chunker.chunk("doc", md);

        assertThat(chunks.size(), is(1));
        assertThat(chunks.get(0).title(), is("有内容"));
        assertThat(chunks.get(0).id(), is("doc#0")); // 编号连续，不因跳空块断号
    }
}
