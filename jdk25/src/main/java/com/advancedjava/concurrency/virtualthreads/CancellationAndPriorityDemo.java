package com.advancedjava.concurrency.virtualthreads;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 中断/取消与线程优先级演示（对应 README 注意事项 6、7）。
 */
public class CancellationAndPriorityDemo {

    public static void main(String[] args) throws Exception {
        System.out.println("=== 虚拟线程优先级固定 ===");
        Thread vt = Thread.ofVirtual().unstarted(() -> { });
        System.out.println("  ofVirtual builder 无 priority 设置入口；"
                + "默认优先级 = " + vt.getPriority()
                + "（Thread.NORM_PRIORITY = " + Thread.NORM_PRIORITY + "）");
        vt.setPriority(Thread.MAX_PRIORITY);
        System.out.println("  调用 setPriority 之后 = " + vt.getPriority()
                + "（虚拟线程忽略设置）");

        System.out.println("\n=== 超时取消阻塞中的虚拟线程 ===");
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<String> f = executor.submit(() -> {
                // 可中断的阻塞：Thread.sleep 会响应中断
                Thread.sleep(TimeUnit.SECONDS.toMillis(10));
                return "never";
            });
            try {
                f.get(200, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                f.cancel(true); // 中断执行任务的虚拟线程
                System.out.println("  超时，已 cancel(true)；任务线程被中断");
            }
        } // close 会等待任务真正结束（中断使其尽早结束）

        System.out.println("\n=== sleep 被中断后正确处理 InterruptedException ===");
        Thread interrupted = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // 恢复中断标志
                System.out.println("  捕获 InterruptedException，已恢复中断标志: isInterrupted="
                        + Thread.currentThread().isInterrupted());
            }
        });
        Thread.sleep(50);
        interrupted.interrupt();
        interrupted.join();

        System.out.println("\n=== 用 Semaphore 表达重要性（代替优先级）===");
        // 高/低价值任务分走不同的信号量配额，控制各自并发，而非依赖调度优先级。
        var important = new java.util.concurrent.Semaphore(2);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 5; i++) {
                final int id = i;
                executor.submit(() -> {
                    try {
                        important.acquire();
                        try {
                            System.out.println("  important task " + id + " running");
                        } finally {
                            important.release();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
        }
        System.out.println("done");
    }
}
