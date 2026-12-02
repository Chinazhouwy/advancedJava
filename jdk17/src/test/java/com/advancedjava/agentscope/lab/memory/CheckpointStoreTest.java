package com.advancedjava.agentscope.lab.memory;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.Assert.*;

/**
 * JSONL 检查点：追加/重放、恢复分析（可复用结果、悬挂轮次）、空文件。
 */
public class CheckpointStoreTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private Path newPath() {
        return folder.getRoot().toPath().resolve("checkpoints/cp.jsonl");
    }

    @Test
    public void shouldAppendAndReplayEventsInOrder() {
        CheckpointStore store = new CheckpointStore(newPath());
        store.append("turn_start", Map.of("question", "q1"));
        store.append("tool_result", Map.of("key", "knowledge_search|{}", "output", "命中1条"));
        store.append("model_call", Map.of("round", 2));

        List<CheckpointEvent> events = store.replay();

        assertThat(events.size(), is(3));
        assertThat(events.get(0).type(), is("turn_start"));
        assertThat(events.get(1).type(), is("tool_result"));
        assertThat(events.get(1).data().get("output"), is("命中1条"));
        assertThat(events.get(2).data().get("round"), is(2));
        assertThat(events.get(0).runId().length(), is(8));
        assertThat(events.get(0).ts(), notNullValue());
    }

    @Test
    public void shouldAnalyzeCompletedRunAsFullyReusable() {
        CheckpointStore store = new CheckpointStore(newPath());
        store.append("model_call", Map.of("round", 1));
        store.append("model_response", Map.of("round", 1));
        store.append("tool_result", Map.of("key", "knowledge_search|q", "output", "hit"));
        store.append("turn_end", Map.of("stopReason", "COMPLETED"));

        Recovery recovery = store.analyze();

        assertThat(recovery.reusableToolResults().get("knowledge_search|q"), is("hit"));
        assertThat(recovery.maybeBilledModelCalls().isEmpty(), is(true));
    }

    @Test
    public void shouldFlagDanglingModelCallAsMaybeBilled() {
        CheckpointStore store = new CheckpointStore(newPath());
        store.append("tool_result", Map.of("key", "k1", "output", "v1"));
        store.append("model_call", Map.of("round", 3)); // 没有对应的 model_response

        Recovery recovery = store.analyze();

        assertThat(recovery.maybeBilledModelCalls().size(), is(1));
        assertThat(recovery.maybeBilledModelCalls().get(0), containsString("round-3"));
        assertThat(recovery.reusableToolResults().get("k1"), is("v1"));
    }

    @Test
    public void shouldReplayEmptyForMissingFile() {
        Path path = newPath();
        CheckpointStore store = new CheckpointStore(path);
        assertThat(store.replay().isEmpty(), is(true));
        assertThat(store.analyze().reusableToolResults().isEmpty(), is(true));
        assertThat(store.analyze().maybeBilledModelCalls().isEmpty(), is(true));
        assertThat(Files.exists(path), is(false)); // 空 store 不落文件
    }
}
