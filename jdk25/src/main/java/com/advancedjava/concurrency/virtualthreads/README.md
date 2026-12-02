# 虚拟线程（Virtual Threads）

> 虚拟线程在 JDK 21 正式发布（JEP 444）。本模块以 JDK 25 为基线，包含 JDK 25 的 API 和预览特性；编译与运行方式见 [DEMOS.md](DEMOS.md)。
> 标注「预览」的 API 需 `--enable-preview`；不同 JDK 版本 API 有差异，已按版本注明。
> 同目录 `DEMOS.md` 列出了 8 个可运行 demo 的编译/运行命令。

## 它解决什么问题

传统平台线程通常一对一映射到操作系统线程，创建和保有大量线程会消耗本机线程资源。虚拟线程是由 JVM 调度的轻量级 `Thread`：大量虚拟线程可复用较少的平台线程（carrier thread）运行。适合**大量并发、以等待为主**的任务（例如阻塞式网络/数据库 I/O），让代码仍可按顺序编写。

虚拟线程不是更快的 CPU 线程，也不是线程池。它主要提升吞吐量与可扩展并发数，不会缩短单个任务的执行时间。CPU 密集型任务仍受 CPU 核数限制。

## 调度与阻塞原理

虚拟线程由 JVM 的调度器（一个内置 `ForkJoinPool`）映射到平台线程执行。遇到 JDK 可识别的阻塞操作时，虚拟线程从 carrier 上卸载（unmount）；carrier 随后执行其他虚拟线程。等待完成后，虚拟线程重新被调度执行。虚拟线程的栈帧按需在 carrier 栈与堆之间搬运，避免每个并发任务长期占用一个 OS 线程栈。

- 平台线程由**内核**调度、切换在核心态；虚拟线程的挂载/卸载由 **JVM 在用户态**完成，内核只看到 carrier。
- 阻塞 I/O 的等待由 JDK 用非阻塞 socket + Poller 协调，等待期间不占 carrier；底层读写仍是 syscall。
- 调度器默认并行度 = 可用处理器数，最大 carrier 数默认 256（见下方配置）。

注意阻塞并非总能卸载：在 `synchronized` 监视器内阻塞（JDK 21~23）、以及部分 native/foreign 调用会使虚拟线程固定（pin）在 carrier 上。JDK 24 的 JEP 491 解决了 `synchronized` 导致的 pinning，但 native 调用导致的 pinning 至今仍存在，应以目标 JDK 行为为准。

---

## 常用 API

### 1. 创建单个虚拟线程

`Thread.ofVirtual()` 返回 `Thread.Builder`，可配置名称、异常处理器后再启动：

```java
// 最简形式：创建并立即启动
Thread t = Thread.startVirtualThread(() -> doBlockingWork());
t.join();

// 带配置：name(String) 或 name(prefix, start) 自动生成编号
Thread worker = Thread.ofVirtual()
    .name("io-worker-")                  // io-worker-0, io-worker-1 ...
    .uncaughtExceptionHandler((th, ex) -> log.error("boom", ex))
    .start(() -> doBlockingWork());

// unstarted：先构造、后启动
Thread pending = Thread.ofVirtual()
    .name("task")
    .unstarted(task);
pending.start();
```

`Thread.Builder.OfVirtual` 的方法（JDK 25 实测）：`name(String)`、`name(String, long)`、`uncaughtExceptionHandler(...)`、`inheritInheritableThreadLocals(boolean)`、`unstarted(Runnable)`、`start(Runnable)`、`factory()`。注意没有设置优先级的入口——虚拟线程优先级固定。

> 对照：平台线程用 `Thread.ofPlatform()`，builder 接口一致，便于迁移对比。

### 2. 线程工厂：`ThreadFactory`

对接只接受 `ThreadFactory` 的框架时使用：

```java
ThreadFactory factory = Thread.ofVirtual()
    .name("vt-", 0)
    .factory();

factory.newThread(() -> doBlockingWork()).start();
```

### 3. 每任务一线程的执行器：`Executors.newVirtualThreadPerTaskExecutor()`

