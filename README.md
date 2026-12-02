# Advanced Java 示例项目

本项目包含了一系列Java高级特性的示例代码，主要涉及Java Agent技术、多线程编程、IO操作等。

另外有一个 RAG（检索增强生成）目录：Java 侧演示检索和生成，文档解析与切分放在 `tools/rag_ingest/` 的 Python 脚本里——见 [8. RAG 检索增强生成演示](#8-rag-检索增强生成演示)。

## 项目结构与构建

项目使用 Maven 3.9.x。根目录只聚合模块，各模块独立编译、测试和打包，不互相依赖。

| 模块 | 构建 JDK | 示例 |
| --- | --- | --- |
| [jdk8](jdk8/pom.xml) | 8 或更高 | 基础并发、IO/NIO、引用、Netty、JVM OOM（CMS 复现用 JDK 8） |
| [jdk17](jdk17/pom.xml) | 17 或更高 | Spring Boot 3.3.0、Records、Java Agent/Attach、AI/RAG、Redis、MQ、Neo4j、异步 Excel |
| [jdk21](jdk21/pom.xml) | 21 或更高 | ta4j 0.22.6、JFreeChart 和行情数据。图表示例保留原来的注释状态 |
| [jdk25](jdk25/pom.xml) | **仅 25** | 虚拟线程、ScopedValue、StructuredTaskScope 预览 API |

在仓库根目录执行。先用 `mvn -version` 确认 Maven 实际使用的 JDK（由 `JAVA_HOME` 决定）：

```bash
mvn clean verify                    # 根据 Maven 当前使用的 JDK 构建可用模块
mvn -pl jdk8 clean verify           # 仅 JDK 8 模块，可直接用 JDK 8 运行 Maven
mvn -pl jdk17 clean verify          # JDK 17+
mvn -pl jdk21 clean verify          # JDK 21+
mvn -pl jdk25 clean verify          # JDK 25，编译和测试自动启用预览特性
```

聚合构建会随 JDK 版本逐级纳入模块：JDK 8–16 只构建 `jdk8`；JDK 17–20 加入 `jdk17`；JDK 21+ 再加入 `jdk21`。`jdk25` 只在 **JDK 25** 下加入，因为预览字节码绑定该版本。产物分别写入各模块的 `target/` 目录。IDE 中请从根 POM 重新导入 Maven 项目，不沿用原单模块的 classpath。

## 核心功能

### 1. Java Agent 技术

项目演示了Java Agent的两种使用方式：

#### 静态加载（Premain）
- 在JVM启动时通过命令行参数加载Agent
- [MethodAgentMain.java](jdk17/src/main/java/com/advancedjava/agent/MethodAgentMain.java) 实现了premain方法
- 可以在类加载时对字节码进行修改

#### 动态加载（Agentmain）
- 在JVM运行时动态加载Agent
- [MethodAgentMain.java](jdk17/src/main/java/com/advancedjava/agent/MethodAgentMain.java) 实现了agentmain方法
- 使用[Javassist](https://www.javassist.org/)库对目标类的方法进行增强

### 2. 多线程编程示例

包含了多个关于Java并发编程的示例：
- [ConditionTest.java](jdk8/src/main/java/com/advancedjava/concurrency/lock/ConditionTest.java) - Condition条件变量使用示例
- [RenentrantLockTest.java](jdk8/src/main/java/com/advancedjava/concurrency/lock/RenentrantLockTest.java) - 可重入锁使用示例
- [ThreadsInterrupt.java](jdk8/src/main/java/com/advancedjava/concurrency/thread/ThreadsInterrupt.java) - 线程中断处理示例
- [forkJoin.java](jdk8/src/main/java/com/advancedjava/concurrency/forkjoin/forkJoin.java) - Fork/Join框架使用示例

### 3. IO操作示例

提供了各种IO操作的示例代码：
- [CharByte.java](jdk8/src/main/java/com/advancedjava/io/file/CharByte.java) - 字符与字节流操作示例
- [FileUtils.java](jdk8/src/main/java/com/advancedjava/io/file/FileUtils.java) - 文件工具类示例
- [RandAccessFileTests.java](jdk8/src/main/java/com/advancedjava/io/file/RandAccessFileTests.java) - 随机访问文件示例
- [IOTests.java](jdk8/src/main/java/com/advancedjava/io/IOTests.java) - 基础IO操作示例

### 4. Java Record 面试示例

新增了 `record` 的面试高频用法示例：
- [CandidateProfile.java](jdk17/src/main/java/com/advancedjava/interview/records/CandidateProfile.java) - 紧凑构造器校验、重载构造器、防御性拷贝
- [CandidateProfileClassic.java](jdk17/src/main/java/com/advancedjava/interview/records/CandidateProfileClassic.java) - 传统POJO等价实现（字段/getter/equals/hashCode/toString 手写）
- [InterviewResult.java](jdk17/src/main/java/com/advancedjava/interview/records/InterviewResult.java) - 组合record、静态工厂方法、参数归一化
- [InterviewResultClassic.java](jdk17/src/main/java/com/advancedjava/interview/records/InterviewResultClassic.java) - 传统POJO等价实现（便于与record对照）
- [RecordDemoApp.java](jdk17/src/main/java/com/advancedjava/interview/records/RecordDemoApp.java) - 访问器、值相等、toString 示例
- [CandidateProfileTest.java](jdk17/src/test/java/com/advancedjava/interview/records/CandidateProfileTest.java) - 单元测试覆盖核心行为

对照重点：
1. record 访问器是 `name()`，传统POJO通常是 `getName()`
2. record 自动生成 `equals/hashCode/toString`，传统POJO需要手写
3. record 同样可以写构造器校验和业务方法，不只是“裸字段”

### 5. Jackson/Fastjson2 序列化示例

新增了 `record + 传统POJO` 在两种 JSON 工具下的对照示例：
- [CandidatePayloadRecord.java](jdk17/src/main/java/com/advancedjava/interview/serialization/CandidatePayloadRecord.java) - record + 旧字段别名兼容（`years` -> `yearsOfExperience`）
- [CandidatePayloadClassic.java](jdk17/src/main/java/com/advancedjava/interview/serialization/CandidatePayloadClassic.java) - 传统POJO写法对照
- [JsonSerializationDemoApp.java](jdk17/src/main/java/com/advancedjava/interview/serialization/JsonSerializationDemoApp.java) - Jackson/Fastjson2 序列化与反序列化演示
- [JsonSerializationExamplesTest.java](jdk17/src/test/java/com/advancedjava/interview/serialization/JsonSerializationExamplesTest.java) - 兼容性与往返测试

### 6. 主流框架 Record 用法示例

新增了 `Spring Boot / Spring Web / Spring Data JPA / JDK` 的 record 代码示例：
- [InterviewAiProperties.java](jdk17/src/main/java/com/advancedjava/interview/frameworks/spring/InterviewAiProperties.java) - `@ConfigurationProperties` + record 配置绑定
- [InterviewRecordController.java](jdk17/src/main/java/com/advancedjava/interview/frameworks/spring/InterviewRecordController.java) - Spring Web 请求/响应 DTO 使用 record
- [InterviewResultRepository.java](jdk17/src/main/java/com/advancedjava/interview/frameworks/springdata/InterviewResultRepository.java) - JPA 用 record 做查询投影（constructor expression）
- [RecordIntrospectionDemo.java](jdk17/src/main/java/com/advancedjava/interview/frameworks/jdk/RecordIntrospectionDemo.java) - JDK 反射 API 读取 record 元数据
- [RecordIntrospectionDemoTest.java](jdk17/src/test/java/com/advancedjava/interview/frameworks/jdk/RecordIntrospectionDemoTest.java) - JDK record 反射测试

### 7. 并发高级功能点小 Demo

新增了可直接运行的并发小实验（均带中文注释）：
- [ConcurrencyFeatureShowcaseApp.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/ConcurrencyFeatureShowcaseApp.java) - 串联入口，一次跑完全部 demo
- [ThreadPoolTuningDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/ThreadPoolTuningDemo.java) - 线程池参数与拒绝策略（CallerRuns 背压）
- [CompletableFutureOrchestrationDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/CompletableFutureOrchestrationDemo.java) - 并行编排、超时与兜底
- [SemaphoreBulkheadDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/SemaphoreBulkheadDemo.java) - Semaphore 限流/舱壁
- [CountDownLatchBatchDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/CountDownLatchBatchDemo.java) - 批任务汇聚
- [LongAdderVsAtomicLongDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/LongAdderVsAtomicLongDemo.java) - 高竞争计数对比
- [StampedLockOptimisticReadDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/StampedLockOptimisticReadDemo.java) - 乐观读 + 回退悲观读
- [AqsCustomMutexDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/AqsCustomMutexDemo.java) - AQS 自定义同步器（不可重入互斥锁）
- [LockSupportHandshakeDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/LockSupportHandshakeDemo.java) - LockSupport 线程握手
- [ConcurrentSkipListMapRankingDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/ConcurrentSkipListMapRankingDemo.java) - 跳表有序并发容器
- [CopyOnWriteArrayListReadMostlyDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/CopyOnWriteArrayListReadMostlyDemo.java) - 读多写少容器
- [ConcurrentHashMapComputeDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/ConcurrentHashMapComputeDemo.java) - compute 原子更新防超卖
- [CyclicBarrierPhaserDemo.java](jdk17/src/main/java/com/advancedjava/interview/concurrency/CyclicBarrierPhaserDemo.java) - 多阶段协作
- [CONCURRENCY_STUDY_MAP.md](CONCURRENCY_STUDY_MAP.md) - 并发高级知识总图（已覆盖/待进阶）

### 8. RAG 检索增强生成演示

三个文件，同一套流程，分别回答"RAG 是什么"、"生产里怎么写"、"真实文档怎么落地"：

- [RagDemo.java](jdk17/src/main/java/com/advancedjava/rag/RagDemo.java) - 单文件 110 行，零依赖离线可跑，看清五步：切块 → 向量化 → 余弦检索 → 拼提示词 → 生成。
- [RagProductionDemo.java](jdk17/src/main/java/com/advancedjava/rag/RagProductionDemo.java) - 生产形态：embedding、向量库、大模型全部走 HTTP API。默认 `MOCK=true` 不连任何服务，只把每一步真实会发出的请求原样打印；`MOCK=false` 填 4 个地址即可真跑（OpenAI 兼容接口 + Qdrant）。
- [RagFromPythonDemo.java](jdk17/src/main/java/com/advancedjava/rag/RagFromPythonDemo.java) - 真实文档管线：Python 解析 md/docx/pptx/xlsx/pdf 并切分，产出 `chunks.jsonl`；Java 只读这个文件做检索和生成。两边靠一行行 JSON 解耦。

```bash
mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.rag.RagDemo
mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.rag.RagProductionDemo

# 换成真实语料（可选）
DOCS_DIR=docs mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.rag.RagProductionDemo
```

第三条管线要先跑 Python 侧（依赖 python-docx / python-pptx / pypdf，见 [tools/rag_ingest/README.md](tools/rag_ingest/README.md)）：

```bash
python3 tools/rag_ingest/make_samples.py                                    # 生成 md/docx/pptx/xlsx/txt 五份同样内容的样例
python3 tools/rag_ingest/ingest.py tools/rag_ingest/samples -o out/chunks.jsonl --stats
mvn -pl jdk17 -q compile exec:java -Dexec.mainClass=com.advancedjava.rag.RagFromPythonDemo
```

换成自己的文档目录只需改 `ingest.py` 的第一个参数；Java 侧不需要任何改动（`CHUNKS_FILE` 可指定别的 jsonl）。

可选环境变量：`EMBED_BASE_URL` / `EMBED_API_KEY` / `EMBED_MODEL`、`VECTOR_URL`、`COLLECTION`、`LLM_BASE_URL` / `LLM_API_KEY` / `LLM_MODEL`。

## 构建和运行

请按目标模块选择 JDK；构建和运行外部服务示例前，按需配置本地环境变量。

### 本地环境变量

真实凭据统一放在项目根目录的 `.env` 中，该文件已被 Git 忽略；仓库只提交不含真实值的 [.env.example](.env.example)。运行 Java 示例前执行：

```bash
set -a
source .env
set +a
```

启动 Neo4j 时显式指定 `.env`，避免从其他工作目录执行时找不到配置：

```bash
docker compose --env-file .env -f dev/neo4j/compose.yml up -d
```

如果是新环境，先复制 `.env.example` 为 `.env`，再填写本地密码和模型服务 Key。

### 图数据库最短人脉路径 Demo

`WeChatShareGraphDemo` 使用 Neo4j 建模微信分享关系，查询业务员到潜在客户的最短人脉路径，并结合页面停留时长过滤低意向客户。启动方式和 Cypher 说明见 [docs/neo4j-wechat-shortest-path.md](docs/neo4j-wechat-shortest-path.md)。

### 本地灰度分流与 ALB 模拟 Demo

`dev/gray-routing` 使用 OpenResty + Lua + Redis 模拟七层 ALB 灰度分流：根据 `X-Gray-Token` 查询 Redis 灰度白名单，把请求转发到 normal 或 gray 机器组。启动命令、原理拆解和测试矩阵见 [docs/gray-routing-alb.md](docs/gray-routing-alb.md)，启动后可打开 [灰度验证页](http://localhost:8080/test)；命令行说明仍见 [dev/gray-routing/README.md](dev/gray-routing/README.md)。

### Redis 高级用法（Lua 脚本 + Java）Demo

顶层 `redis` 包（与 `interview` 平级），8 个独立 main 演示 Redis 高频进阶场景（基于 Jedis 直连本地 Redis）：

- [DistributedLockLuaDemo.java](jdk17/src/main/java/com/advancedjava/redis/DistributedLockLuaDemo.java) - 分布式锁 Lua 原子解锁（防误删他人锁）
- [SlidingWindowRateLimitDemo.java](jdk17/src/main/java/com/advancedjava/redis/SlidingWindowRateLimitDemo.java) - ZSET + Lua 滑动窗口限流
- [BatchIncrLuaDemo.java](jdk17/src/main/java/com/advancedjava/redis/BatchIncrLuaDemo.java) - 一次 EVAL 原子批量累加（对比 Pipeline）
- [CasUpdateLuaDemo.java](jdk17/src/main/java/com/advancedjava/redis/CasUpdateLuaDemo.java) - Lua CAS 比较并交换（对比 WATCH/MULTI）
- [DelayQueueLuaDemo.java](jdk17/src/main/java/com/advancedjava/redis/DelayQueueLuaDemo.java) - ZSET + Lua 延迟队列原子领取
- [StockOversellLuaDemo.java](jdk17/src/main/java/com/advancedjava/redis/StockOversellLuaDemo.java) - 防超卖 + Redis 7 FUNCTION 按名调用
- [StreamConsumeDemo.java](jdk17/src/main/java/com/advancedjava/redis/StreamConsumeDemo.java) - Stream 消费组消息队列（XADD/XREADGROUP/XACK/XPENDING）
- [VectorSearchDemo.java](jdk17/src/main/java/com/advancedjava/redis/VectorSearchDemo.java) - Redis 集成向量库（RediSearch KNN + RedisJSON + 混合检索）

运行前提 `docker run -d --name redis-demo -p 6379:6379 redis:8-alpine`（Redis 8 官方镜像已内置 search/ReJSON 模块，Demo 8 可直接跑），原理、运行命令与实测输出见 [docs/redis-lua.md](docs/redis-lua.md)；包内还有逐 Demo 详解版 [jdk17/src/main/java/com/advancedjava/redis/README.md](jdk17/src/main/java/com/advancedjava/redis/README.md)。

### TCC 三阶段流程 Demo

`SeataTccDemo` 用一个 Java 文件展示 `@GlobalTransactional`、`@LocalTCC` 和 `@TwoPhaseBusinessAction` 的核心用法。它是学习用的 Seata API 骨架，不是开箱即跑的多服务工程；代码和说明见 [docs/tcc-order-demo.md](docs/tcc-order-demo.md)。

### 运行示例

以下命令从仓库根目录执行。

```bash
mvn -pl jdk8 compile exec:java -Dexec.mainClass=com.advancedjava.concurrency.threadpool.MannelPool
mvn -pl jdk17 compile exec:java -Dexec.mainClass=com.advancedjava.interview.records.RecordDemoApp
mvn -pl jdk17 test -Dtest=CandidateProfileTest
mvn -pl jdk17 test -Dtest=JsonSerializationExamplesTest,RecordIntrospectionDemoTest
mvn -pl jdk17 spring-boot:run -Dspring-boot.run.main-class=com.advancedjava.springwebflux.SpringWebFluxDemoApplication
```

JDK 25 虚拟线程与结构化并发的运行方法见 [DEMOS.md](jdk25/src/main/java/com/advancedjava/concurrency/virtualthreads/DEMOS.md)。

#### Java Agent 打包与运行（JDK 17）

```bash
mvn -pl jdk17 package
JAR=jdk17/target/advancedjava-jdk17-1.0-SNAPSHOT.jar
AGENT=jdk17/target/advancedjava-jdk17-1.0-SNAPSHOT-jar-with-dependencies.jar

# 静态加载
java -javaagent:"$AGENT" -cp "$JAR" com.advancedjava.javaAgent.AgentTest

# 动态加载：先启动目标，再在另一个终端执行 AttachMain
java -cp "$JAR" com.advancedjava.javaAgent.AgentTest
java -cp "$JAR" com.advancedjava.javaAgent.AttachMain "$AGENT"
```

## 依赖项

- [Javassist 3.25.0-GA](https://www.javassist.org/) - 字节码操作库
- JUnit 4.13.1 - 单元测试框架
- JDK Tools - JVM工具类（用于动态attach到JVM进程）

## 注意事项

1. 请使用对应模块要求的 JDK 运行；JDK 25 的预览示例还需 `--enable-preview`
2. 动态Attach功能需要相应的权限设置
3. 在不同操作系统上运行时可能需要调整部分系统相关的代码
