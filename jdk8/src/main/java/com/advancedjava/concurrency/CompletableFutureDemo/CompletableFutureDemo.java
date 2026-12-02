package com.advancedjava.concurrency.CompletableFutureDemo;

import org.junit.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

public class CompletableFutureDemo {

    @Test
   public void test01() throws ExecutionException, InterruptedException {
        System.out.println("1");
        CompletableFuture<String> future = CompletableFuture.supplyAsync(() -> {
            System.out.println("2");
            try {
                TimeUnit.MILLISECONDS.sleep(1000);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
            System.out.println("3");
            return "NO1";
        });
        System.out.println("4");

        String rs = future.get();
        System.out.println("5");
        System.out.println(rs);

//        future.complete()

        /**
         * public CompletableFuture<String> fetch(boolean cached) {
         *     if (cached) {
         *         return CompletableFuture.completedFuture("test"); // 同步结果，包装成 future
         *     }
         *     return asyncLoadFromDb(); // 真正的异步
         * }
         */
        CompletableFuture<String> done =  CompletableFuture.completedFuture("test");

        System.out.println(done.get());
    }

    @Test
    public void test02(){
        CompletableFuture<String> f2 = CompletableFuture.supplyAsync(()-> "xxxxx");
        f2.join();
    }

}
