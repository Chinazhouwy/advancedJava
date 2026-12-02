# AGENTS.md - 代码智能体开发指南
本文档为在本代码仓库中工作的AI编码智能体提供核心操作规范。本仓库是基于**Maven 多模块 + Spring Boot 3.3.0（仅 jdk17）**的Java进阶项目，核心内容包括：Java Agent技术、并发编程模式、Java Records特性、序列化（Jackson/Fastjson2）、IO操作以及Spring框架集成。

---
## 模块与构建命令
- `jdk8`：兼容 Java 8 的基础示例。不要引入 Java 9+ API 或高版本运行时依赖。
- `jdk17`：Records、Spring Boot 3 和其他 Java 17 示例。
- `jdk21`：ta4j 示例及其资源。
- `jdk25`：虚拟线程与预览 API；必须用 JDK 25 构建和运行。

从根目录执行，Maven 根据自身运行 JDK 决定聚合模块。单独运行插件目标时使用 `-pl` 指定模块：

```bash
mvn clean verify
mvn -pl jdk8 clean verify
mvn -pl jdk17 clean package -DskipTests
mvn -pl jdk17 spring-boot:run -Dspring-boot.run.main-class=com.advancedjava.springwebflux.SpringWebFluxDemoApplication
mvn -pl jdk17 test -Dtest=CandidateProfileTest
mvn -pl jdk17 test -Dtest=CandidateProfileTest#shouldTrimNameAndDefensivelyCopySkills
mvn -pl jdk17 test '-Dtest=*Record*Test'
```

测试位于各模块的 `src/test/java`。`jdk17` 支持 JUnit 4（Vintage）与 JUnit 5。

---
## 代码风格规范
### 导入顺序
1. Java标准库包（`java.*`, `javax.*`）
2. 第三方依赖库（`org.junit`, `com.alibaba.fastjson2`等）
3. 项目内部代码（`com.advancedjava.*`）
除非是教学演示必须，否则禁止随意新增第三方依赖。

### 格式化规范
- 缩进：4个空格（禁止使用Tab）
- 大括号：即使是单行语句也必须使用大括号
- 空格：关键字后加空格（`if `, `for `），运算符前后加空格（`a + b`），方法名和括号之间不加空格
- 行长度：无严格限制，优先保证可读性

### 命名规范
- 类名：大驼峰命名（`CandidateProfile`, `ConcurrencyDemoApp`）
- 方法/变量名：小驼峰命名（`hasSkill()`, `candidateProfile`）
- 测试方法名：以`should`开头或清晰描述行为（`shouldValidateNullName`）
- 包名：全小写，用点分隔（`com.advancedjava.interview.records`）

### 类型与声明规范
- 优先使用Java 17+新特性：用records作为不可变数据载体，使用密封类、模式匹配等特性
- Records规范：在紧凑构造器中完成参数校验，对可变字段做防御性拷贝
- 泛型：合理使用泛型保证类型安全，复杂类型推断场景可使用`var`关键字
- POJO规范：正确实现`equals()`, `hashCode()`, `toString()`方法，对可变参数做防御性拷贝

### 错误处理规范
- 优先使用Java标准异常（`IllegalArgumentException`, `UnsupportedOperationException`）
- 所有公共API入口必须做参数校验，包含清晰的错误信息
- 只有能显著提升代码价值时才自定义异常，编程错误优先使用非受检异常

---
## 核心约定
1. 编写代码前先参考同目录下的现有文件，保持风格一致
2. 现有文件中的中文注释要保持一致性（项目以教学演示为目的）
3. 代码清晰度优先于微优化（教学属性是本项目核心）
4. 新增功能必须包含对应的测试覆盖
5. 禁止使用 Maven 以外的构建工具，各模块遵循自己的 Java 版本
6. Spring组件开发：遵循Spring Boot规范，优先使用构造注入而非字段注入
