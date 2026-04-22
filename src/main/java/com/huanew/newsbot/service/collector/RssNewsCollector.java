package com.huanew.newsbot.service.collector;

import com.huanew.newsbot.common.SourceType;
import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.dto.CollectedNewsDto;
import com.huanew.newsbot.util.TextNormalizer;
import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URL;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
/**
 * RSS 新闻采集器。
 * 负责把 RSS/Atom 订阅流解析为系统内部统一的原始新闻对象。
 */
public class RssNewsCollector implements NewsCollector {

    private final TextNormalizer textNormalizer;

    @Override
    public boolean supports(SourceType sourceType) {
        return SourceType.RSS == sourceType;
    }

    @Override
    public List<CollectedNewsDto> collect(NewsProperties.SourceProperties source) {
        List<CollectedNewsDto> results = new ArrayList<>();
        // 直接打开 RSS 地址并交给 Rome 解析，避免自己手写 XML 解析逻辑。
        try (XmlReader reader = new XmlReader(new URL(source.getUrl()))) {
            SyndFeed feed = new SyndFeedInput().build(reader);
            for (SyndEntry entry : feed.getEntries()) {
                // 把第三方 RSS 实体统一转成系统内部 DTO，方便后续清洗和入库。
                results.add(new CollectedNewsDto(
                        source.getName(),
                        entry.getTitle(),
                        entry.getLink(),
                        extractContent(entry),
                        toLocalDateTime(entry),
                        feed.getTitle()
                ));
            }
        } catch (Exception ex) {
            log.error("RSS 采集失败，来源：{}，地址：{}。", source.getName(), source.getUrl(), ex);
        }
        return results;
    }

    /**
     * 优先从 description 提取内容，如果没有 description，再回退到 contents 列表。
     *
     * @param entry 单条 RSS 记录
     * @return 规范化后的正文或摘要
     */
    private String extractContent(SyndEntry entry) {
        if (entry.getDescription() != null) {
            return textNormalizer.normalizeContent(entry.getDescription().getValue());
        }
        if (entry.getContents() != null && !entry.getContents().isEmpty()) {
            SyndContent content = entry.getContents().get(0);
            return textNormalizer.normalizeContent(content.getValue());
        }
        return "";
    }

    /**
     * 把 RSS 中的发布时间统一转换为本地时间。
     * 如果发布字段缺失，则回退到更新时间；再没有就用当前时间兜底。
     *
     * @param entry 单条 RSS 记录
     * @return 非空的本地时间
     */
    private LocalDateTime toLocalDateTime(SyndEntry entry) {
        if (entry.getPublishedDate() != null) {
            return LocalDateTime.ofInstant(entry.getPublishedDate().toInstant(), ZoneId.systemDefault());
        }
        if (entry.getUpdatedDate() != null) {
            return LocalDateTime.ofInstant(entry.getUpdatedDate().toInstant(), ZoneId.systemDefault());
        }
        return LocalDateTime.now();
    }
}
