package com.advancedjava.redisson;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.redisson.Redisson;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.redisson.config.Config;

/**
 * 演示 4：RRateLimiter 分布式限流器 + RBlockingQueue 分布式阻塞队列。
 *
 * <p>运行命令：mvn -pl jdk8 exec:java -Dexec.mainClass=com.advancedjava.redisson.RateLimiterQueueDemo
 */
public class RateLimiterQueueDemo {

    public static void main(String[] args) throws InterruptedException {
        Config config = new Config();
        config.setCodec(StringCodec.INSTANCE);
        config.useSingleServer().setAddress("redis://127.0.0.1:6379");
        RedissonClient redisson = Redisson.create(config);

        try {
            // 1. RRateLimiter —— 全局（OVERALL）每 1 秒最多产生 3 个令牌
            RRateLimiter limiter = redisson.getRateLimiter("demo:limiter:order");
            limiter.trySetRate(RateType.OVERALL, 3L, Duration.ofSeconds(1));

            for (int i = 1; i <= 5; i++) {
                boolean allowed = limiter.tryAcquire();
                System.out.println("第 " + i + " 次请求限流结果: " + (allowed ? "放行" : "被限流拒绝"));
            }

            // 2. RBlockingQueue —— 直接实现 JDK BlockingQueue 接口，用法与 LinkedBlockingQueue 相同
            RBlockingQueue<String> queue = redisson.getBlockingQueue("demo:queue:task");
            queue.offer("send-email-1001");
            queue.offer("send-sms-1002");

            System.out.println("队列消费第 1 条: " + queue.poll(1, TimeUnit.SECONDS));
            System.out.println("队列消费第 2 条: " + queue.poll(1, TimeUnit.SECONDS));

            // 清理演示 key
            limiter.delete();
            queue.delete();
        } finally {
            redisson.shutdown();
        }
    }
}
