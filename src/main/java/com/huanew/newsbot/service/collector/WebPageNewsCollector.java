package com.huanew.newsbot.service.collector;

import com.huanew.newsbot.common.SourceType;
import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.dto.CollectedNewsDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
/**
 * 网页采集器占位实现。
 * 当前 MVP 暂时不真正抓网页，这个类主要是为了保留后续扩展点。
 */
public class WebPageNewsCollector implements NewsCollector {

    @Override
    public boolean supports(SourceType sourceType) {
        return SourceType.WEBPAGE == sourceType;
    }

    @Override
    public List<CollectedNewsDto> collect(NewsProperties.SourceProperties source) {
        log.info("网页采集器暂未实现，当前跳过来源：{}。", source.getName());
        return List.of();
    }
}
