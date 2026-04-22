package com.huanew.newsbot.service.collector;

import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.dto.CollectedNewsDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
/**
 * 新闻采集编排服务。
 * 负责遍历 application.yml 中配置的所有新闻源，并调用对应的采集器执行采集。
 */
public class NewsCollectionService {

    private final NewsProperties newsProperties;
    private final List<NewsCollector> collectors;

    /**
     * 采集所有已启用的来源。
     *
     * @return 所有来源聚合后的原始新闻列表
     */
    public List<CollectedNewsDto> collectAll() {
        List<CollectedNewsDto> collected = new ArrayList<>();
        for (NewsProperties.SourceProperties source : newsProperties.getSources()) {
            // 如果来源被显式关闭，直接跳过，不参与本轮采集。
            if (!source.isEnabled()) {
                continue;
            }

            // 根据来源类型找到“最合适的那个采集器”，例如 RSS 交给 RssNewsCollector。
            collectors.stream()
                    .filter(collector -> collector.supports(source.getType()))
                    .findFirst()
                    // 找到之后立刻执行采集，并把结果合并进总列表。
                    .ifPresent(collector -> collected.addAll(collector.collect(source)));
        }
        return collected;
    }
}
