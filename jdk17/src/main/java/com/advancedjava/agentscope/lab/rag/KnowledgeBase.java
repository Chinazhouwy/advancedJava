package com.advancedjava.agentscope.lab.rag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 知识库：加载 Markdown 语料 → 切块 → 构建 BM25 索引。
 */
public class KnowledgeBase {

    private final List<Chunk> chunks;
    private final Bm25Index index;

    public KnowledgeBase(List<Chunk> chunks) {
        this.chunks = List.copyOf(chunks);
        this.index = Bm25Index.build(this.chunks);
    }

    /**
     * 从目录加载全部 *.md（按文件名排序，保证切块编号稳定）。
     */
    public static KnowledgeBase load(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("知识库目录不存在: " + dir.toAbsolutePath());
        }
        Chunker chunker = new Chunker();
        List<Chunk> all = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> mds = files
                    .filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted()
                    .toList();
            for (Path p : mds) {
                String docName = p.getFileName().toString().replaceFirst("\\.md$", "");
                all.addAll(chunker.chunk(docName, Files.readString(p)));
            }
        }
        return new KnowledgeBase(all);
    }

    public Bm25Index index() {
        return index;
    }

    public List<Chunk> chunks() {
        return chunks;
    }

    public Optional<Chunk> byId(String id) {
        return index.byId(id);
    }
}
