# 让大模型稳定输出 JSON

- 系统提示里给出精确 schema 与示例，声明只输出一行 JSON
- 用供应商的 structured output 或 JSON mode（底层是语法约束解码）
- 解析兜底：容忍 json 代码围栏、解析失败带错误信息让模型重发一次
- 修复必须有上限：本项目修复 1 次仍失败即终止（BAD_JSON），不许无限重试
- 字段级校验：answer 非空字符串、citations 必须是字符串数组，类型不符同样算失败
