# ReAct 模式（Reasoning + Acting）

- ReAct = Reasoning（推理）+ Acting（行动），交替进行
- 模型先写出思考（Thought），再决定调用工具（Action），观察结果（Observation）后继续
- 相比一次性生成，ReAct 让每一步都可观察、可中断、可干预
- Harness 负责调度 Thought-Action-Observation 循环，模型只负责提议下一步
- 适合工具调用、检索、代码调试等需要外部信息的任务
