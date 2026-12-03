package com.tide.web.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * 让 Redis 健康检查跟随 {@code tide.cache.store} 自动开关。
 *
 * <p><b>为什么需要这个类</b>：只要 classpath 上有
 * {@code spring-boot-starter-data-redis}，Spring Boot 就一定会注册
 * {@code RedisHealthIndicator}——它<b>不关心业务是否真的在用 Redis</b>。
 * 本机没装 Redis 时（{@code CACHE_STORE=memory}），这个探测必然连接失败，
 * 于是 {@code /actuator/health} 返回 503、整体状态 DOWN。
 *
 * <p>这不是「可以忽略的噪音」：健康检查是部署编排、负载均衡、监控告警的判据。
 * 一个永远 DOWN 的健康端点等于把这条判据废掉——运维会习惯性忽略红灯，
 * 真正出事时也一样被忽略。要么让它如实反映可用性，要么就别暴露它。
 *
 * <p><b>为什么不用 application.yml 写死</b>：静态配置无法表达「跟着 CACHE_STORE 变」。
 * 写成固定值就会出现两种错误：写 {@code enabled=false} 时，生产真用 Redis 了
 * 反而失去探测；写 {@code enabled=true} 时，开发环境永远 DOWN，回到当前问题。
 * 所以这里在环境准备阶段读一次 {@code tide.cache.store}，把结论写进属性源，
 * 后续自动配置读到的就是已经算好的值，不依赖 Bean 初始化顺序。
 *
 * <p>注册方式见 {@code META-INF/spring.factories}。
 */
public class CacheStoreHealthPostProcessor implements EnvironmentPostProcessor {

    private static final String STORE_KEY = "tide.cache.store";
    private static final String REDIS_HEALTH_KEY = "management.health.redis.enabled";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
        // 用户在配置文件或环境变量里显式指定过，就尊重用户的决定，不覆盖
        if (env.containsProperty(REDIS_HEALTH_KEY)) {
            return;
        }

        // 与 RedisQuotaStore / MemoryQuotaStore 的 matchIfMissing 保持一致：
        // 缺省即 redis，因此只有明确写成 memory 时才关掉探测
        String store = env.getProperty(STORE_KEY, "redis");
        if (!"memory".equalsIgnoreCase(store)) {
            return;
        }

        // addLast 而非 addFirst：它是兜底默认值，不该压过用户后来传入的任何配置
        env.getPropertySources().addLast(new MapPropertySource(
                "cacheStoreAwareRedisHealth",
                Map.of(REDIS_HEALTH_KEY, "false")));
    }
}
