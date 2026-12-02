package com.advancedjava.concurrency.virtualthreads;

import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;

/**
 * ScopedValue 真正的跨线程继承场景：StructuredTaskScope.fork 的子任务。
 *
 * <p>scope 创建时会捕获当前线程的 ScopedValue 绑定，fork 出的虚拟线程自动继承。
 * 这是 JDK 25 文档明确支持、且实测可行的唯一 ScopedValue 跨线程继承方式。
 * 需 --enable-preview 编译和运行。
 */
public class ScopedValueInStructuredConcurrencyDemo {

    static final ScopedValue<String> USER = ScopedValue.newInstance();

    public static void main(String[] args) throws Exception {
        String result = ScopedValue.where(USER, "alice").call(() -> {
            try (var scope = StructuredTaskScope.open(Joiner.<String>allSuccessfulOrThrow())) {
                Subtask<String> userTask = scope.fork(() ->
                        "userTask sees: " + USER.get());     // 继承 alice
                Subtask<String> orderTask = scope.fork(() ->
                        "orderTask sees: " + USER.get());    // 继承 alice

                scope.join();
                return userTask.get() + " | " + orderTask.get();
            }
        });
        System.out.println(result);

        // fork 出的子任务内还可以重绑定，退出后恢复为继承值
        String nested = ScopedValue.where(USER, "outer").call(() -> {
            try (var scope = StructuredTaskScope.open(Joiner.<String>allSuccessfulOrThrow())) {
                Subtask<String> child = scope.fork(() -> {
                    String before = USER.get();
                    String during = ScopedValue.where(USER, "inner").call(USER::get);
                    return before + " -> " + during + " -> " + USER.get();
                });
                scope.join();
                return child.get();
            }
        });
        System.out.println("子任务内重绑定: " + nested);
    }
}
