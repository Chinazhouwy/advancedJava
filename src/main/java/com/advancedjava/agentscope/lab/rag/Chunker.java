package com.advancedjava.agentscope.lab.rag;

import java.util.ArrayList;
import java.util.List;

/**
 * Markdown 切块器：按 # 标题切分，相邻块保留 50 字重叠（跨块上下文不断裂）。
 */
public class Chunker {

    /** 相邻切块的重叠字符数 */
    private static final int OVERLAP = 50;

    /**
     * 把一个文档切成若干块。
     *
     * @param docName  文档名（不含扩展名），作为 id 前缀与默认标题
     * @param markdown 文档正文
     */
    public List<Chunk> chunk(String docName, String markdown) {
        List<Chunk> chunks = new ArrayList<>();
        String title = docName; // 首个标题前的内容用文档名兜底
        StringBuilder body = new StringBuilder();
        String tail = "";       // 上一块尾部，用于重叠

        for (String rawLine : markdown.split("\n", -1)) {
            String line = rawLine.strip();
            if (line.startsWith("#")) {
                tail = flush(chunks, docName, title, body.toString(), tail);
                title = line.replaceFirst("^#+\\s*", "");
                body.setLength(0);
            } else {
                body.append(line).append('\n');
            }
        }
        flush(chunks, docName, title, body.toString(), tail);
        return chunks;
    }

    /**
     * 落一块（空块跳过、编号连续）；返回该块文本尾部 50 字供下一块重叠。
     */
    private String flush(List<Chunk> chunks, String docName, String title,
                         String body, String prevTail) {
        String text = body.strip();
        if (text.isEmpty()) {
            return prevTail;
        }
        String full = prevTail + text;
        chunks.add(new Chunk(docName + "#" + chunks.size(), docName, title, full));
        return full.length() <= OVERLAP ? full : full.substring(full.length() - OVERLAP);
    }
}
