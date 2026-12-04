package com.tide;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 潮汐 Tide 启动类。
 *
 * <p>【启动期】从 main() 执行到应用就绪，方向自下而上：
 * DataSource → SqlSessionFactory（此步解析 Mapper XML）→ Mapper 代理 → Service → Controller。
 *
 * <p>【运行期】应用就绪后每个请求，方向自上而下：
 * Filter → Interceptor → Controller → Aspect → Service → Mapper → JDBC → MySQL。
 */
@SpringBootApplication
/*
 * 扫描范围显式列出，不用整体包名：MapperScan 会把包内所有接口都注册成 Mapper 代理，
 * 若直接写 com.tide.module 会把 Service 接口也一起代理掉。
 * 前三条是「标准布局」（XxxMapper 放在 xxx.mapper 下），后两条是后补模块的扁平布局。
 */
@MapperScan({
        "com.tide.module.**.mapper",
        "com.tide.module.ai.kb",
        "com.tide.module.ai.insight",
        "com.tide.module.exercise.extra"
})
@EnableAsync
@EnableScheduling
public class TideApplication {

    public static void main(String[] args) {
        SpringApplication.run(TideApplication.class, args);
    }
}
