package com.advancedjava.agentscope.lab.rag;

/**
 * 知识库切块：id 形如 "文档名#序号"，是引用（citations）的唯一凭证。
 */
public record Chunk(String id, String doc, String title, String text) {
}
