package com.advancedjava.redisson;

import java.util.concurrent.TimeUnit;

import org.redisson.Redisson;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

/**
 * 演示 2：RLock 可重入分布式锁。
 *
 * <p>两个最关键的使用细节：
 * 1. 看门狗续期：调用 {@code lock()} 或 {@code tryLock(waitTime, -1, unit)} 不指定固定租期时，
 *    默认锁定 30 秒，后台每 10 秒自动续期；若手动传了正数 {@code leaseTime}，到期直接释放不续期。
 * 2. 安全解锁：在 {@code finally} 中先判断 {@code lock.isHeldByCurrentThread()} 再 {@code unlock()}。
 *
 * <p>运行命令：mvn -pl jdk8 exec:java -Dexec.mainClass=com.advancedjava.redisson.DistributedLockDemo
 */
public class DistributedLockDemo {

    public static void main(String[] args) throws InterruptedException {
        Config config = new Config();
        config.useSingleServer().setAddress("redis://127.0.0.1:6379");
        RedissonClient redisson = Redisson.create(config);

        try {
            RLock lock = redisson.getLock("demo:lock:order:42");

            // 最多等待 1 秒；leaseTime 传 -1 启用看门狗自动续期
            boolean locked = lock.tryLock(1, -1, TimeUnit.SECONDS);
            if (!locked) {
                System.out.println("获取分布式锁失败");
                return;
            }

            try {
                System.out.println("第一次加锁成功，重入次数=" + lock.getHoldCount());

                // 同一线程可直接重入（底层 Hash 结构把重入计数 +1）
                lock.lock();
                try {
                    System.out.println("同线程重入加锁，重入次数=" + lock.getHoldCount());
                } finally {
                    lock.unlock();
                }

                System.out.println("内层释放一次后，重入次数=" + lock.getHoldCount());
            } finally {
                if (lock.isHeldByCurrentThread()) {
                    lock.unlock();
                }
            }

            System.out.println("外层释放后锁是否仍存在: " + lock.isLocked());
        } finally {
            redisson.shutdown();
        }
    }
}
