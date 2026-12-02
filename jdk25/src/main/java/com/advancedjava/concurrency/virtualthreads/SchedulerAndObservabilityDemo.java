package com.advancedjava.concurrency.virtualthreads;

import java.lang.management.ManagementFactory;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.management.MBeanServer;
import javax.management.ObjectName;

/**
 * 调度器配置与可观测性演示。
 *
 * <p>运行（可调系统属性观察变化）：
 * <pre>
 * java -Djdk.virtualThreadScheduler.parallelism=4 \
 *      -Djdk.virtualThreadScheduler.maxPoolSize=64 \
 *      -cp target/virtualthreads-demo \
 *      com.advancedjava.concurrency.virtualthreads.SchedulerAndObservabilityDemo
 * </pre>
 * 注意：必须在 JVM 启动时用 -D 设置，运行期改 System.setProperty 不影响调度器。
 */
public class SchedulerAndObservabilityDemo {

    public static void main(String[] args) throws Exception {
        System.out.println("=== 调度器系统属性（JVM 启动时 -D 设置）===");
        String[] keys = {
                "jdk.virtualThreadScheduler.parallelism",
                "jdk.virtualThreadScheduler.maxPoolSize",
                "jdk.virtualThreadScheduler.minRunnable",
                "jdk.virtualThreadScheduler.timerQueues",
                "jdk.preserveScopedValueCache"
        };
        for (String key : keys) {
            System.out.printf("  %-48s = %s%n", key, System.getProperty(key, "<未设置，用默认值>"));
        }
        System.out.println("  availableProcessors = " + Runtime.getRuntime().availableProcessors());

        System.out.println("\n=== VirtualThreadSchedulerMXBean（jdk.management）===");
        MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
        ObjectName name = new ObjectName("jdk.management:type=VirtualThreadScheduler");
        if (mbs.isRegistered(name)) {
            System.out.println("  parallelism           = " + mbs.getAttribute(name, "Parallelism"));
            System.out.println("  poolSize              = " + mbs.getAttribute(name, "PoolSize"));
            System.out.println("  queuedVirtualThreads  = " + mbs.getAttribute(name, "QueuedVirtualThreadCount"));
            System.out.println("  mountedVirtualThreads = " + mbs.getAttribute(name, "MountedVirtualThreadCount"));
        } else {
            System.out.println("  MXBean 未注册");
        }

        System.out.println("\n=== 观察挂载数随阻塞变化 ===");
        // 用信号量造出"虚拟线程阻塞等待"的状态：阻塞时会从 carrier 卸载，
        // 因此 mounted 数不会随等待线程数线性增长。
        var gate = new java.util.concurrent.CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 1000; i++) {
                executor.submit(() -> {
                    try {
                        gate.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            Thread.sleep(200); // 等任务都跑起来
            if (mbs.isRegistered(name)) {
                System.out.println("  1000 个虚拟线程在等待时，mounted = "
                        + mbs.getAttribute(name, "MountedVirtualThreadCount")
                        + "（远小于 1000，因为阻塞时已卸载）");
                System.out.println("  queued = " + mbs.getAttribute(name, "QueuedVirtualThreadCount"));
            }
            gate.countDown();
        }

        System.out.println("\n=== 命令行诊断手段（在真实进程上执行）===");
        System.out.println("  jcmd <pid> Thread.dump_to_file -format=json vt.json   # 含虚拟线程的线程转储");
        System.out.println("  jfr start -f vt.jfr --settings profile                 # 采集 JFR");
        System.out.println("  # 关注事件: jdk.VirtualThreadPinned / VirtualThreadStart / VirtualThreadEnd / VirtualThreadSubmitFailed");
        System.out.println("  # jdk.tracePinnedThreads 在 JDK 24+ 已移除，请勿使用");
    }
}
