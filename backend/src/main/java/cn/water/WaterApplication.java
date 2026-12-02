package cn.water;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 水务 API 启动入口，扫描数据访问接口并加载 Spring 配置。 */
@SpringBootApplication
@MapperScan("cn.water.mapper")
public class WaterApplication {
    /** 使用命令行参数启动服务。 */
    public static void main(String[] args) {
        SpringApplication.run(WaterApplication.class, args);
    }
}
