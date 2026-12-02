package com.advancedjava.concurrency.virtualthreads;

import java.util.List;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.StructuredTaskScope.Joiner;
import java.util.concurrent.StructuredTaskScope.Subtask;

/**
 * JDK 25 版结构化并发（JEP 505，第五次预览）演示。
 *
 * <p>需 --enable-preview 编译和运行。JDK 21~24 的 API 不同，
 * 见 README 或本包 StructuredConcurrencyLegacyDemo 的说明。
 */
public class StructuredConcurrencyDemo {

    public static void main(String[] args) throws Exception {
        Response ok = handle(new Request(1, 100));
        System.out.println("成功结果: " + ok);

        try {
            handle(new Request(2, -1)); // 会触发失败
        } catch (Exception e) {
            System.out.println("预期失败: " + e);
        }

        String fastest = fastestOfThree();
        System.out.println("最快返回: " + fastest);
    }

    record Request(int userId, int orderId) { }
    record Response(String user, String order) { }

    /** allSuccessfulOrThrow：任一子任务失败，取消其余并抛异常。 */
    static Response handle(Request req) throws Exception {
        try (var scope = StructuredTaskScope.open(Joiner.<String>allSuccessfulOrThrow())) {
            Subtask<String> user = scope.fork(() -> findUser(req.userId()));
            Subtask<String> order = scope.fork(() -> loadOrder(req.orderId()));

            scope.join();
            return new Response(user.get(), order.get());
        }
    }

    /** anySuccessfulResultOrThrow：第一个成功即返回，其余取消。 */
    static String fastestOfThree() throws Exception {
        try (var scope = StructuredTaskScope.open(Joiner.<String>anySuccessfulResultOrThrow())) {
            scope.fork(() -> callReplica("A", 600));
            scope.fork(() -> callReplica("B", 200));
            scope.fork(() -> callReplica("C", 400));
            return scope.join();
        }
    }

    private static String findUser(int id) throws InterruptedException {
        Thread.sleep(100);
        if (id < 0) {
            throw new IllegalArgumentException("bad user id: " + id);
        }
        return "user-" + id;
    }

    private static String loadOrder(int id) throws InterruptedException {
        Thread.sleep(150);
        if (id < 0) {
            throw new IllegalArgumentException("bad order id: " + id);
        }
        return "order-" + id;
    }

    private static String callReplica(String name, long delayMs) throws InterruptedException {
        Thread.sleep(delayMs);
        return "replica-" + name;
    }
}
