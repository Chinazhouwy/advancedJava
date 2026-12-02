package com.advancedjava.springdi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MixedInjectionOrderTest {
    @Test
    void shouldFailWhenConstructorInjectedBeanStartsFirst() {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(true, A.class, B.class)) {
            BeanCreationException failure = assertThrows(BeanCreationException.class, context::refresh);
            assertInstanceOf(BeanCurrentlyInCreationException.class, failure.getMostSpecificCause());
        }
    }

    @Test
    void shouldStartWhenFieldInjectedBeanStartsFirst() {
        try (AnnotationConfigApplicationContext context = DiTestContext.register(true, B.class, A.class)) {
            context.refresh();

            A a = context.getBean(A.class);
            B b = context.getBean(B.class);
            assertSame(a, b.a);
            assertSame(b, a.b);
        }
    }

    static class A {
        final B b;

        A(B b) {
            this.b = b;
        }
    }

    static class B {
        @Autowired
        A a;
    }
}
