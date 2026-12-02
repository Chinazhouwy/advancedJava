package com.advancedjava.agentscope.lab.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 脚本化假模型：按队列返回预设响应，并记录每次收到的消息，供断言使用。
 * 测试全部离线运行，不产生任何真实 API 调用。
 */
public class FakeModel implements ModelGateway {

    private static int callSeq = 0;

    private final Deque<ModelResponse> script = new ArrayDeque<>();
    private final List<List<ChatMessage>> calls = new ArrayList<>();

    public FakeModel(ModelResponse... responses) {
        for (ModelResponse r : responses) {
            script.add(r);
        }
    }

    @Override
    public ModelResponse chat(List<ChatMessage> messages, List<ToolSpec> tools) {
        calls.add(List.copyOf(messages));
        if (script.isEmpty()) {
            throw new IllegalStateException("FakeModel 脚本已耗尽，共收到 " + calls.size() + " 次调用");
        }
        return script.poll();
    }

    /** 历次调用收到的消息列表 */
    public List<List<ChatMessage>> calls() {
        return calls;
    }

    /** 构造纯文本响应 */
    public static ModelResponse text(String content) {
        return new ModelResponse(content, List.of(), 10, 5);
    }

    /** 构造工具调用响应 */
    public static ModelResponse toolCall(String name, String argumentsJson) {
        callSeq++;
        return new ModelResponse("", List.of(new ToolCall("call_" + callSeq, name, argumentsJson)), 10, 5);
    }
}
