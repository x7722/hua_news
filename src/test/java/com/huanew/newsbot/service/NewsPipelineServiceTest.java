package com.huanew.newsbot.service;

import com.huanew.newsbot.common.PushStatus;
import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.config.PushProperties;
import com.huanew.newsbot.dto.DigestBatch;
import com.huanew.newsbot.dto.DigestBatchType;
import com.huanew.newsbot.dto.ManualPushResult;
import com.huanew.newsbot.dto.PipelineRunResult;
import com.huanew.newsbot.dto.PushMessage;
import com.huanew.newsbot.entity.NewsEvent;
import com.huanew.newsbot.entity.NewsEventItem;
import com.huanew.newsbot.entity.NewsItem;
import com.huanew.newsbot.repository.NewsEventItemRepository;
import com.huanew.newsbot.repository.NewsEventRepository;
import com.huanew.newsbot.repository.NewsItemRepository;
import com.huanew.newsbot.repository.PushLogRepository;
import com.huanew.newsbot.service.cleaner.NewsCleaner;
import com.huanew.newsbot.service.cluster.NewsClusterService;
import com.huanew.newsbot.service.collector.NewsCollectionService;
import com.huanew.newsbot.service.dedup.NewsDedupService;
import com.huanew.newsbot.service.digest.DigestService;
import com.huanew.newsbot.service.llm.EventAnalysisService;
import com.huanew.newsbot.service.push.PushClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 新闻主编排服务测试。
 * 重点验证失败事件补推、批次级失败处理和手动推送当前数据库事件这三条关键链路。
 */
@ExtendWith(MockitoExtension.class)
class NewsPipelineServiceTest {

    @Mock
    private NewsCollectionService newsCollectionService;

    @Mock
    private NewsCleaner newsCleaner;

    @Mock
    private NewsDedupService newsDedupService;

    @Mock
    private NewsClusterService newsClusterService;

    @Mock
    private EventAnalysisService eventAnalysisService;

    @Mock
    private NewsEventRepository newsEventRepository;

    @Mock
    private NewsEventItemRepository newsEventItemRepository;

    @Mock
    private NewsItemRepository newsItemRepository;

    @Mock
    private DigestService digestService;

    @Mock
    private PushClient pushClient;

    @Mock
    private PushLogRepository pushLogRepository;

    private NewsPipelineService newsPipelineService;

    @BeforeEach
    void setUp() {
        NewsProperties newsProperties = new NewsProperties();
        newsProperties.setMaxPerPush(5);
        newsProperties.setMinImportanceToPush(3);
        newsProperties.setDedupLookbackHours(24);
        newsProperties.setTrustedSources(List.of("caixin", "reuters"));

        PushProperties pushProperties = new PushProperties();
        pushProperties.setType("wecom");

        newsPipelineService = new NewsPipelineService(
                newsProperties,
                pushProperties,
                newsCollectionService,
                newsCleaner,
                newsDedupService,
                newsClusterService,
                eventAnalysisService,
                newsEventRepository,
                newsEventItemRepository,
                newsItemRepository,
                digestService,
                pushClient,
                pushLogRepository
        );
    }

