package com.huanew.newsbot.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("/api")
/**
 * 健康检查接口。
 * 这个接口主要用于确认应用是否已经正常启动，适合本地联调和简单监控。
 */
public class HealthController {

    @GetMapping("/health")
    public Map<String, Object> health() {
        // 返回最基础的应用状态和当前时间，方便快速确认服务是否在线。
        return Map.of(
                "status", "运行中",
                "message", "新闻整理服务运行正常",
                "timestamp", LocalDateTime.now()
        );
    }
}
