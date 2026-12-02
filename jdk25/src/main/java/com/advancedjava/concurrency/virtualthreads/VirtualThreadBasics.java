package com.advancedjava.concurrency.virtualthreads;

import java.util.concurrent.ThreadFactory;

/**
 * 演示虚拟线程的四种创建方式，以及虚拟线程的轻量特性。
 *
 * <p>运行：java -cp target/virtualthreads-demo
 *          com.advancedjava.concurrency.virtualthreads.VirtualThreadBasics
 */
public class VirtualThreadBasics {

    public static void main(String[] args) throws Exception {
        // 1. 最简：创建并立即启动
        Thread t1 = Thread.startVirtualThread(() -> {
            Thread cur = Thread.currentThread();
            System.out.printf("[%s] hello, isVirtual=%s%n", cur.getName(), cur.isVirtual());
        });
        t1.join();

        // 2. Builder：配置名称 + 未捕获异常处理器
        Thread t2 = Thread.ofVirtual()
                .name("named-vt-")
                .uncaughtExceptionHandler((thread, ex) -> System.out.println("uncaught: " + ex))
                .start(() -> System.out.println("name=" + Thread.currentThread().getName()));
        t2.join();

        // 3. unstarted：先构造，随后再手动启动
        Thread t3 = Thread.ofVirtual()
                .name("pending-vt")
                .unstarted(() -> System.out.println("pending task ran"));
        System.out.println("start 前状态: " + t3.getState());
        t3.start();
        t3.join();

        // 4. ThreadFactory：对接只接受 ThreadFactory 的框架
        ThreadFactory factory = Thread.ofVirtual().name("factory-vt-", 0).factory();
        Thread t4 = factory.newThread(() ->
                System.out.println("from factory: " + Thread.currentThread().getName()));
        t4.start();
        t4.join();

        // 5. 轻量：一次创建并等待 10 万个虚拟线程
        int count = 100_000;
        Thread[] threads = new Thread[count];
        long start = System.currentTimeMillis();
        for (int i = 0; i < count; i++) {
            threads[i] = Thread.startVirtualThread(() -> { });
        }
        for (Thread thread : threads) {
            thread.join();
        }
        System.out.printf("创建并等待 %,d 个虚拟线程耗时 %,d ms%n",
                count, System.currentTimeMillis() - start);
    }
}
