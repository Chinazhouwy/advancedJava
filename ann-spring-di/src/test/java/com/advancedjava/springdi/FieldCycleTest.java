package com.advancedjava.springdi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Lazy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FieldCycleTest {
    @Test
    void shouldShareTheSameSingletonWhenCyclesAreAllowed() {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(true, A.class, B.class)) {
            context.refresh();

            A a = context.getBean(A.class);
            B b = context.getBean(B.class);
            assertSame(a, b.a);
            assertSame(b, a.b);
        }
    }

    @Test
    void shouldFailForFieldInjectionWhenCyclesAreDisallowed() {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(false, A.class, B.class)) {
            BeanCreationException failure = assertThrows(BeanCreationException.class, context::refresh);
            assertInstanceOf(BeanCurrentlyInCreationException.class, failure.getMostSpecificCause());
        }
    }

    @Test
    void shouldStartWithLazyEvenWhenCyclesAreDisallowedAndNoMethodIsAsync() {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(false, A.class, LazyB.class)) {
            context.refresh();

            assertEquals("A", context.getBean(LazyB.class).a.name());
        }
    }

    interface BDependency {
    }

    static class A {
        @Autowired
        BDependency b;

        public String name() {
            return "A";
        }
    }

    static class B implements BDependency {
        @Autowired
        A a;
    }

    static class LazyB implements BDependency {
        @Autowired
        @Lazy
        A a;
    }
}
