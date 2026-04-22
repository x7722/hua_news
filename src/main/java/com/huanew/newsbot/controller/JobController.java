package com.huanew.newsbot.controller;

import com.huanew.newsbot.dto.ManualPushResult;
import com.huanew.newsbot.dto.PipelineRunResult;
import com.huanew.newsbot.service.NewsPipelineService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
/**
 * 手动任务触发接口。
 * 当我们不想等定时任务触发时，可以直接通过这个接口手动跑一轮完整链路。
 */
public class JobController {

    private final NewsPipelineService newsPipelineService;

    @PostMapping("/news-digest/run")
    public PipelineRunResult runHourlyDigest() {
        // 直接调用编排服务执行一次完整任务，并把本轮处理结果原样返回给调用方。
        return newsPipelineService.runHourlyDigest();
    }

    @PostMapping("/news-digest/push-current")
    public ManualPushResult pushCurrentNews(@RequestParam(defaultValue = "50") int limit) {
        // 手动从数据库里挑出当前可推送的新闻事件，并立即推送到目标渠道。
        return newsPipelineService.pushCurrentNews(limit);
    }
}
