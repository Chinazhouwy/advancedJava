package com.advancedjava.springdi;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsyncCycleTest {
    @Test
    void shouldFailWhenGroupReceivesRawApplyBeforeAsyncWrapping() {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(
                true, Apply.class, EagerGroup.class, AsyncConfig.class)) {
            BeanCreationException failure = assertThrows(BeanCreationException.class, context::refresh);
            Throwable cause = failure.getMostSpecificCause();
            assertInstanceOf(BeanCurrentlyInCreationException.class, cause);
            assertTrue(cause.getMessage().contains("raw version"), cause::getMessage);
        }
    }

    @Test
    void shouldStartWhenGroupStartsFirstAndReceivesTheFinalApplyProxy() {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(
                true, EagerGroup.class, Apply.class, AsyncConfig.class)) {
            context.refresh();

            ApplyService service = context.getBean(ApplyService.class);
            assertTrue(AopUtils.isJdkDynamicProxy(service));
            assertSame(service, context.getBean(EagerGroup.class).apply);
        }
    }

    @Test
    void shouldUseLazyProxyToReachTheAsyncProxyAfterStartup() throws Exception {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(
                true, Apply.class, LazyGroup.class, AsyncConfig.class)) {
            context.refresh();

            ApplyService lazyProxy = context.getBean(LazyGroup.class).apply;
            assertTrue(AopUtils.isJdkDynamicProxy(lazyProxy));
            assertNotSame(context.getBean(ApplyService.class), lazyProxy);
            assertEquals("ann-worker", lazyProxy.threadName().get(5, TimeUnit.SECONDS));
        }
    }

    public interface ApplyService {
        CompletableFuture<String> threadName();
    }

    interface PaidGroup {
    }

    static class Apply implements ApplyService {
        @Autowired
        PaidGroup group;

        @Override
        @Async("defaultTaskPool")
        public CompletableFuture<String> threadName() {
            return CompletableFuture.completedFuture(Thread.currentThread().getName());
        }
    }

    static class EagerGroup implements PaidGroup {
        @Autowired
        ApplyService apply;
    }

    static class LazyGroup implements PaidGroup {
        @Autowired
        @Lazy
        ApplyService apply;
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAsync
    static class AsyncConfig {
        @Bean(destroyMethod = "shutdown")
        ExecutorService defaultTaskPool() {
            return Executors.newSingleThreadExecutor(task -> new Thread(task, "ann-worker"));
        }
    }
}
