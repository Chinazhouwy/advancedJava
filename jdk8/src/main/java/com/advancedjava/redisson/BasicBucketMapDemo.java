package com.advancedjava.redisson;

import java.time.Duration;

import org.redisson.Redisson;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.redisson.config.Config;

/**
 * 演示 1：Redisson 客户端初始化 + 基础数据结构（RBucket / RAtomicLong / RMap）。
 *
 * <p>核心体会：Redisson 把 Redis 数据结构映射成了熟悉的 Java 对象（对象桶、AtomicLong、ConcurrentMap）。
 *
 * <p>运行前提：docker run -d --name redis-demo -p 6379:6379 redis:8-alpine
 * <p>运行命令：mvn -pl jdk8 exec:java -Dexec.mainClass=com.advancedjava.redisson.BasicBucketMapDemo
 */
public class BasicBucketMapDemo {

    public static void main(String[] args) {
        // 1. 构建配置并创建客户端（指定 StringCodec 让 Redis 里的键值直接可读）
        Config config = new Config();
        config.setCodec(StringCodec.INSTANCE);
        config.useSingleServer().setAddress("redis://127.0.0.1:6379");
        RedissonClient redisson = Redisson.create(config);

        try {
            // 2. RBucket —— 对应 Redis 的 String，支持直接设置过期时间和 NX（setIfAbsent）
            RBucket<String> bucket = redisson.getBucket("demo:user:name");
            bucket.set("zhangsan", Duration.ofMinutes(5));
            boolean setAgain = bucket.setIfAbsent("lisi", Duration.ofMinutes(5));
            System.out.println("RBucket 读取: " + bucket.get() + "，二次 setIfAbsent 结果: " + setAgain);

            // 3. RAtomicLong —— 对应 Redis 的 INCR / INCRBY，用法和 JUC AtomicLong 一致
            RAtomicLong pvCounter = redisson.getAtomicLong("demo:page:pv");
            pvCounter.set(100L);
            System.out.println("RAtomicLong 自增后: " + pvCounter.incrementAndGet());

            // 4. RMap —— 对应 Redis 的 Hash，直接实现了 Java 的 ConcurrentMap 接口
            RMap<String, String> userMap = redisson.getMap("demo:user:profile:1001");
            userMap.put("city", "Shanghai");
            userMap.put("role", "admin");
            System.out.println("RMap 读取 city: " + userMap.get("city") + "，全部字段: " + userMap.readAllMap());

            // 清理演示 key
            bucket.delete();
            pvCounter.delete();
            userMap.delete();
        } finally {
            // 5. 关闭客户端连接池
            redisson.shutdown();
        }
    }
}
