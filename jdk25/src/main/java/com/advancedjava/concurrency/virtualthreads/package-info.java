/**
 * 虚拟线程（JDK 21+）教学包：原理、常用 API 与注意事项，全部配有可运行示例。
 *
 * <p>本包内容：
 * <ul>
 *   <li>{@link #}  overview：见同目录 README.md（原理 / API / 注意事项）；</li>
 *   <li>8 个可运行 demo，覆盖创建、执行器、结构化并发、ScopedValue、
 *       调度器配置与可观测性、取消与优先级、pinning；见同目录 DEMOS.md；</li>
 *   <li>本模块使用 JDK 25，Maven 负责编译；运行两个结构化并发示例时需加 --enable-preview。</li>
 * </ul>
 *
 * @see <a href="README.md">虚拟线程原理、API 与注意事项</a>
 * @see <a href="DEMOS.md">可运行 demo 编译运行说明</a>
 */
package com.advancedjava.concurrency.virtualthreads;
