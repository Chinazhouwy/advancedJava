# Agent Harness Lab 设计 spec

日期：2026-09-24。目标：当天 17:00 Agent 方向前端面试前，完成一个可演示、可测试、可讲解的完整 Harness + Agent + RAG 流程，并以建语料的方式过一遍 30 讲面试考点。

## 已确认的决策

| 决策点 | 结论 |
|---|---|
| 实现路线 | 手写 Harness 内核；模型连接等无关内容交给框架（agentscope `OpenAIChatModel`） |
| 模型 | 真实 DeepSeek API：`.env` 中 `DEMO_AI_API_KEY`，baseUrl `https://api.deepseek.com`，模型 `deepseek-chat`，stream 关闭 |
| RAG | 关键词/BM25 召回 + LLM 重排（两层结构复刻视频 STRATEGY 04） |
| 语料 | Agent 面试知识库：30 讲考点整理成约 30 篇 Markdown |
| 演示形态 | 独立 `main` 全流程演示，终端观察 |
| 时间预算 | 到 16:00，四段全做，组件带测试；15:00 后停止写码转复习 |

## 目标与非目标

**目标**：手写循环控制、预算、参数校验、BM25 检索、重排、记忆压缩、JSONL 断点恢复、固定用例评测；每层离线可测，真实模型只出现在演示与评测实跑。

**非目标（YAGNI，面试中作为"我会这样补"）**：多 Agent、MCP 接入、向量库、权限/HITL、分布式恢复、Spring 容器托管。

## 架构

包根：`com.advancedjava.agentscope.lab`

```
HarnessDemoApp (main, 全流程编排)
    │
    ├── loop/AgentLoop ─────────── 手写内核：循环、预算、终止
    │       │              │
    │   tool/ToolRegistry  memory/CheckpointStore
    │       │
    │   rag/ (knowledge_search 工具背后调用)
    │
    └── model/ModelGateway ── 唯一 framework 边界：agentscope OpenAIChatModel → DeepSeek
```

依赖只向下：`rag`、`memory`、`tool` 互不依赖；`ModelGateway` 是接口，测试注入 `FakeModel`，除 HTTP 外全部离线可测。

## 组件

| 组件 | 职责与关键决策 | 对口考点 |
|---|---|---|
| `model/ModelGateway` | 接口 `chat(messages, tools) → response`；实现包 agentscope `OpenAIChatModel` | —（框架承担） |
| `loop/AgentLoop` | 主循环：调模型 → 有 tool_call 则校验执行回填，无则产出答案。预算：轮次≤8、工具≤12、单任务≤60s、重复检测（同参数工具连调 2 次即停并说明原因）。JSON 解析失败带错误信息重试 1 次，再失败终止 | 03、10、19、20/25、26 |
| `tool/ToolRegistry` | `Tool` 接口 = name + 描述 + 参数 schema + execute。未知工具拒绝、参数 schema 校验、输出截断 ≤2000 字符。工具：`knowledge_search`、`knowledge_read`、`calculator` | 10、22 |
| `rag/Chunker` | 按标题切块 + 50 字重叠 | 02 |
| `rag/Bm25Index` | 中文二元组分词，零依赖；召回 Top10 | 01 |
| `rag/LlmReranker` | Top10 → Top3，输出重排理由 | 01（STRATEGY 04） |
| `memory/MessageHistory` | 超 16 条触发压缩：旧消息 LLM 摘要为 1 条 summary，保留最近 6 条（对齐 agentscope CompactionConfig） | 08、17、18 |
| `memory/CheckpointStore` | JSONL 追加事件（turn/model/tool/result），启动重放恢复；已记录的只读工具结果不重跑，输出"可能重复计费"的轮次清单 | 14、15 |
| `eval/EvalRunner` | 固定用例目标 20 条、起步 10 条，覆盖正常问答/资料缺口/工具失败/注入诱导。指标：通过率、引用有效率、平均轮次、工具调用数、Token；开工具 vs 关工具基线对比 | 09、23、28 |

RAG 做成工具而非 prompt 阶段预检索：模型自主决定何时检索，一个演示同时覆盖 RAG 与 Tool Loop 考点；代价是多一轮模型调用。

## 语料

`src/main/resources/knowledge/` 下约 30 篇 `.md`，每篇含标题、正文、来源标注。以文件系统目录加载（`Files.walk`），便于建语料阶段直接编辑；运行工作目录为项目根。建语料内容：30 讲考点、ReAct 笔记、12 个短答骨架。

## 数据流（一次问答）

```
问题 → AgentLoop[round 1]
  → ModelGateway(带 tool schema)
  → 模型返回 knowledge_search("checkpoint 机制")
  → 校验参数 → Bm25 召回 Top10 → LlmReranker Top3 → 截断回填
  → ModelGateway[round 2] → 模型返回 knowledge_read(chunk_id)
  → 回填正文 → ModelGateway[round 3] → 最终答案(带 chunk 引用)
  → 每步追加 Checkpoint JSONL → 轮次结束落盘
```

## 错误处理

- 预算耗尽：返回已有部分结果 + 明确终止原因，不静默
- 工具抛异常：错误信息作为 tool result 回给模型，给 1 次自纠机会
- JSON 坏格式：1 次带错误反馈的修复轮，失败即停
- API 限流：退避重试 ≤2 次且计入预算
- 进程恢复：重启后 JSONL 重放；只读工具结果复用不重跑

## 测试

JUnit 4，纯本地不调 API：

- `Bm25IndexTest`：中文查询命中排序确定性
- `AgentLoopTest`（FakeModel 脚本化响应）：正常工具链、JSON 修复、预算耗尽、未知工具、重复检测（核心）
- `CheckpointStoreTest`：写入 → 重放 → 状态一致
- `MessageHistoryTest`：压缩阈值与保留窗口
- `ChunkerTest`：切块重叠与边界

真实 DeepSeek 调用只出现在 `HarnessDemoApp.main` 与 Eval 实跑。

## 演示流程（HarnessDemoApp.main）

1. RAG 问答：现场问一道面试题，观察 召回 → 重排 → 引用作答
2. 记忆与恢复：多轮对话触发压缩；杀进程重启，从 JSONL 恢复续跑
3. 评测报告：跑固定用例，输出指标表 + 关工具基线对比

## 时间表（到 16:00）

| 时段 | 内容 |
|---|---|
| 段 1（约 1h） | ModelGateway + AgentLoop + ToolRegistry + 核心测试 |
| 段 2（约 1h） | Chunker + BM25 + 重排 + 语料第一批 |
| 段 3（约 1h） | MessageHistory + CheckpointStore + 测试 |
| 段 4（约 1h） | EvalRunner + 语料补齐 30 篇 + HarnessDemoApp 串通 |
| 收尾（0.5–1h） | 真实模型实跑、评测实跑、演示排练 |
| 16:00 后 | 停止写码，转口述复习；若段 4 未完成，降级为跳过基线对比，保住演示主链路 |

## 面试映射（验收口径）

30 讲 26 个考点分三路覆盖：

- **本系统动手覆盖（约 16 个）**：01、02、03、08、09、10、14、15、17、18、19、20/25、22、23、26、28
- **已有短答材料覆盖（5 个）**：12、16、21、29/30（来自 `agent-7day-sprint.md` 短答与 `interview-prep.md`）
- **口述复习补齐（6 个）**：04、05、06、07/27、11/13、24
