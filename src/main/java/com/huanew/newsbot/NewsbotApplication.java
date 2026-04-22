package com.huanew.newsbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@ConfigurationPropertiesScan
/**
 * 项目启动入口。
 * 这里同时开启了两个全局能力：
 * 1. 定时调度：让每小时新闻任务可以按照配置自动执行。
 * 2. 配置属性扫描：让 application.yml 中的自定义配置自动绑定到配置类。
 */
public class NewsbotApplication {

    public static void main(String[] args) {
        // 启动整个 Spring Boot 应用，上下文初始化后所有 Bean、定时任务、数据库连接等都会就绪。
        SpringApplication.run(NewsbotApplication.class, args);
    }
}
