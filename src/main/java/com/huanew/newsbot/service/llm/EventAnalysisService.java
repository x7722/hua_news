package com.huanew.newsbot.service.llm;

import com.huanew.newsbot.dto.EventLlmRequest;
import com.huanew.newsbot.dto.EventLlmResponse;
import com.huanew.newsbot.entity.NewsEvent;
import com.huanew.newsbot.entity.NewsEventItem;
import com.huanew.newsbot.entity.NewsItem;
import com.huanew.newsbot.repository.NewsEventItemRepository;
import com.huanew.newsbot.repository.NewsItemRepository;
import com.huanew.newsbot.util.TextNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
/**
 * 事件分析服务。
 * 负责把一个已经聚类完成的事件送进本地模型，得到摘要、关键词、分类和重要性评分。
 * 如果模型不可用，则自动退回规则兜底，保证主链路不中断。
 */
public class EventAnalysisService {

    private final LlmClient llmClient;
    private final NewsEventItemRepository newsEventItemRepository;
    private final NewsItemRepository newsItemRepository;
    private final TextNormalizer textNormalizer;

    @Transactional(readOnly = true)
    public void enrichEvents(Collection<NewsEvent> events) {
        if (events.isEmpty()) {
            return;
        }
        Map<Long, List<NewsItem>> itemsByEventId = loadItems(events);
        for (NewsEvent event : events) {
            List<NewsItem> items = itemsByEventId.getOrDefault(event.getId(), List.of());
            EventLlmResponse response = analyzeWithFallback(event, items);
            event.setEventSummary(response.summary());
            event.setEventImpact(response.impact());
            event.setCategory(response.category().isBlank() ? event.getCategory() : response.category());
            event.setTags(String.join(",", response.keywords()));
            event.setImportanceScore(response.importance());
        }
    }

    private EventLlmResponse analyzeWithFallback(NewsEvent event, List<NewsItem> items) {
        EventLlmRequest request = new EventLlmRequest(
                event.getEventTitle(),
                items.stream().map(NewsItem::getSource).distinct().toList(),
                items.stream().map(NewsItem::getTitle).limit(5).toList(),
                items.stream()
                        .map(item -> item.getContent() == null ? "" : item.getContent())
                        .filter(text -> !text.isBlank())
                        .map(text -> text.length() > 180 ? text.substring(0, 180) : text)
                        .limit(5)
                        .toList()
        );

        try {
            return llmClient.analyzeEvent(request);
        } catch (Exception ex) {
            log.warn("事件 {} 调用本地模型失败，改用规则兜底生成摘要。", event.getId(), ex);
            List<String> keywords = textNormalizer.topKeywords(event.getEventTitle(), 5);
            int importance = Math.min(5, Math.max(2, items.stream().map(NewsItem::getSource).collect(Collectors.toSet()).size() + 1));
            return new EventLlmResponse(
                    event.getEventTitle(),
                    buildFallbackImpact(items, importance),
                    keywords,
                    event.getCategory() == null ? "未分类" : event.getCategory(),
                    importance
            );
        }
    }

    private Map<Long, List<NewsItem>> loadItems(Collection<NewsEvent> events) {
        List<Long> eventIds = events.stream().map(NewsEvent::getId).toList();
        List<NewsEventItem> links = newsEventItemRepository.findByEventIdIn(eventIds);
        List<Long> itemIds = links.stream().map(NewsEventItem::getNewsItemId).toList();
        Map<Long, NewsItem> itemsById = newsItemRepository.findByIdIn(itemIds).stream()
                .collect(Collectors.toMap(NewsItem::getId, item -> item));
        return links.stream()
                .collect(Collectors.groupingBy(
                        NewsEventItem::getEventId,
                        Collectors.mapping(link -> itemsById.get(link.getNewsItemId()), Collectors.filtering(item -> item != null, Collectors.toList()))
                ));
    }

    private String buildFallbackImpact(List<NewsItem> items, int importance) {
        int distinctSourceCount = (int) items.stream().map(NewsItem::getSource).distinct().count();
        if (importance >= 4) {
            return "该事件重要性较高，短期内值得持续关注后续进展和更多来源确认。";
        }
        if (distinctSourceCount <= 1) {
            return "当前主要来自单一来源，具备跟踪价值，但关键结论仍需更多信源交叉验证。";
        }
        return "该事件已形成一定关注度，建议结合后续更新判断其对相关行业或主题的持续影响。";
    }
}
