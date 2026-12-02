package com.advancedjava.agentscope.lab.model;

import java.util.List;

/**
 * 模型网关接口：手写内核只依赖本接口，框架与网络细节由实现类承担。
 */
public interface ModelGateway {

    /**
     * @param messages 完整对话消息（含 system）
     * @param tools    模型可见工具列表，空表示纯对话
     */
    ModelResponse chat(List<ChatMessage> messages, List<ToolSpec> tools);
}
