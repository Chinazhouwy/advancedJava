//package com.advancedjava.jdkSource;
//
//import java.util.ArrayList;
//import java.util.Collections;
//import java.util.List;
//import java.util.concurrent.ConcurrentHashMap;
//
//public class mapSource {
//    public static void main(String[] args) {
//        // ConcurrentHashMap map = new ConcurrentHashMap();
//        // map.computeIfAbsent(map, null);
//
//        // Collections.singletonList(null)
//
//        String[] strs = new String[3];
//        Object[] objs = strs;        // ← 这一步被允许，就叫"协变"
//
//        objs[0] = 42;                // 用 objs 这个名字，放了个 Integer。编译器：objs 是 Object[]，合理 ✓
//        // System.out.println(strs[0]);  // 用 strs 这个名字去取，说好的 String 变成了 Integer
//
//
//        List<String> strs1 = new ArrayList<>();
//        List<Object> objs1 = strs1;    // 假设允许 ← 如果允许，就叫泛型协变
//        objs1.add(42);                // 同一个列表、两个名字，塞进去一个 Integer ✓ 编译通过
//        String s = strs1.get(0);      // 取的时候……
//    }
//}
