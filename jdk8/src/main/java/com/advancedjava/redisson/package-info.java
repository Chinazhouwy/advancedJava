/**
 * JDK 8 环境下的 Redisson 基础用法示例包。
 *
 * <p>包含 5 个独立可运行的 {@code main} 示例，展示 Redisson 最核心的大致用法：
 * 1. {@code BasicBucketMapDemo}：连接初始化、RBucket、RAtomicLong、RMap；
 * 2. {@code DistributedLockDemo}：RLock 可重入分布式锁与看门狗机制；
 * 3. {@code BloomFilterDemo}：RBloomFilter 布隆过滤器防缓存穿透；
 * 4. {@code RateLimiterQueueDemo}：RRateLimiter 分布式限流器与 RBlockingQueue 队列；
 * 5. {@code CacheDbConsistencyDemo}：缓存-数据库双写一致性（脏数据反例 vs Cache-Aside vs RReadWriteLock 读写锁）。
 */
package com.advancedjava.redisson;
