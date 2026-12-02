# 虚拟线程代码演示

本模块使用 JDK 25 的 ScopedValue 和 StructuredTaskScope（预览）。在仓库根目录用 **JDK 25** 编译：

```bash
mvn -version
mvn -pl jdk25 compile
```

## 运行

普通示例不需要预览开关；结构化并发示例需要在启动 JVM 时加上 `--enable-preview`。

```bash
PKG=com.advancedjava.concurrency.virtualthreads
OUT=jdk25/target/classes
java -cp "$OUT" "$PKG.VirtualThreadBasics"
java -cp "$OUT" "$PKG.VirtualThreadExecutorDemo"
java -cp "$OUT" "$PKG.ScopedValueDemo"
java -cp "$OUT" "$PKG.SchedulerAndObservabilityDemo"
java -cp "$OUT" "$PKG.CancellationAndPriorityDemo"
java -cp "$OUT" "$PKG.PinningDemo"
java --enable-preview -cp "$OUT" "$PKG.StructuredConcurrencyDemo"
java --enable-preview -cp "$OUT" "$PKG.ScopedValueInStructuredConcurrencyDemo"
```

## 各 demo 对应知识点

| 类 | 覆盖内容 |
|---|---|
| `VirtualThreadBasics` | 4 种创建方式（startVirtualThread / ofVirtual builder / unstarted / ThreadFactory）、10 万虚拟线程创建计时 |
| `VirtualThreadExecutorDemo` | per-task 执行器、try-with-resources、invokeAll、Semaphore 模拟下游连接池限流 |
| `StructuredConcurrencyDemo` | JDK 25 预览版 StructuredTaskScope：allSuccessfulOrThrow、anySuccessfulResultOrThrow（多副本取最快） |
| `ScopedValueDemo` | ScopedValue 基本用法、嵌套覆盖、call()；并用实测说明 executor.submit 的虚拟线程不会继承绑定 |
| `ScopedValueInStructuredConcurrencyDemo` | ScopedValue 真正的跨线程继承：StructuredTaskScope.fork 子任务自动继承、子任务内重绑定 |
| `SchedulerAndObservabilityDemo` | 调度器系统属性、VirtualThreadSchedulerMXBean、阻塞时 mounted 数观察、JFR/jcmd 诊断手段 |
| `CancellationAndPriorityDemo` | 虚拟线程优先级固定、超时 cancel(true)、InterruptedException 正确恢复、Semaphore 代替优先级 |
| `PinningDemo` | synchronized vs ReentrantLock 持锁阻塞对比，JFR jdk.VirtualThreadPinned 观测说明 |

## 实测结论（JDK 25.0.2）

- 创建并 join 10 万个虚拟线程约 150~180 ms。
- `ScopedValue` 只被 `StructuredTaskScope.fork` 的子任务继承；普通 `executor.submit` 的虚拟线程读不到绑定（`NoSuchElementException: ScopedValue not bound`）。
- 虚拟线程 `setPriority(...)` 无效，优先级恒为 5（NORM_PRIORITY）。
- 调度器默认并行度 = `availableProcessors`（本机 8）；`-Djdk.virtualThreadScheduler.parallelism=4` 生效后 MXBean 读数为 4。
- 1000 个虚拟线程在 CountDownLatch 上等待时，mounted 数为 0（阻塞时已从 carrier 卸载）。
- `jdk.tracePinnedThreads` 在 JDK 24+ 已移除，pinning 改用 JFR 事件 `jdk.VirtualThreadPinned` 观测。
