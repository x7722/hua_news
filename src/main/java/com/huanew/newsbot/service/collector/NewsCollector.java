package com.huanew.newsbot.service.collector;

import com.huanew.newsbot.common.SourceType;
import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.dto.CollectedNewsDto;

import java.util.List;

/**
 * 新闻采集器统一接口。
 * 不同来源类型（RSS、网页等）都通过这个接口暴露采集能力，便于统一编排。
 */
public interface NewsCollector {

    /**
     * 判断当前采集器是否支持某种来源类型。
     *
     * @param sourceType 来源类型
     * @return 支持返回 true，否则返回 false
     */
    boolean supports(SourceType sourceType);

    /**
     * 根据来源配置执行一次采集。
     *
     * @param source 单个来源配置
     * @return 原始采集结果列表
     */
    List<CollectedNewsDto> collect(NewsProperties.SourceProperties source);
}