最常用入口。它**不是线程池**，每提交一个任务就新建一个虚拟线程；`close()` 会等待已提交任务完成：

```java
try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
    Future<String> a = executor.submit(() -> fetch("url-a"));
    Future<String> b = executor.submit(() -> fetch("url-b"));
    System.out.println(a.get() + b.get());
} // 自动 close：等待全部任务结束

executor.invokeAll(tasks);   // 等待全部，返回 List<Future>
executor.invokeAny(tasks);   // 取第一个完成的结果
```

`ExecutorService` 实现 `AutoCloseable` 是 Java 21 的能力。限流请靠 `Semaphore` / 连接池 / 下游容量，不要试图"复用虚拟线程"。

### 4. 结构化并发：`StructuredTaskScope`（预览）

把一组子任务当成一个工作单元：一个失败可自动取消其余，作用域退出保证不泄漏线程。**JDK 21~24 与 JDK 25 的 API 完全不同**：

JDK 25（JEP 505，第五次预览），需 `--enable-preview`：

```java
try (var scope = StructuredTaskScope.open(Joiner.<String>allSuccessfulOrThrow())) {
    Subtask<String> user  = scope.fork(() -> findUser(req.userId()));
    Subtask<String> order = scope.fork(() -> loadOrder(req.orderId()));

    scope.join();                   // 等待子任务完成，返回结果
    return new Response(user.get(), order.get());
}
```

常用 `Joiner`（均在 `java.util.concurrent.StructuredTaskScope.Joiner`）：
- `allSuccessfulOrThrow()`：任一子任务失败则取消其余并抛异常（对应旧版 `ShutdownOnFailure`）。
- `anySuccessfulResultOrThrow()`：第一个成功即返回并取消其余（对应旧版 `ShutdownOnSuccess`）。
- `awaitAll()` / `awaitAllSuccessfulOrThrow()`：只等待，不收集结果。
- `allUntil(predicate)`：满足条件时结束。

`Configuration` 可配 `withThreadFactory(...)`、`withName(...)`、`withTimeout(Duration)`；`Subtask` 提供 `get()`、`exception()`、`state()`。

JDK 21~24 的写法（已被 JDK 25 取代）：

```java
try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {
    Future<User> u = scope.fork(() -> findUser(id));
    scope.join();
    scope.throwIfFailed();
    return new Response(u.resultNow());
}
```

相比手动 `ExecutorService + Future`：`fork/join` 保证子任务不会比父任务活得更久，取消和异常传播是结构化的。

### 5. 上下文传递：`ScopedValue`

"有作用域、不可变、自动清理"的 `ThreadLocal` 替代品。绑定只在 `where(...).run/call` 的动态作用域内有效，退出自动解绑。JDK 21~24 为预览，JDK 25 转正（JEP 506）：

```java
static final ScopedValue<String> USER = ScopedValue.newInstance();

void handle(Request req) {
    ScopedValue.where(USER, req.user()).run(() -> {
        serviceA();        // 内部 USER.get() 直接可读
        serviceB();        // 若内部用 StructuredTaskScope.fork，子任务也继承 USER
    });                    // 退出作用域自动解绑，不残留
}
```

> 跨线程继承的范围：`ScopedValue` 只被 `StructuredTaskScope.fork` 的子任务自动继承（scope 创建时捕获绑定），**普通 `executor.submit` 启动的虚拟线程不会继承**——这点已用 JDK 25 实测确认；若需要传值给普通任务，显式捕获为局部变量传入即可。
>
> 注意：`ScopedValue` 传的是**上下文**，不是缓存；昂贵对象仍应交给连接池/缓存。

### 6. 与传统 Future / 阻塞式代码配合

虚拟线程让"阻塞式写法"重新划算，不必强行改成回调链：

```java
try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
    var results = tasks.stream()
        .map(t -> executor.submit(() -> blockingCall(t)))
        .map(f -> {
            try { return f.get(); }
            catch (Exception e) { throw new RuntimeException(e); }
        })
        .toList();
}
```

---

## 配置项（JVM 系统属性）

调度器（JDK 25 源码 `VirtualThread.createDefaultScheduler()` 实测）：

