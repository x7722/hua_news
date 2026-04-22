package com.huanew.newsbot.config;

import com.huanew.newsbot.common.SourceType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

@Validated
@ConfigurationProperties(prefix = "news")
@Getter
@Setter
/**
 * 新闻业务主配置。
 * 这里集中管理定时规则、聚类阈值、推送数量限制、可信来源以及新闻源列表。
 */
public class NewsProperties {

    /** 定时任务的 Cron 表达式，默认每小时整点执行一次。 */
    @NotBlank
    private String schedule = "0 0 * * * ?";

    /** 每一轮推送最多发送多少条事件。 */
    @Min(1)
    @Max(100)
    private int maxPerPush = 5;

    /** 标题相似度阈值，越高说明越严格。 */
    @Min(0)
    @Max(1)
    private double similarityThreshold = 0.8;

    /** 事件聚类的时间窗口，单位为小时。 */
    @Min(1)
    @Max(48)
    private int clusterWindowHours = 6;

    /** 去重时向前回看多少小时的历史新闻。 */
    @Min(1)
    @Max(168)
    private int dedupLookbackHours = 24;

    /** 事件达到多少重要性分数才允许进入推送候选。 */
    @Min(1)
    @Max(5)
    private int minImportanceToPush = 1;

    /** 可信来源名单，用于放宽单一来源事件的推送限制。 */
    private List<String> trustedSources = new ArrayList<>(List.of("caixin", "reuters", "xinhua"));

    /** 新闻源配置列表。 */
    @NotEmpty
    private List<SourceProperties> sources = new ArrayList<>();

    /**
     * 单个新闻源的配置项。
     * 每个来源都要声明名称、类型、地址和是否启用。
     */
    @Getter
    @Setter
    public static class SourceProperties {

        /** 来源名称，用于日志、事件来源展示和可信来源判断。 */
        @NotBlank
        private String name;

        /** 来源类型，决定走哪一种采集器。 */
        @NotNull
        private SourceType type;

        /** 新闻源地址，例如 RSS 链接。 */
        @NotBlank
        private String url;

        /** 是否启用该来源。 */
        private boolean enabled;

    }
}
