package com.huanew.newsbot.scheduler;

import com.huanew.newsbot.service.NewsPipelineService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
/**
 * 定时调度器。
 * 这里不包含具体业务逻辑，只负责按配置触发流水线服务。
 */
public class NewsDigestScheduler {

    private final NewsPipelineService newsPipelineService;

    @Scheduled(cron = "${news.schedule}")
    public void runHourlyDigest() {
        // 定时任务被触发时，记录一条中文日志，方便排查调度是否按预期执行。
        log.info("开始执行定时新闻简报任务。");
        newsPipelineService.runHourlyDigest();
    }
}