| 属性 | 含义 | 默认值 |
|---|---|---|
| `jdk.virtualThreadScheduler.parallelism` | carrier 并行度 | `Runtime.availableProcessors()` |
| `jdk.virtualThreadScheduler.maxPoolSize` | carrier 最大数量 | `max(parallelism, 256)` |
| `jdk.virtualThreadScheduler.minRunnable` | 保持可运行的最小 carrier 数 | `max(parallelism / 2, 1)` |
| `jdk.virtualThreadScheduler.timerQueues` | 延迟任务调度器队列数（必须是 2 的幂） | `max(highestOneBit(ncpus / 4), 1)` |

注意设置 `maxPoolSize` 时会把 parallelism 压到 `min(parallelism, maxPoolSize)`。其他：

| 属性 | 含义 |
|---|---|
| `jdk.preserveScopedValueCache` | 卸载/重挂载时是否保留 ScopedValue 缓存，默认 true |

诊断：pinning 通过 JFR 事件 `jdk.VirtualThreadPinned` 观测；`jdk.tracePinnedThreads` 是 JDK 21~23 的系统属性，**JDK 24+ 已移除**，不要在新版本上使用。

示例：

```bash
java -Djdk.virtualThreadScheduler.parallelism=8 \
     -Djdk.virtualThreadScheduler.maxPoolSize=128 \
     -jar app.jar
```

一般建议：**先别调**。默认并行度跟着 CPU 核数走通常就够；只有压测发现 carrier 饥饿或调度开销异常时再动。要限制并发请优先用 `Semaphore` / 连接池。

## 可观测性

- **JFR 事件**：`jdk.VirtualThreadStart`、`jdk.VirtualThreadEnd`、`jdk.VirtualThreadPinned`、`jdk.VirtualThreadSubmitFailed`。
- `jcmd <pid> Thread.dump_to_file -format=json vt.json`（JDK 21+）：导出包含虚拟线程的线程转储。
- JMX：`VirtualThreadSchedulerMXBean`（`jdk.management` 模块）。
- 注意监控 UI 是否把虚拟线程数误当成平台线程数。

---

## 注意事项

1. **不要池化虚拟线程。** 虚拟线程成本低且为短生命周期任务设计；按任务创建即可。需复用/限流的是数据库连接、HTTP 连接等昂贵资源。
2. **避免无界资源压力。** 能创建很多线程不代表下游能承载同等并发。用连接池、`Semaphore`、超时、队列或速率限制保护数据库和服务。
3. **限制 CPU 并行度。** CPU 密集任务应使用有界执行器或按 CPU 核数规划；大量虚拟线程不会增加处理器核心。
4. **留意 pinning。** 避免在长时间阻塞的 `synchronized` 临界区中执行 I/O；缩短锁内工作，必要时使用 `ReentrantLock`。不要仅为虚拟线程而机械替换所有 `synchronized`。
5. **线程局部变量仍然有效，但要谨慎。** 虚拟线程支持 `ThreadLocal`，不过大量线程配合大对象可能放大内存占用；上下文传递更推荐 `ScopedValue`。
6. **中断与取消仍重要。** 阻塞调用应处理 `InterruptedException`，提交任务应设计取消与超时；虚拟线程不会自动解决任务生命周期问题。
7. **不要依赖线程优先级。** 虚拟线程优先级固定，不适合用于调度控制；应用应通过执行器和资源约束管理负载。
8. **排查和观测方式有变化。** 使用 JFR / 支持虚拟线程的 JDK 工具（见上节），避免把虚拟线程数量误认为平台线程数量。
9. **第三方库需验证。** 阻塞行为、native 调用、线程局部状态及取消语义可能影响虚拟线程收益，按实际依赖和 JDK 版本压测验证。

## 快速判断

- 大量任务主要等待 I/O，且调用链是阻塞式：适合尝试虚拟线程。
- 少量任务或 CPU 密集任务：通常不会因虚拟线程获得性能提升。
- 下游容量有限：必须另加并发/速率限制。
- 迁移时：先测吞吐、延迟、内存、下游负载和 pinning，再决定是否上线。