    @Test
    void shouldRetryFailedEventOnRerunEvenWithoutNewItems() {
        NewsEvent failedEvent = buildEvent(1L, "芯片产业链订单回暖", PushStatus.FAILED, 4, 1);

        when(newsCollectionService.collectAll()).thenReturn(List.of());
        when(newsDedupService.persistAndFilterNewItems(any())).thenReturn(List.of());
        when(newsClusterService.cluster(any())).thenReturn(List.of());
        when(newsEventRepository.findByPublishedAtMaxAfterOrderByPublishedAtMaxDesc(any())).thenReturn(List.of(failedEvent));
        when(newsEventItemRepository.findByEventIdIn(any())).thenReturn(List.of(buildLink(1L, 11L)));
        when(newsItemRepository.findByIdIn(any())).thenReturn(List.of(buildItem(11L, "caixin")));
        when(newsEventRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(newsEventRepository.save(any(NewsEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(pushLogRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(digestService.buildMarkdownBatches(any())).thenReturn(List.of(
                batch(DigestBatchType.OVERVIEW, 1, 3, List.of(1L)),
                batch(DigestBatchType.DETAIL, 2, 3, List.of(1L)),
                batch(DigestBatchType.OBSERVATION, 3, 3, List.of(1L))
        ));
        doNothing().when(pushClient).push(any(PushMessage.class));

        PipelineRunResult result = newsPipelineService.runHourlyDigest();

        assertThat(result.pushCandidateCount()).isEqualTo(1);
        assertThat(result.pushedCount()).isEqualTo(1);
        assertThat(failedEvent.getPushStatus()).isEqualTo(PushStatus.PUSHED);
        verify(pushClient, org.mockito.Mockito.times(3)).push(any(PushMessage.class));
    }

    @Test
    void shouldPushCurrentDatabaseEventsUsingRequestedLimit() {
        NewsEvent event1 = buildEvent(1L, "事件一", PushStatus.NEW, 5, 1);
        NewsEvent event2 = buildEvent(2L, "事件二", PushStatus.FAILED, 4, 1);
        NewsEvent event3 = buildEvent(3L, "事件三", PushStatus.NEW, 3, 1);

        when(newsEventRepository.findByPublishedAtMaxAfterOrderByPublishedAtMaxDesc(any())).thenReturn(List.of(event1, event2, event3));
        when(newsEventItemRepository.findByEventIdIn(any())).thenReturn(List.of(
                buildLink(1L, 11L),
                buildLink(2L, 12L),
                buildLink(3L, 13L)
        ));
        when(newsItemRepository.findByIdIn(any())).thenReturn(List.of(
                buildItem(11L, "caixin"),
                buildItem(12L, "caixin"),
                buildItem(13L, "caixin")
        ));
        when(newsEventRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(newsEventRepository.save(any(NewsEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(pushLogRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(digestService.buildMarkdownBatches(any())).thenReturn(List.of(
                batch(DigestBatchType.OVERVIEW, 1, 3, List.of(1L, 2L)),
                batch(DigestBatchType.DETAIL, 2, 3, List.of(1L, 2L)),
                batch(DigestBatchType.OBSERVATION, 3, 3, List.of(1L, 2L))
        ));
        doNothing().when(pushClient).push(any(PushMessage.class));

        ManualPushResult result = newsPipelineService.pushCurrentNews(2);

        assertThat(result.requestedCount()).isEqualTo(2);
        assertThat(result.candidateCount()).isEqualTo(2);
        assertThat(result.pushedCount()).isEqualTo(2);

        ArgumentCaptor<List<NewsEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(digestService).buildMarkdownBatches(captor.capture());
        assertThat(captor.getValue()).hasSize(2);
    }

    @Test
    void shouldMarkOnlyFailedDetailBatchWhenOneBatchFails() {
        NewsEvent event1 = buildEvent(1L, "事件一", PushStatus.NEW, 5, 1);
        NewsEvent event2 = buildEvent(2L, "事件二", PushStatus.NEW, 4, 1);

        when(newsCollectionService.collectAll()).thenReturn(List.of());
        when(newsDedupService.persistAndFilterNewItems(any())).thenReturn(List.of());
        when(newsClusterService.cluster(any())).thenReturn(List.of());
        when(newsEventRepository.findByPublishedAtMaxAfterOrderByPublishedAtMaxDesc(any())).thenReturn(List.of(event1, event2));
        when(newsEventItemRepository.findByEventIdIn(any())).thenReturn(List.of(
                buildLink(1L, 11L),
                buildLink(2L, 12L)
        ));
        when(newsItemRepository.findByIdIn(any())).thenReturn(List.of(
                buildItem(11L, "caixin"),
                buildItem(12L, "caixin")
        ));
        when(newsEventRepository.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(newsEventRepository.save(any(NewsEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(pushLogRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(digestService.buildMarkdownBatches(any())).thenReturn(List.of(
                batch(DigestBatchType.OVERVIEW, 1, 4, List.of(1L, 2L)),
                batch(DigestBatchType.DETAIL, 2, 4, List.of(1L)),
                batch(DigestBatchType.DETAIL, 3, 4, List.of(2L)),
                batch(DigestBatchType.OBSERVATION, 4, 4, List.of(1L, 2L))
        ));

        doNothing()
                .doNothing()
                .doThrow(new IllegalStateException("detail batch failed"))
                .doNothing()
                .when(pushClient).push(any(PushMessage.class));

        PipelineRunResult result = newsPipelineService.runHourlyDigest();

        assertThat(result.pushCandidateCount()).isEqualTo(2);
        assertThat(result.pushedCount()).isEqualTo(1);
        assertThat(event1.getPushStatus()).isEqualTo(PushStatus.PUSHED);
        assertThat(event2.getPushStatus()).isEqualTo(PushStatus.FAILED);
    }

    private DigestBatch batch(DigestBatchType type, int index, int total, List<Long> eventIds) {
        return new DigestBatch(type, index, total, "#" + type.name(), eventIds);
    }

    private NewsEvent buildEvent(Long id, String title, PushStatus pushStatus, int importance, int sourceCount) {
        NewsEvent event = new NewsEvent();
        ReflectionTestUtils.setField(event, "id", id);
        event.setEventTitle(title);
        event.setEventSummary(title + " 摘要");
        event.setEventImpact(title + " 看点");
        event.setImportanceScore(importance);
        event.setSourceCount(sourceCount);
        event.setPushStatus(pushStatus);
        event.setPublishedAtMax(LocalDateTime.now().minusMinutes(id));
        return event;
    }

    private NewsEventItem buildLink(Long eventId, Long newsItemId) {
        NewsEventItem link = new NewsEventItem();
        link.setEventId(eventId);
        link.setNewsItemId(newsItemId);
        return link;
    }

    private NewsItem buildItem(Long id, String source) {
        NewsItem item = new NewsItem();
        ReflectionTestUtils.setField(item, "id", id);
        item.setSource(source);
        item.setUrl("https://example.com/" + id);
        return item;
    }
}
