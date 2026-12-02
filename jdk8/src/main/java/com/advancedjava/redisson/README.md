# JDK 8 下的 Redisson 基础用法与缓存一致性演示

5 个独立可运行的 `main` 类：

| 示例类 | 演示内容 |
| :--- | :--- |
| `BasicBucketMapDemo` | `Config` 初始化、`RBucket`（String）、`RAtomicLong`（计数器）、`RMap`（Hash） |
| `DistributedLockDemo` | `RLock` 可重入分布式锁、看门狗续期说明、安全解锁姿势 |
| `BloomFilterDemo` | `RBloomFilter` 布隆过滤器 + 短过期空值防缓存穿透 |
| `RateLimiterQueueDemo` | `RRateLimiter` 分布式限流器、`RBlockingQueue` 阻塞队列 |
| `CacheDbConsistencyDemo` | **缓存-数据库一致性 8 大场景骨架**（反例 / 延迟双删 / Cache-Aside / 读写锁 / RocketMQ 事务消息与重试 / Binlog + RocketMQ 顺序消息） |
