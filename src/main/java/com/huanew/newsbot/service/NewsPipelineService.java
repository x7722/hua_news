package com.huanew.newsbot.service;

import com.huanew.newsbot.common.PushStatus;
import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.config.PushProperties;
import com.huanew.newsbot.dto.CleanNewsDto;
import com.huanew.newsbot.dto.CollectedNewsDto;
import com.huanew.newsbot.dto.DigestBatch;
import com.huanew.newsbot.dto.DigestBatchType;
import com.huanew.newsbot.dto.ManualPushResult;
import com.huanew.newsbot.dto.PipelineRunResult;
import com.huanew.newsbot.dto.PushMessage;
import com.huanew.newsbot.dto.PushMessageType;
import com.huanew.newsbot.entity.NewsEvent;
import com.huanew.newsbot.entity.NewsEventItem;
import com.huanew.newsbot.entity.NewsItem;
import com.huanew.newsbot.entity.PushLog;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
/**
 * 新闻处理总编排服务。
 * 这是一条完整的业务流水线入口，负责把“采集 -> 清洗 -> 去重 -> 聚类 -> 模型分析 -> 简报生成 -> 推送”串起来。
 */
public class NewsPipelineService {

    private final NewsProperties newsProperties;
    private final PushProperties pushProperties;
    private final NewsCollectionService newsCollectionService;
    private final NewsCleaner newsCleaner;
    private final NewsDedupService newsDedupService;
    private final NewsClusterService newsClusterService;
    private final EventAnalysisService eventAnalysisService;
    private final NewsEventRepository newsEventRepository;
    private final NewsEventItemRepository newsEventItemRepository;
    private final NewsItemRepository newsItemRepository;
    private final DigestService digestService;
    private final PushClient pushClient;
    private final PushLogRepository pushLogRepository;

    @Transactional
    /**
     * 定时任务主入口。
     * 这一层只负责编排整条业务流水线，不关心模板细节，也不关心具体渠道协议。
     * 这样后续无论是换新闻源、换 LLM，还是换推送渠道，主流程都能保持稳定。
     */
    public PipelineRunResult runHourlyDigest() {
        List<CollectedNewsDto> rawItems = newsCollectionService.collectAll();
        List<CleanNewsDto> cleanItems = rawItems.stream().map(newsCleaner::clean).toList();
        List<NewsItem> uniqueItems = newsDedupService.persistAndFilterNewItems(cleanItems);
        int duplicateCount = cleanItems.size() - uniqueItems.size();
        List<NewsEvent> impactedEvents = newsClusterService.cluster(uniqueItems);
        eventAnalysisService.enrichEvents(impactedEvents);
        newsEventRepository.saveAll(impactedEvents);

        List<NewsEvent> candidates = selectPushCandidates(
                mergeEvents(impactedEvents, loadRetryableEvents()),
                newsProperties.getMaxPerPush()
        );
        int pushedCount = pushCandidates(candidates);

        String message = "本轮任务执行完成：采集到 %d 条新闻，进入推送候选的事件有 %d 条，成功推送 %d 条。"
                .formatted(rawItems.size(), candidates.size(), pushedCount);
        log.info(message);
        return new PipelineRunResult(
                rawItems.size(),
                cleanItems.size(),
                duplicateCount,
                impactedEvents.size(),
                candidates.size(),
                pushedCount,
                message
        );
    }

    /**
     * 手动补推入口。
     * 和定时任务不同，这里不会重新采集新闻，而是直接从数据库里找“当前仍允许重试”的事件。
     */
    public ManualPushResult pushCurrentNews(int limit) {
        int normalizedLimit = normalizeManualPushLimit(limit);
        List<NewsEvent> candidates = selectPushCandidates(loadRetryableEvents(), normalizedLimit);
        int pushedCount = pushCandidates(candidates);
        String message = candidates.isEmpty()
                ? "当前数据库中没有可推送的新闻事件。"
                : "本次从数据库中选出 %d 条新闻事件准备推送，实际成功推送 %d 条。".formatted(candidates.size(), pushedCount);
        log.info(message);
        return new ManualPushResult(normalizedLimit, candidates.size(), pushedCount, message);
    }

