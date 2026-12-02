package com.advancedjava.concurrency.virtualthreads;

import java.util.concurrent.locks.ReentrantLock;

/**
 * Pinning（线程固定）对比演示：synchronized vs ReentrantLock。
 *
 * <p>背景：JDK 21~23 在 synchronized 块内阻塞会导致虚拟线程 pin 在 carrier 上，
 * 无法卸载；JDK 24（JEP 491）重构监视器后可卸载。此 demo 用 JFR 的
 * jdk.VirtualThreadPinned 事件观测（jdk.tracePinnedThreads 在 JDK 24+ 已移除）。
 *
 * <p>在 JDK 21~23 上运行时，推荐采集 JFR 对比两个锁的 Pinned 事件数量：
 * <pre>
 * jfr start -f pin.jfr --settings profile
 * java -cp target/virtualthreads-demo ...PinningDemo
 * jfr stop
 * jfr summary pin.jfr | grep VirtualThreadPinned
 * </pre>
 * 在 JDK 24+ 上两者都不应产生 Pinned 事件（synchronized 已被修复；
 * native 调用导致的 pinning 本 demo 未涉及）。
 *
 * <p>本类不依赖预览 API，普通编译即可；含 --enable-preview 仅为与其他 demo 一致。
 */
public class PinningDemo {

    private static final Object LOCK = new Object();
    private static final ReentrantLock REENTRANT_LOCK = new ReentrantLock();

    public static void main(String[] args) throws Exception {
        System.out.println("当前 JDK: " + System.getProperty("java.version"));

        System.out.println("\n=== synchronized + 阻塞（JDK 21~23 会 pinning）===");
        runWith(() -> {
            synchronized (LOCK) {
                sleep(100); // 模拟持锁 I/O：JDK 21~23 此处虚拟线程无法卸载
            }
        });
        System.out.println("完成。JDK 21~23 可查 JFR jdk.VirtualThreadPinned 事件数。");

        System.out.println("\n=== ReentrantLock + 阻塞（任何版本都不 pinning）===");
        runWith(() -> {
            REENTRANT_LOCK.lock();
            try {
                sleep(100); // ReentrantLock 是可卸载的普通阻塞
            } finally {
                REENTRANT_LOCK.unlock();
            }
        });
        System.out.println("完成。正常情况应无 Pinned 事件。");
    }

    private static void runWith(Runnable task) throws InterruptedException {
        // 此处用普通虚拟线程 + join；JFR 事件会记录 pinning 情况
        Thread[] threads = new Thread[20];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = Thread.ofVirtual().start(task);
        }
        for (Thread t : threads) {
            t.join();
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
