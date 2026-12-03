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
@MapperScan("com.tide.module.**.mapper")
@EnableAsync
@EnableScheduling
public class TideApplication {

    public static void main(String[] args) {
        SpringApplication.run(TideApplication.class, args);
    }
}
