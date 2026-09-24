# Unigram 分词算法

- Unigram 与 BPE 相反：从一个大词表出发，按删掉哪些子词使语料似然最大来剪枝
- 分词时用 Viterbi 算法在候选子词上找概率最优路径
- 优势：天然输出多种切分及概率，可按概率采样做数据增强
- 代表实现：SentencePiece 的 unigram 模式
- 面试要点：BPE 自底向上合并，Unigram 自顶向下剪枝加 Viterbi 解码
