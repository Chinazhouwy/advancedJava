# ANN 风格的 Spring 依赖注入测试

这里不启动 ANN，也不连接数据库。按确认的 ANN 版本使用 Spring Framework **5.3.34**。这个独立 Maven 项目不会更改主项目的 Spring Boot 3 依赖，兼容 Java 8 及以上。

```bash
mvn -f ann-spring-di/pom.xml test
```

1. [FieldCycleTest](src/test/java/com/advancedjava/springdi/FieldCycleTest.java)：字段互注在允许循环时能启动，禁用时失败；禁用时加一侧 `@Lazy` 也能启动，不需要 `@Async`。
2. [MixedInjectionOrderTest](src/test/java/com/advancedjava/springdi/MixedInjectionOrderTest.java)：A 用构造器注入 B，B 用字段注入 A；只交换注册顺序，结果就不同。
3. [AsyncCycleTest](src/test/java/com/advancedjava/springdi/AsyncCycleTest.java)：A 有 `@Async`，B 先拿到原始 A 时会报错；改变顺序或给 B 的注入点加 `@Lazy` 可以避免这个失败。

部分测试故意让容器启动失败，属于断言通过的预期现象。如需对比另一个 Spring Framework 版本，可以通过 `-Dspring.version=目标版本` 覆盖默认值。
