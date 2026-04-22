package com.huanew.newsbot.service.cluster;

import com.huanew.newsbot.common.NewsItemStatus;
import com.huanew.newsbot.common.PushStatus;
import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.entity.NewsEvent;
import com.huanew.newsbot.entity.NewsEventItem;
import com.huanew.newsbot.entity.NewsItem;
import com.huanew.newsbot.repository.NewsEventItemRepository;
import com.huanew.newsbot.repository.NewsEventRepository;
import com.huanew.newsbot.repository.NewsItemRepository;
import com.huanew.newsbot.util.TextNormalizer;
import com.huanew.newsbot.util.TextSimilarityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 事件聚类测试。
 */
@ExtendWith(MockitoExtension.class)
class NewsClusterServiceTest {

    @Mock
    private NewsEventRepository newsEventRepository;

    @Mock
    private NewsEventItemRepository newsEventItemRepository;

    @Mock
    private NewsItemRepository newsItemRepository;

    private NewsClusterService newsClusterService;

    @BeforeEach
    void setUp() {
        // 初始化带阈值配置的聚类服务，并注入 mock 仓储。
        NewsProperties properties = new NewsProperties();
        properties.setSimilarityThreshold(0.8);
        properties.setClusterWindowHours(6);
        newsClusterService = new NewsClusterService(
                properties,
                newsEventRepository,
                newsEventItemRepository,
                newsItemRepository,
                new TextSimilarityUtils(new TextNormalizer()),
                new TextNormalizer()
        );
    }

    @Test
    void shouldMergeItemIntoExistingEventWhenTitleMatches() {
        // 准备一个已有事件和一条高度相似的新新闻。
        NewsEvent existingEvent = new NewsEvent();
        existingEvent.setEventTitle("全球芯片市场需求回暖");
        existingEvent.setPublishedAtMin(LocalDateTime.of(2026, 4, 21, 8, 0));
        existingEvent.setPublishedAtMax(LocalDateTime.of(2026, 4, 21, 8, 30));
        existingEvent.setSourceCount(1);
        existingEvent.setPushStatus(PushStatus.NEW);

        NewsItem item = new NewsItem();
        item.setSource("reuters");
        item.setTitle("全球芯片市场需求回暖");
        item.setNormalizedTitle("全球芯片市场需求回暖");
        item.setPublishedAt(LocalDateTime.of(2026, 4, 21, 9, 0));
        item.setStatus(NewsItemStatus.READY_FOR_CLUSTERING);

        when(newsEventRepository.findByPublishedAtMaxAfterOrderByPublishedAtMaxDesc(any())).thenReturn(List.of(existingEvent));
        when(newsEventItemRepository.findByEventIdIn(any())).thenReturn(List.of());
        when(newsItemRepository.findByIdIn(any())).thenReturn(List.of());
        when(newsEventRepository.save(any(NewsEvent.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(newsItemRepository.save(any(NewsItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(newsEventRepository.findAllById(any())).thenReturn(List.of(existingEvent));

        List<NewsEvent> events = newsClusterService.cluster(List.of(item));

        // 断言新闻成功归并到原事件，而不是创建出新的事件。
        assertThat(events).hasSize(1);
        ArgumentCaptor<NewsEvent> captor = ArgumentCaptor.forClass(NewsEvent.class);
        verify(newsEventRepository).save(captor.capture());
        assertThat(captor.getValue().getSourceCount()).isEqualTo(1);
        verify(newsEventItemRepository).save(any(NewsEventItem.class));
    }
}
