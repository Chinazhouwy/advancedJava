package com.advancedjava.oomDemo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 演示一：堆内存 OOM（java.lang.OutOfMemoryError: Java heap space）。
 *
 * <p>这是最常见、也最容易定位的一种 OOM：老年代被活对象塞满，GC 回收不掉，
 * 最终连 new 一个对象都分不出空间，JVM 抛出 {@link OutOfMemoryError}。
 *
 * <p><b>复现方式（JDK8 + CMS）</b>：
 *
 * <pre>
 * java -Xms256m -Xmx256m \
 *      -XX:+UseConcMarkSweepGC -XX:+PrintGCDetails -XX:+PrintGCDateStamps \
 *      -Xloggc:logs/oom/gc-heapoom.log \
 *      -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=logs/oom \
 *      -cp jdk8/target/classes com.advancedjava.oomDemo.HeapOomDemo
 * </pre>
 *
 * <p><b>看点</b>：
 * <ol>
 *   <li>GC 日志里 Full GC 一次比一次频繁、每次回收后老年代占用几乎不下降 —— 说明对象都是强引用可达的，回收不了；</li>
 *   <li>最后 {@code Java heap space} 抛出，同时因为开了 HeapDumpOnOutOfMemoryError，会自动落一个 heap dump；</li>
 *   <li>用 MAT 分析 dump，会发现 {@code HashMap} / {@code Node} 占大头，引用链最终指向 {@code leakList} 这个静态字段。</li>
 * </ol>
 */
public final class HeapOomDemo {

    private HeapOomDemo() {
    }

    /** 1MB 的填充字节数组，用来让对象"看起来"更重，堆更容易被撑满。 */
    private static final int ONE_MB = 1024 * 1024;

    /** 模拟业务里常见的"缓存"：一个只进不出的静态 Map。 */
    private static final Map<Long, Node> CACHE = new HashMap<>();

    /** 模拟业务里常见的"累加结果集"：一个只追加不清空的 List。 */
    private static final List<Node> LEAK_LIST = new ArrayList<>();

    private static long idSeq = 0L;

    /**
     * 被缓存的数据节点。
     * 刻意带上一个 payload，这样单个对象的 retained size 更明显，MAT 里更好看。
     */
    static final class Node {
        private final long id;
        private final byte[] payload = new byte[256 * 1024];
        private Node next;

        Node(long id) {
            this.id = id;
        }
    }

    public static void main(String[] args) {
        System.out.println("HeapOomDemo start, maxHeap="
                + Runtime.getRuntime().maxMemory() / ONE_MB + "MB");

        // 每轮同时往 Map 和 List 里塞对象，两个都是强引用，GC 完全无法回收
        while (true) {
            long id = idSeq++;
            Node node = new Node(id);
            CACHE.put(id, node);
            LEAK_LIST.add(node);

            if (id % 200 == 0) {
                System.out.printf("added %d nodes, cacheSize=%d, listSize=%d%n",
                        id, CACHE.size(), LEAK_LIST.size());
            }
        }
    }
}
