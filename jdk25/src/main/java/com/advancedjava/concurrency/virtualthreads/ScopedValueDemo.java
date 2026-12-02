package com.advancedjava.concurrency.virtualthreads;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * ScopedValue 演示：JDK 25 已转正（JEP 506），无需 --enable-preview。
 *
 * <p>要点：
 * <ol>
 *   <li>绑定只在 where(...).run/call 的动态作用域内有效，退出自动解绑；</li>
 *   <li>嵌套绑定时内层覆盖外层，退出内层自动恢复；</li>
 *   <li>跨线程继承只发生在 StructuredTaskScope.fork 的子任务上（见
 *       StructuredConcurrencyDemo），普通 executor.submit 的虚拟线程不会继承。</li>
 * </ol>
 */
public class ScopedValueDemo {

    static final ScopedValue<String> USER = ScopedValue.newInstance();
    static final ThreadLocal<String> USER_TL = new ThreadLocal<>();

    public static void main(String[] args) throws Exception {
        System.out.println("=== ThreadLocal 的局限 ===");
        USER_TL.set("alice");
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<String> f = executor.submit(() -> String.valueOf(USER_TL.get()));
            System.out.println("executor 虚拟线程内 ThreadLocal = " + f.get()); // null
        }
        USER_TL.remove();

        System.out.println("=== ScopedValue 基本用法 ===");
        ScopedValue.where(USER, "alice").run(() -> {
            System.out.println("作用域内 USER.get() = " + USER.get());
            System.out.println("isBound = " + USER.isBound());

            // 注意：executor.submit 启动的虚拟线程不会继承绑定
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                Future<String> f = executor.submit(() ->
                        USER.isBound() ? USER.get() : "<unbound>");
                System.out.println("executor 虚拟线程内 = " + f.get()
                        + "（跨线程继承请用 StructuredTaskScope.fork）");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }

            // 需要传给普通任务时，显式捕获为局部变量即可
            String captured = USER.get();
            try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                Future<String> f = executor.submit(() -> "captured: " + captured);
                System.out.println(f.get());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // 作用域外自动解绑
        System.out.println("作用域外 USER.isBound() = " + USER.isBound());

        System.out.println("=== 嵌套覆盖 ===");
        ScopedValue.where(USER, "outer").run(() -> {
            System.out.println("外层: " + USER.get());
            ScopedValue.where(USER, "inner").run(() ->
                    System.out.println("内层: " + USER.get()));
            System.out.println("内层结束后: " + USER.get());
        });

        System.out.println("=== call() 带返回值 ===");
        String result = ScopedValue.where(USER, "bob").call(() -> "handled " + USER.get());
        System.out.println(result);
    }
}
