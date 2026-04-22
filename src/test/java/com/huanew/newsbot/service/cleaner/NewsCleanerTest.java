package com.huanew.newsbot.service.cleaner;

import com.huanew.newsbot.dto.CleanNewsDto;
import com.huanew.newsbot.dto.CollectedNewsDto;
import com.huanew.newsbot.util.TextNormalizer;
import com.huanew.newsbot.util.UrlNormalizer;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 新闻清洗测试。
 */
class NewsCleanerTest {

    private final NewsCleaner newsCleaner = new NewsCleaner(new TextNormalizer(), new UrlNormalizer());

    @Test
    void shouldNormalizeTitleUrlAndContent() {
        // 准备一条带有噪声标题、追踪参数和 HTML 内容的原始新闻。
        CollectedNewsDto raw = new CollectedNewsDto(
                "caixin",
                "【快讯】全球市场回暖 - 财新网",
                "https://example.com/news?id=1&utm_source=test",
                "<p> 这是一段 <b>正文</b> 内容 </p>",
                LocalDateTime.of(2026, 4, 21, 10, 0),
                ""
        );

        CleanNewsDto clean = newsCleaner.clean(raw);

        // 校验标题、正文、分类等清洗结果是否符合预期。
        assertThat(clean.normalizedTitle()).isEqualTo("全球市场回暖");
        assertThat(clean.url()).isEqualTo("https://example.com/news?id=1&utm_source=test");
        assertThat(clean.normalizedUrlHash()).isNotBlank();
        assertThat(clean.content()).isEqualTo("这是一段 正文 内容");
        assertThat(clean.category()).isEqualTo("未分类");
    }
}
