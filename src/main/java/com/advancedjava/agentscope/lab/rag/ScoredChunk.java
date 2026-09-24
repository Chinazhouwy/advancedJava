package com.advancedjava.agentscope.lab.rag;

/**
 * 带 BM25 分数的切块（轻量召回阶段的产物）。
 */
public record ScoredChunk(Chunk chunk, double score) {
}
