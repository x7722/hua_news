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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
/**
 * 事件聚类服务。
 * 目标是把多篇相似新闻归并为“同一个事件”，后续只针对事件做模型分析和推送。
 */
public class NewsClusterService {

    private final NewsProperties newsProperties;
    private final NewsEventRepository newsEventRepository;
    private final NewsEventItemRepository newsEventItemRepository;
    private final NewsItemRepository newsItemRepository;
    private final TextSimilarityUtils textSimilarityUtils;
    private final TextNormalizer textNormalizer;

    @Transactional
    public List<NewsEvent> cluster(List<NewsItem> newItems) {
        if (newItems.isEmpty()) {
            return List.of();
        }

        // 只取时间窗口内的近期事件参与匹配，避免拿很久之前的旧事件来误归并。
        LocalDateTime cutoff = LocalDateTime.now().minusHours(newsProperties.getClusterWindowHours());
        List<NewsEvent> candidateEvents = new ArrayList<>(newsEventRepository.findByPublishedAtMaxAfterOrderByPublishedAtMaxDesc(cutoff));
        // 预先把候选事件对应的来源集合加载出来，后面更新 sourceCount 时可以直接复用。
        Map<Long, Set<String>> eventSources = loadEventSources(candidateEvents);
        // 用有序集合记录被改动过的事件，保证一个事件即使被多条新闻命中也只返回一次。
        Set<Long> impactedEventIds = new LinkedHashSet<>();

        for (NewsItem item : newItems) {
            // 先在已有候选事件里寻找最合适的归属。
            NewsEvent targetEvent = findBestEvent(candidateEvents, item);
            if (targetEvent == null) {
                // 如果没有找到合适事件，就基于当前新闻新建一个事件。
                targetEvent = createEvent(item);
                targetEvent = newsEventRepository.save(targetEvent);
                candidateEvents.add(targetEvent);
                eventSources.put(targetEvent.getId(), new HashSet<>());
            }

            // 建立“事件 - 新闻”的关系记录，保留溯源能力。
            NewsEventItem link = new NewsEventItem();
            link.setEventId(targetEvent.getId());
            link.setNewsItemId(item.getId());
            newsEventItemRepository.save(link);

            impactedEventIds.add(targetEvent.getId());
            // 更新来源集合和事件摘要字段，使事件信息始终反映最新聚类结果。
            eventSources.computeIfAbsent(targetEvent.getId(), ignored -> new HashSet<>()).add(item.getSource());
            targetEvent.setEventTitle(choosePreferredTitle(targetEvent.getEventTitle(), item.getTitle()));
            targetEvent.setPublishedAtMin(minTime(targetEvent.getPublishedAtMin(), item.getPublishedAt()));
            targetEvent.setPublishedAtMax(maxTime(targetEvent.getPublishedAtMax(), item.getPublishedAt()));
            targetEvent.setSourceCount(eventSources.get(targetEvent.getId()).size());
            targetEvent.setPushStatus(PushStatus.NEW);
            newsEventRepository.save(targetEvent);

            // 新闻一旦成功归并进事件，就把状态改成已聚类。
            item.setStatus(NewsItemStatus.CLUSTERED);
            newsItemRepository.save(item);
        }

        // 最后按事件最新时间倒序返回，方便后续直接做模型分析和推送排序。
        return newsEventRepository.findAllById(impactedEventIds).stream()
                .sorted(Comparator.comparing(NewsEvent::getPublishedAtMax, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /**
     * 预加载事件的来源集合。
     *
     * @param candidateEvents 候选事件列表
     * @return eventId -> 来源集合
     */
    private Map<Long, Set<String>> loadEventSources(List<NewsEvent> candidateEvents) {
        Map<Long, Set<String>> eventSources = new HashMap<>();
        if (candidateEvents.isEmpty()) {
            return eventSources;
        }
        List<Long> eventIds = candidateEvents.stream().map(NewsEvent::getId).toList();
        List<NewsEventItem> links = newsEventItemRepository.findByEventIdIn(eventIds);
        List<Long> itemIds = links.stream().map(NewsEventItem::getNewsItemId).toList();
        Map<Long, NewsItem> itemsById = newsItemRepository.findByIdIn(itemIds).stream()
                .collect(HashMap::new, (map, item) -> map.put(item.getId(), item), HashMap::putAll);

        for (NewsEventItem link : links) {
            NewsItem item = itemsById.get(link.getNewsItemId());
            if (item != null) {
                eventSources.computeIfAbsent(link.getEventId(), ignored -> new HashSet<>()).add(item.getSource());
            }
        }
        return eventSources;
    }

    /**
     * 为一条新闻在候选事件中寻找最佳归属。
     * 只有同时满足时间窗口和标题相似度条件的事件才会被接受。
     *
     * @param candidateEvents 候选事件列表
     * @param item            待归并新闻
     * @return 最佳事件；如果没有合适结果则返回 null
     */
    private NewsEvent findBestEvent(List<NewsEvent> candidateEvents, NewsItem item) {
        double bestScore = 0;
        NewsEvent best = null;
        for (NewsEvent event : candidateEvents) {
            // 先做时间窗口过滤，避免“隔了很多天的旧事件”误命中。
            if (!withinWindow(event, item.getPublishedAt())) {
                continue;
            }
            // 组合使用标题混合相似度和关键词重合度来判断事件是否相同。
            double titleSimilarity = textSimilarityUtils.hybridSimilarity(event.getEventTitle(), item.getNormalizedTitle());
            double keywordOverlap = textSimilarityUtils.jaccardSimilarity(event.getEventTitle(), item.getNormalizedTitle());
            double score = Math.max(titleSimilarity, keywordOverlap);
            if ((score >= newsProperties.getSimilarityThreshold() || keywordOverlap >= 0.5) && score > bestScore) {
                bestScore = score;
                best = event;
            }
        }
        return best;
    }

    /**
     * 判断新闻发布时间是否落在事件的聚类窗口中。
     *
     * @param event       候选事件
     * @param publishedAt 新闻发布时间
     * @return 在窗口内返回 true
     */
    private boolean withinWindow(NewsEvent event, LocalDateTime publishedAt) {
        if (event.getPublishedAtMax() == null || publishedAt == null) {
            return true;
        }
        return !publishedAt.isBefore(event.getPublishedAtMax().minusHours(newsProperties.getClusterWindowHours()))
                && !publishedAt.isAfter(event.getPublishedAtMax().plusHours(newsProperties.getClusterWindowHours()));
    }

    /**
     * 基于一条新闻初始化一个新事件。
     *
     * @param item 触发建事件的新闻
     * @return 初始事件对象
     */
    private NewsEvent createEvent(NewsItem item) {
        NewsEvent event = new NewsEvent();
        event.setEventTitle(item.getTitle());
        event.setEventSummary(item.getTitle());
        event.setCategory(item.getCategory());
        event.setTags(String.join(",", textNormalizer.topKeywords(item.getNormalizedTitle(), 5)));
        event.setImportanceScore(1);
        event.setSourceCount(1);
        event.setPublishedAtMin(item.getPublishedAt());
        event.setPublishedAtMax(item.getPublishedAt());
        event.setPushStatus(PushStatus.NEW);
        return event;
    }

    /**
     * 在两个标题中选择更适合作为事件标题的那个。
     * 当前策略比较简单：优先选择更长、信息量更足的标题。
     *
     * @param existingTitle  当前事件标题
     * @param candidateTitle 新候选标题
     * @return 更适合作为事件标题的文本
     */
    private String choosePreferredTitle(String existingTitle, String candidateTitle) {
        if (candidateTitle == null || candidateTitle.isBlank()) {
            return existingTitle;
        }
        if (existingTitle == null || existingTitle.isBlank()) {
            return candidateTitle;
        }
        return candidateTitle.length() > existingTitle.length() ? candidateTitle : existingTitle;
    }

    /**
     * 取两个时间中的较早值。
     */
    private LocalDateTime minTime(LocalDateTime left, LocalDateTime right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isBefore(right) ? left : right;
    }

    /**
     * 取两个时间中的较晚值。
     */
    private LocalDateTime maxTime(LocalDateTime left, LocalDateTime right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return left.isAfter(right) ? left : right;
    }
}