    /**
     * 推送候选筛选器。
     * 这里同时做“是否允许重试”“重要性门槛”“多来源或可信来源”“排序与限流”四层过滤，
     * 目的是尽量把真正值得推送、且可信度足够的事件排到前面。
     */
    private List<NewsEvent> selectPushCandidates(List<NewsEvent> candidatePool, int limit) {
        Set<String> trustedSources = newsProperties.getTrustedSources().stream()
                .map(String::toLowerCase)
                .collect(Collectors.toSet());
        Map<Long, Set<String>> eventSources = loadEventSources(candidatePool);
        return candidatePool.stream()
                .filter(this::isRetryablePushStatus)
                .filter(event -> event.getImportanceScore() != null && event.getImportanceScore() >= newsProperties.getMinImportanceToPush())
                .filter(event -> event.getSourceCount() >= 2 || hasTrustedSource(eventSources.get(event.getId()), trustedSources))
                .sorted(Comparator.comparing(NewsEvent::getPublishedAtMax, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(NewsEvent::getImportanceScore, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(limit)
                .toList();
    }

    /**
     * 核心推送逻辑，按批次逐条发送。
     * 这里和旧实现最大的不同是：
     * 1. 不再把整轮新闻拼成一条消息；
     * 2. 失败时不回滚整轮，而是只让失败的明细批次保持 FAILED；
     * 3. 总览和观察只记录日志，不参与事件状态判定。
     * 这样下一轮就能只补失败的那一批明细，避免成功部分重复轰炸群消息。
     */
    private int pushCandidates(List<NewsEvent> candidates) {
        if (candidates.isEmpty()) {
            return 0;
        }

        candidates.forEach(candidate -> candidate.setPushStatus(PushStatus.READY));
        newsEventRepository.saveAll(candidates);

        Map<Long, NewsEvent> eventsById = candidates.stream()
                .collect(Collectors.toMap(NewsEvent::getId, event -> event));
        List<DigestBatch> batches = digestService.buildMarkdownBatches(candidates);
        int pushedCount = 0;

        for (DigestBatch batch : batches) {
            PushMessage pushMessage = new PushMessage(
                    pushProperties.getType(),
                    resolveBatchTitle(batch),
                    PushMessageType.MARKDOWN,
                    batch.markdownContent()
            );

            try {
                pushClient.push(pushMessage);
                logBatch(batch, "推送成功", batch.markdownContent());
                if (batch.batchType() == DigestBatchType.DETAIL) {
                    pushedCount += markBatchEvents(batch, eventsById, PushStatus.PUSHED);
                }
            } catch (Exception ex) {
                log.error("推送新闻批次失败，类型：{}，批次：{}/{}。", batch.batchType(), batch.batchIndex(), batch.totalBatches(), ex);
                logBatch(batch, "推送失败：" + ex.getMessage(), batch.markdownContent());
                if (batch.batchType() == DigestBatchType.DETAIL) {
                    markBatchEvents(batch, eventsById, PushStatus.FAILED);
                }
            }
        }
        return pushedCount;
    }

    /**
     * 只有详细新闻批次才真正改变事件状态。
     * 总览和观察总结更像“封面”和“评论”，它们失败不应该影响事件是否已推送。
     */
    private int markBatchEvents(DigestBatch batch, Map<Long, NewsEvent> eventsById, PushStatus status) {
        int count = 0;
        for (Long eventId : batch.eventIds()) {
            NewsEvent event = eventsById.get(eventId);
            if (event != null) {
                event.setPushStatus(status);
                newsEventRepository.save(event);
                count++;
            }
        }
        return count;
    }

    /**
     * 为批次里的每个事件写一条推送日志。
     * 这里仍旧沿用现有 event 级日志表，不额外建 batch 表，
     * 只是把批次类型和序号写进 pushResult，方便后续排查是哪一批失败。
     */
    private void logBatch(DigestBatch batch, String result, String content) {
        for (Long eventId : batch.eventIds()) {
            pushLogRepository.save(buildPushLog(
                    eventId,
                    content,
                    "[%s %d/%d] %s".formatted(batch.batchType(), batch.batchIndex(), batch.totalBatches(), result)
            ));
        }
    }

    /**
     * 批次标题主要用于日志和渠道侧展示，和 markdown 正文里的大标题是两层概念。
     */
    private String resolveBatchTitle(DigestBatch batch) {
        return switch (batch.batchType()) {
            case OVERVIEW -> "新闻总览";
            case DETAIL -> "新闻明细 %d/%d".formatted(batch.batchIndex(), batch.totalBatches());
            case OBSERVATION -> "新闻观察";
        };
    }

    /**
     * 加载数据库里还允许重试的历史事件。
     * 只回看配置窗口内的数据，避免失败事件永久堆积，导致每轮都被无限补推。
     */
    private List<NewsEvent> loadRetryableEvents() {
        return newsEventRepository.findByPublishedAtMaxAfterOrderByPublishedAtMaxDesc(
                        LocalDateTime.now().minusHours(newsProperties.getDedupLookbackHours())
                ).stream()
                .filter(this::isRetryablePushStatus)
                .toList();
    }

    @SafeVarargs
    /**
     * 合并本轮新事件和历史失败事件，并按事件 ID 去重。
     * LinkedHashMap 保留首次出现顺序，便于后续排序前至少保持输入的稳定性。
     */
    private final List<NewsEvent> mergeEvents(List<NewsEvent>... eventGroups) {
        Map<Long, NewsEvent> merged = new LinkedHashMap<>();
        for (List<NewsEvent> group : eventGroups) {
            for (NewsEvent event : group) {
                if (event.getId() != null) {
                    merged.put(event.getId(), event);
                }
            }
        }
        return List.copyOf(merged.values());
    }

    /**
     * 这里定义了“哪些状态还允许进入下一轮推送”的边界。
     * 只要没明确成功，或者仍处于处理中断状态，就允许参与下一轮候选。
     */
    private boolean isRetryablePushStatus(NewsEvent event) {
        return event.getPushStatus() == null
                || event.getPushStatus() == PushStatus.NEW
                || event.getPushStatus() == PushStatus.READY
                || event.getPushStatus() == PushStatus.FAILED;
    }

    /**
     * 手动补推接口的条数保护。
     * 既兜住非法输入，也防止一次手抖把数据库里大量待推送事件都塞进群里。
     */
    private int normalizeManualPushLimit(int limit) {
        if (limit <= 0) {
            return 50;
        }
        return Math.min(limit, 200);
    }

    private PushLog buildPushLog(Long eventId, String content, String result) {
        PushLog pushLog = new PushLog();
        pushLog.setEventId(eventId);
        pushLog.setPushChannel(pushProperties.getType());
        pushLog.setPushContent(content);
        pushLog.setPushResult(result);
        return pushLog;
    }

    /**
     * 单来源事件只有命中可信来源白名单时，才允许放宽门槛进入推送候选。
     */
    private boolean hasTrustedSource(Set<String> eventSources, Set<String> trustedSources) {
        if (eventSources == null || eventSources.isEmpty()) {
            return false;
        }
        return eventSources.stream()
                .map(String::toLowerCase)
                .anyMatch(trustedSources::contains);
    }

    /**
     * NewsEvent 只有 sourceCount，没有来源明细。
     * 因此这里需要补查一次关联新闻，才能判断“多来源”以及“是否命中可信来源”。
     */
    private Map<Long, Set<String>> loadEventSources(List<NewsEvent> events) {
        if (events.isEmpty()) {
            return Map.of();
        }
        Map<Long, Set<String>> eventSources = new HashMap<>();
        List<Long> eventIds = events.stream().map(NewsEvent::getId).toList();
        List<NewsEventItem> links = newsEventItemRepository.findByEventIdIn(eventIds);
        Map<Long, NewsItem> itemsById = newsItemRepository.findByIdIn(links.stream().map(NewsEventItem::getNewsItemId).toList()).stream()
                .collect(Collectors.toMap(NewsItem::getId, item -> item));
        for (NewsEventItem link : links) {
            NewsItem item = itemsById.get(link.getNewsItemId());
            if (item != null) {
                eventSources.computeIfAbsent(link.getEventId(), ignored -> new java.util.HashSet<>()).add(item.getSource());
            }
        }
        return eventSources;
    }
}
