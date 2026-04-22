package com.huanew.newsbot.service.digest;

import com.huanew.newsbot.common.PushStatus;
import com.huanew.newsbot.config.PushProperties;
import com.huanew.newsbot.dto.DigestBatch;
import com.huanew.newsbot.dto.DigestBatchType;
import com.huanew.newsbot.dto.DigestObservationResponse;
import com.huanew.newsbot.entity.NewsEvent;
import com.huanew.newsbot.entity.NewsEventItem;
import com.huanew.newsbot.entity.NewsItem;
import com.huanew.newsbot.repository.NewsEventItemRepository;
import com.huanew.newsbot.repository.NewsItemRepository;
import com.huanew.newsbot.service.llm.LlmClient;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 简报生成测试。
 */
class DigestServiceTest {

    @Test
    void shouldBuildStructuredMarkdownBatchesInTimeOrder() {
        NewsEventItemRepository eventItemRepository = mock(NewsEventItemRepository.class);
        NewsItemRepository newsItemRepository = mock(NewsItemRepository.class);
        LlmClient llmClient = mock(LlmClient.class);
        PushProperties pushProperties = new PushProperties();
        DigestService digestService = new DigestService(pushProperties, llmClient, eventItemRepository, newsItemRepository);

        NewsEvent latest = buildEvent(1L, "全球芯片市场需求回暖", 5, LocalDateTime.of(2026, 4, 21, 10, 5));
        NewsEvent older = buildEvent(2L, "海外云厂商扩大资本开支", 3, LocalDateTime.of(2026, 4, 21, 9, 30));

        when(eventItemRepository.findByEventIdIn(any())).thenReturn(List.of(
                buildLink(1L, 11L),
                buildLink(2L, 12L)
        ));
        when(newsItemRepository.findByIdIn(any())).thenReturn(List.of(
                buildItem(11L, "caixin", "https://example.com/1"),
                buildItem(12L, "reuters", "https://example.com/2")
        ));
        when(llmClient.summarizeDigest(any())).thenReturn(new DigestObservationResponse(
                List.of("科技主题持续升温"),
                List.of("全球芯片市场需求回暖：关注订单兑现"),
                List.of("海外云厂商扩大资本开支：需要更多财报验证"),
                List.of("芯片、云计算")
        ));

        List<DigestBatch> batches = digestService.buildMarkdownBatches(List.of(older, latest));

        assertThat(batches).hasSize(3);
        assertThat(batches.get(0).batchType()).isEqualTo(DigestBatchType.OVERVIEW);
        assertThat(batches.get(1).batchType()).isEqualTo(DigestBatchType.DETAIL);
        assertThat(batches.get(2).batchType()).isEqualTo(DigestBatchType.OBSERVATION);
        assertThat(batches.get(1).markdownContent()).contains("### 1. 🔥全球芯片市场需求回暖");
        assertThat(batches.get(1).markdownContent()).contains("### 2. 海外云厂商扩大资本开支");
        assertThat(batches.get(1).markdownContent().indexOf("全球芯片市场需求回暖"))
                .isLessThan(batches.get(1).markdownContent().indexOf("海外云厂商扩大资本开支"));
    }

    @Test
    void shouldSplitDetailBatchesWhenContentIsTooLong() {
        NewsEventItemRepository eventItemRepository = mock(NewsEventItemRepository.class);
        NewsItemRepository newsItemRepository = mock(NewsItemRepository.class);
        LlmClient llmClient = mock(LlmClient.class);
        PushProperties pushProperties = new PushProperties();
        pushProperties.setMaxMarkdownChars(650);
        DigestService digestService = new DigestService(pushProperties, llmClient, eventItemRepository, newsItemRepository);

        List<NewsEvent> events = List.of(
                buildLongEvent(1L, LocalDateTime.of(2026, 4, 21, 10, 10)),
                buildLongEvent(2L, LocalDateTime.of(2026, 4, 21, 10, 9)),
                buildLongEvent(3L, LocalDateTime.of(2026, 4, 21, 10, 8))
        );

        when(eventItemRepository.findByEventIdIn(any())).thenReturn(List.of(
                buildLink(1L, 11L),
                buildLink(2L, 12L),
                buildLink(3L, 13L)
        ));
        when(newsItemRepository.findByIdIn(any())).thenReturn(List.of(
                buildItem(11L, "caixin", "https://example.com/1"),
                buildItem(12L, "reuters", "https://example.com/2"),
                buildItem(13L, "xinhua", "https://example.com/3")
        ));
        when(llmClient.summarizeDigest(any())).thenReturn(DigestObservationResponse.empty());

        List<DigestBatch> batches = digestService.buildMarkdownBatches(events);

        long detailBatchCount = batches.stream().filter(batch -> batch.batchType() == DigestBatchType.DETAIL).count();
        assertThat(detailBatchCount).isGreaterThan(1);
        assertThat(batches).allSatisfy(batch -> assertThat(batch.markdownContent().length()).isLessThanOrEqualTo(650));
        assertThat(batches.stream()
                .filter(batch -> batch.batchType() == DigestBatchType.DETAIL)
                .findFirst()
                .orElseThrow()
                .markdownContent())
                .contains("**摘要：**")
                .contains("**看点：**");
    }

    private NewsEvent buildEvent(Long id, String title, int importance, LocalDateTime publishedAt) {
        NewsEvent event = new NewsEvent();
        ReflectionTestUtils.setField(event, "id", id);
        event.setEventTitle(title);
        event.setEventSummary(title + " 摘要");
        event.setEventImpact(title + " 看点");
        event.setCategory("科技");
        event.setTags("芯片,产业");
        event.setPushStatus(PushStatus.NEW);
        event.setImportanceScore(importance);
        event.setSourceCount(2);
        event.setPublishedAtMax(publishedAt);
        return event;
    }

    private NewsEvent buildLongEvent(Long id, LocalDateTime publishedAt) {
        NewsEvent event = buildEvent(
                id,
                "超长标题".repeat(10) + id,
                4,
                publishedAt
        );
        event.setEventSummary("摘要内容".repeat(40));
        event.setEventImpact("看点内容".repeat(30));
        return event;
    }

    private NewsEventItem buildLink(Long eventId, Long newsItemId) {
        NewsEventItem link = new NewsEventItem();
        link.setEventId(eventId);
        link.setNewsItemId(newsItemId);
        return link;
    }

    private NewsItem buildItem(Long id, String source, String url) {
        NewsItem item = new NewsItem();
        ReflectionTestUtils.setField(item, "id", id);
        item.setSource(source);
        item.setUrl(url);
        return item;
    }
}
