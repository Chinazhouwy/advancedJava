package com.advancedjava.redisson;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import org.redisson.Redisson;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.redisson.config.Config;

/**
 * 演示 3：RBloomFilter 布隆过滤器 + 空值缓存 防缓存穿透。
 *
 * <p>判断规则：
 * - {@code bloomFilter.contains(id) == false} -> 一定不存在，直接返回，不查 Redis 也不查 DB；
 * - {@code bloomFilter.contains(id) == true}  -> 可能存在（有极小误判率），查缓存/DB 并用短 TTL 空值兜底。
 *
 * <p>运行命令：mvn -pl jdk8 exec:java -Dexec.mainClass=com.advancedjava.redisson.BloomFilterDemo
 */
public class BloomFilterDemo {

    private static final String NULL_VALUE = "NULL";
    private static final Map<Long, String> FAKE_DB = new HashMap<Long, String>();

    static {
        FAKE_DB.put(101L, "iPhone 16");
        FAKE_DB.put(102L, "MacBook Pro");
    }

    public static void main(String[] args) {
        Config config = new Config();
        config.setCodec(StringCodec.INSTANCE);
        config.useSingleServer().setAddress("redis://127.0.0.1:6379");
        RedissonClient redisson = Redisson.create(config);

        try {
            // 1. 初始化布隆过滤器：预计存入 10000 个元素，允许误判率 1%
            RBloomFilter<Long> bloomFilter = redisson.getBloomFilter("demo:bf:product");
            bloomFilter.tryInit(10000L, 0.01d);

            // 2. 启动预热：将数据库已有商品 ID 放入布隆过滤器
            for (Long id : FAKE_DB.keySet()) {
                bloomFilter.add(id);
            }

            // 3. 查询存在的商品与不存在的商品对比
            System.out.println("查存在的 ID=101 -> " + queryProduct(redisson, bloomFilter, 101L));
            System.out.println("再次查 ID=101   -> " + queryProduct(redisson, bloomFilter, 101L));
            System.out.println("查不存在 ID=999 -> " + queryProduct(redisson, bloomFilter, 999L));

            // 清理演示 key
            bloomFilter.delete();
            redisson.getBucket("demo:product:101").delete();
        } finally {
            redisson.shutdown();
        }
    }

    private static String queryProduct(RedissonClient redisson, RBloomFilter<Long> bloomFilter, long id) {
        // 第一步：布隆过滤器拦截绝大部分不存在的随机 ID
        if (!bloomFilter.contains(id)) {
            return "[布隆过滤器直接拦截，未查缓存和DB]";
        }

        // 第二步：查 Redis 缓存
        RBucket<String> bucket = redisson.getBucket("demo:product:" + id);
        String cached = bucket.get();
        if (cached != null) {
            return NULL_VALUE.equals(cached) ? null : cached + " (命中缓存)";
        }

        // 第三步：查数据库；若布隆过滤器发生误判查不到，写短过期 NULL 兜底
        String dbValue = FAKE_DB.get(id);
        if (dbValue == null) {
            bucket.set(NULL_VALUE, Duration.ofMinutes(1));
            return null;
        }
        bucket.set(dbValue, Duration.ofMinutes(10));
        return dbValue + " (查DB并回写缓存)";
    }
}
