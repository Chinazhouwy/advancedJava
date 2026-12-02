package com.advancedjava.concurrency.virtualthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;

/**
 * 演示 per-task 执行器、AutoCloseable、invokeAll，以及
 * "虚拟线程随便开，但下游资源要限流"的正确做法。
 */
public class VirtualThreadExecutorDemo {

    // 模拟数据库连接池：只有 5 个连接
    private static final int DB_POOL_SIZE = 5;
    private static final Semaphore DB_PERMITS = new Semaphore(DB_POOL_SIZE);

    public static void main(String[] args) throws Exception {
        // 1. try-with-resources：close 会等待已提交任务全部结束
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<String> first = executor.submit(() -> "task-1");
            Future<String> second = executor.submit(() -> "task-2");
            System.out.println(first.get() + ", " + second.get());

            // 2. invokeAll：批量提交，等待全部完成
            List<Callable<String>> tasks = List.of(() -> "a", () -> "b", () -> "c");
            for (Future<String> f : executor.invokeAll(tasks)) {
                System.out.print(f.get() + " ");
            }
            System.out.println();
        }

        // 3. 限流：50 个虚拟线程，但最多 5 个同时访问"数据库"
        int taskCount = 50;
        long start = System.currentTimeMillis();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < taskCount; i++) {
                final int id = i;
                futures.add(executor.submit(() -> queryDatabase(id)));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        }
        System.out.printf("%d 个任务，下游连接池=%d，总耗时 %,d ms%n",
                taskCount, DB_POOL_SIZE, System.currentTimeMillis() - start);
        System.out.println("（等待连接时虚拟线程会卸载，不占用 carrier）");
    }

    private static String queryDatabase(int id) throws InterruptedException {
        DB_PERMITS.acquire();
        try {
            Thread.sleep(50); // 模拟慢查询
            return "result-" + id;
        } finally {
            DB_PERMITS.release();
        }
    }
}
