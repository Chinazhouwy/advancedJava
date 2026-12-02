package com.advancedjava.springdi;

import org.springframework.context.annotation.AnnotationConfigApplicationContext;

final class DiTestContext {
    private DiTestContext() {
    }

    static AnnotationConfigApplicationContext register(boolean allowCycles, Class<?>... beans) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getDefaultListableBeanFactory().setAllowCircularReferences(allowCycles);
        // 在 refresh() 前显式注册，方便对照不同的创建顺序。
        context.register(beans);
        return context;
    }
}
