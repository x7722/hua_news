package com.huanew.newsbot.service.cleaner;

import com.huanew.newsbot.dto.CleanNewsDto;
import com.huanew.newsbot.dto.CollectedNewsDto;
import com.huanew.newsbot.util.TextNormalizer;
import com.huanew.newsbot.util.UrlNormalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
/**
 * 新闻清洗服务。
 * 负责把采集得到的原始新闻转换成后续规则引擎可以稳定处理的标准对象。
 */
public class NewsCleaner {

    private final TextNormalizer textNormalizer;
    private final UrlNormalizer urlNormalizer;

    /**
     * 对单条原始新闻执行清洗。
     * 这里会同时处理标题、URL、正文、分类和发布时间，确保后续每一步都能依赖稳定字段。
     *
     * @param raw 原始采集结果
     * @return 清洗后的新闻对象
     */
    public CleanNewsDto clean(CollectedNewsDto raw) {
        // 先把标题标准化，去掉噪声词、站点尾缀和格式差异。
        String normalizedTitle = textNormalizer.normalizeTitle(raw.title());
        // 再把 URL 做规范化，尽量把同一篇文章的不同参数链接归一成一个值。
        String normalizedUrl = urlNormalizer.normalize(raw.url());
        // 正文转纯文本，方便后续做模型输入和关键词处理。
        String content = textNormalizer.normalizeContent(raw.content());
        // 分类做非空兜底，避免后面出现 null。
        String category = textNormalizer.safeCategory(raw.category());

        // 返回一份完整的清洗结果，包含标题哈希和 URL 哈希，供去重阶段直接使用。
        return new CleanNewsDto(
                raw.source(),
                raw.title() == null ? normalizedTitle : raw.title().trim(),
                normalizedTitle,
                textNormalizer.sha256(normalizedTitle),
                raw.url() == null ? normalizedUrl : raw.url().trim(),
                textNormalizer.sha256(normalizedUrl),
                content,
                textNormalizer.coalescePublishedAt(raw.publishedAt()),
                category
        );
    }
}
