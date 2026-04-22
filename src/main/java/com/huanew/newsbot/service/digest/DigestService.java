package com.huanew.newsbot.service.digest;

import com.huanew.newsbot.config.PushProperties;
import com.huanew.newsbot.dto.DigestBatch;
import com.huanew.newsbot.dto.DigestBatchType;
import com.huanew.newsbot.dto.DigestObservationRequest;
import com.huanew.newsbot.dto.DigestObservationResponse;
import com.huanew.newsbot.entity.NewsEvent;
import com.huanew.newsbot.entity.NewsEventItem;
import com.huanew.newsbot.entity.NewsItem;
import com.huanew.newsbot.repository.NewsEventItemRepository;
import com.huanew.newsbot.repository.NewsItemRepository;
import com.huanew.newsbot.service.llm.LlmClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
/**
 * 简报生成服务。
 * 负责把“事件列表”组装成可直接发送给企业微信的 markdown 批次消息。
 */
public class DigestService {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DIGEST_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final int DEFAULT_DETAIL_BATCH_SIZE = 6;
    private static final int MAX_DETAIL_BATCH_SIZE = 8;
    private static final int DETAIL_HEADER_RESERVE = 180;
    private static final int SINGLE_ENTRY_RESERVE = 320;

    private final PushProperties pushProperties;
    private final LlmClient llmClient;
    private final NewsEventItemRepository newsEventItemRepository;
    private final NewsItemRepository newsItemRepository;

    /**
     * 生成整轮待发送的 markdown 批次列表。
     * 固定顺序为：1 条总览 + N 条明细 + 1 条观察总结。
     * 这里不直接负责发送，只负责把“该发什么、每批带哪些事件”算清楚，
     * 这样上层推送服务就能按批次逐条发送，并在失败时只重试对应批次里的事件。
     */
    public List<DigestBatch> buildMarkdownBatches(List<NewsEvent> events) {
        if (events.isEmpty()) {
            return List.of();
        }

        Map<Long, List<NewsItem>> itemsByEventId = loadItems(events);
        List<NewsDigestEntry> entries = toSortedEntries(events, itemsByEventId);
        List<List<NewsDigestEntry>> detailGroups = splitDetailGroups(entries);
        int totalBatches = detailGroups.size() + 2;
        List<Long> allEventIds = entries.stream().map(NewsDigestEntry::eventId).toList();

        List<DigestBatch> batches = new ArrayList<>();
        batches.add(new DigestBatch(
                DigestBatchType.OVERVIEW,
                1,
                totalBatches,
                buildOverview(entries, totalBatches),
                allEventIds
        ));

        for (int i = 0; i < detailGroups.size(); i++) {
            int batchIndex = i + 2;
            List<NewsDigestEntry> group = detailGroups.get(i);
            batches.add(new DigestBatch(
                    DigestBatchType.DETAIL,
                    batchIndex,
                    totalBatches,
                    buildDetailBatch(group, batchIndex, totalBatches),
                    group.stream().map(NewsDigestEntry::eventId).toList()
            ));
        }

        batches.add(new DigestBatch(
                DigestBatchType.OBSERVATION,
                totalBatches,
                totalBatches,
                buildObservation(entries),
                allEventIds
        ));
        return batches;
    }

    /**
     * 把事件实体转换成渲染友好的中间对象，并统一做好排序和兜底值。
     * 这里故意把“数据库字段 -> 展示字段”的映射提前做完，
     * 后续模板渲染只围绕 NewsDigestEntry 工作，避免在多个模板里反复写空值判断。
     */
    private List<NewsDigestEntry> toSortedEntries(List<NewsEvent> events, Map<Long, List<NewsItem>> itemsByEventId) {
        List<NewsEvent> sortedEvents = events.stream()
                .sorted(Comparator.comparing(NewsEvent::getPublishedAtMax, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(NewsEvent::getImportanceScore, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        List<NewsDigestEntry> entries = new ArrayList<>();
        for (int i = 0; i < sortedEvents.size(); i++) {
            NewsEvent event = sortedEvents.get(i);
            List<NewsItem> items = itemsByEventId.getOrDefault(event.getId(), List.of());
            entries.add(new NewsDigestEntry(
                    i + 1,
                    event.getId(),
                    safeText(event.getEventTitle(), "未命名事件"),
                    safeText(event.getEventSummary(), safeText(event.getEventTitle(), "暂无摘要")),
                    safeText(event.getEventImpact(), buildFallbackImpact(event)),
                    safeText(event.getCategory(), "未分类"),
                    safeText(buildPrimarySource(items), "未知来源"),
                    event.getPublishedAtMax(),
                    safeText(buildPrimaryUrl(items), ""),
                    event.getImportanceScore() == null ? 1 : event.getImportanceScore(),
                    splitTags(event.getTags()),
                    event.getSourceCount() == null ? 1 : event.getSourceCount()
            ));
        }
        return entries;
    }

    /**
     * 按长度预算和每批条数上限切分详细新闻。
     * 规则分两层：
     * 1. 默认尽量把 6 条放进一批，提高手机端阅读效率；
     * 2. 但绝不超过安全长度预算，也绝不超过 8 条，防止企业微信截断。
     * 这样做的目标不是“卡满上限”，而是优先保证稳定送达和阅读体验。
     */
    private List<List<NewsDigestEntry>> splitDetailGroups(List<NewsDigestEntry> entries) {
        List<List<NewsDigestEntry>> groups = new ArrayList<>();
        List<NewsDigestEntry> currentGroup = new ArrayList<>();
        int currentLength = DETAIL_HEADER_RESERVE;

        for (NewsDigestEntry entry : entries) {
            String entryMarkdown = buildDetailEntry(entry, pushProperties.getMaxMarkdownChars() - SINGLE_ENTRY_RESERVE);
            int entryLength = entryMarkdown.length() + 2;
            boolean shouldStartNewGroup = !currentGroup.isEmpty() && (
                    currentLength + entryLength > pushProperties.getMaxMarkdownChars()
                            || currentGroup.size() >= MAX_DETAIL_BATCH_SIZE
                            || (currentGroup.size() >= DEFAULT_DETAIL_BATCH_SIZE && currentLength + entryLength > pushProperties.getMaxMarkdownChars() - 400)
            );
            if (shouldStartNewGroup) {
                groups.add(List.copyOf(currentGroup));
                currentGroup = new ArrayList<>();
                currentLength = DETAIL_HEADER_RESERVE;
            }
            currentGroup.add(entry);
            currentLength += entryLength;
        }

        if (!currentGroup.isEmpty()) {
            groups.add(List.copyOf(currentGroup));
        }
        return groups;
    }

    /**
     * 生成第一条总览消息。
     * 总览的职责是“先看结论，再决定是否继续往下读”，
     * 所以这里只保留本轮规模、主题聚焦、重点事件和阅读说明，不堆长段落细节。
     */
    private String buildOverview(List<NewsDigestEntry> entries, int totalBatches) {
        LocalDateTime anchorTime = entries.stream()
                .map(NewsDigestEntry::publishedAt)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(LocalDateTime.now());

        List<String> topCategories = topCategories(entries, 3);
        List<NewsDigestEntry> highlightEntries = entries.stream()
                .sorted(Comparator.comparing(NewsDigestEntry::importance).reversed()
                        .thenComparing(NewsDigestEntry::publishedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(3)
                .toList();

        List<String> overviewLines = topCategories.stream()
                .map(category -> "- **%s**：%s".formatted(category, summarizeCategory(entries, category)))
                .toList();

        String message = """
                # 📰 新闻简报｜%s %s

                **本轮抓取：** %d 条  
                **涉及主题：** %s  
                **重点关注：** %d 条  
                **推送批次：** 第 1/%d 条

                ---

                ## 🔥 本轮重点
                %s

                ---

                ## 📌 快速概览
                %s

                ---

                ## 🧭 阅读说明
                - 下方将继续推送 %d 条详细新闻列表和 1 条观察总结
                - 单条新闻包含：标题、来源、摘要、看点、原文
                - 若单条消息过长，系统会自动拆分批次发送
                """.formatted(
                DIGEST_DATE_FORMATTER.format(anchorTime),
                resolveTimePeriod(anchorTime),
                entries.size(),
                topCategories.isEmpty() ? "未分类" : String.join("、", topCategories),
                (int) entries.stream().filter(entry -> entry.importance() >= 4).count(),
                totalBatches,
                buildHighlightList(highlightEntries),
                String.join("\n", overviewLines),
                Math.max(1, totalBatches - 2)
        ).trim();

        return clampOverview(message, entries, totalBatches, anchorTime, topCategories, highlightEntries);
    }

    /**
     * 如果总览仍超出安全长度，就压缩“快速概览”部分，而不是把总览拆成两条。
     * 因为总览本质上就是这轮推送的封面，拆开后阅读体验会变差，
     * 所以这里优先做信息压缩，而不是结构拆分。
     */
    private String clampOverview(
            String message,
            List<NewsDigestEntry> entries,
            int totalBatches,
            LocalDateTime anchorTime,
            List<String> topCategories,
            List<NewsDigestEntry> highlightEntries
    ) {
        if (message.length() <= pushProperties.getMaxMarkdownChars()) {
            return message;
        }
        List<String> compactOverviewLines = topCategories.stream()
                .map(category -> "- **%s**：%s".formatted(category, truncateText(summarizeCategory(entries, category), 28)))
                .toList();
        return """
                # 📰 新闻简报｜%s %s

                **本轮抓取：** %d 条  
                **涉及主题：** %s  
                **重点关注：** %d 条  
                **推送批次：** 第 1/%d 条

                ## 🔥 本轮重点
                %s

                ## 📌 快速概览
                %s

                ## 🧭 阅读说明
                - 后续还有详细新闻列表和观察总结
                """.formatted(
                DIGEST_DATE_FORMATTER.format(anchorTime),
                resolveTimePeriod(anchorTime),
                entries.size(),
                topCategories.isEmpty() ? "未分类" : String.join("、", topCategories),
                (int) entries.stream().filter(entry -> entry.importance() >= 4).count(),
                totalBatches,
                buildHighlightList(highlightEntries),
                String.join("\n", compactOverviewLines)
        ).trim();
    }

    /**
     * 渲染单条详细新闻批次。
     * 这里每批前面都会带一个批次标题，正文则由多条统一格式的新闻条目组成。
     */
    private String buildDetailBatch(List<NewsDigestEntry> group, int batchIndex, int totalBatches) {
        StringBuilder builder = new StringBuilder();
        builder.append("# 🗂 详细新闻｜第 ")
                .append(batchIndex)
                .append("/")
                .append(totalBatches)
                .append(" 条\n\n");

        for (int i = 0; i < group.size(); i++) {
            if (i > 0) {
                builder.append("\n---\n\n");
            }
            builder.append(buildDetailEntry(group.get(i), pushProperties.getMaxMarkdownChars() - DETAIL_HEADER_RESERVE));
        }
        return builder.toString().trim();
    }

    /**
     * 渲染一条新闻的明细块，并在必要时做“标题 -> 摘要 -> 看点”的逐级截断。
     * 截断顺序故意把标题放最后，因为手机端用户首先靠标题判断要不要继续看。
     * 即使单条新闻很长，也尽量保留住结构完整性：来源、时间、摘要、看点、原文都还在。
     */
    private String buildDetailEntry(NewsDigestEntry entry, int limit) {
        String title = entry.title();
        String summary = entry.summary();
        String impact = entry.impact();

        String rendered = renderDetailEntry(entry, title, summary, impact);
        while (rendered.length() > limit) {
            if (summary.length() > 80) {
                summary = truncateText(summary, Math.max(80, summary.length() - 30));
            } else if (summary.length() > 40) {
                summary = truncateText(summary, 40);
            } else if (impact.length() > 40) {
                impact = truncateText(impact, Math.max(40, impact.length() - 20));
            } else if (impact.length() > 20) {
                impact = truncateText(impact, 20);
            } else if (title.length() > 40) {
                title = truncateText(title, Math.max(40, title.length() - 20));
            } else if (title.length() > 20) {
                title = truncateText(title, 20);
            } else {
                break;
            }
            rendered = renderDetailEntry(entry, title, summary, impact);
        }
        return rendered;
    }

    /**
     * 这里是真正的明细模板定义。
     * 所有批次都复用同一模板，后续如果要调整手机端样式，只需要改这一处。
     */
    private String renderDetailEntry(NewsDigestEntry entry, String title, String summary, String impact) {
        String linkLine = entry.url().isBlank()
                ? "原文：链接缺失"
                : "[查看原文](%s)".formatted(entry.url());
        return """
                ### %d. %s%s

                > **来源：** %s ｜ **时间：** %s  
                > **分类：** %s ｜ **热度：** %s

                **摘要：** %s

                **看点：** %s

                %s
                """.formatted(
                entry.sequence(),
                entry.importance() >= 4 ? "🔥" : "",
                title,
                entry.source(),
                entry.publishedAt() == null ? "-" : DATE_TIME_FORMATTER.format(entry.publishedAt()),
                entry.category(),
                resolveHeat(entry.importance()),
                summary,
                impact,
                linkLine
        ).trim();
    }

    /**
     * 生成最后一条“本轮观察”消息。
     * 这里优先尝试让 LLM 从整轮事件里抽取趋势；如果失败，再走规则兜底。
     * 与总览不同，这一条更偏“AI 整理后的增值信息”。
     */
    private String buildObservation(List<NewsDigestEntry> entries) {
        DigestObservationResponse response = buildObservationWithFallback(entries);
        String message = renderObservation(response);
        if (message.length() <= pushProperties.getMaxMarkdownChars()) {
            return message;
        }

        DigestObservationResponse compact = new DigestObservationResponse(
                response.trends().stream().limit(2).map(text -> truncateText(text, 40)).toList(),
                response.followUps().stream().limit(2).map(text -> truncateText(text, 40)).toList(),
                response.cautions().stream().limit(2).map(text -> truncateText(text, 36)).toList(),
                response.nextFocus().stream().limit(2).map(text -> truncateText(text, 28)).toList()
        );
        return renderObservation(compact);
    }

    /**
     * 观察总结也固定单条，不做拆半处理。
     * 因为这条消息天然有“趋势/跟踪/谨慎/下轮关注”四个栏目，
     * 拆开会破坏结构，所以只做内容压缩。
     */
    private String renderObservation(DigestObservationResponse response) {
        return """
                # 📊 本轮新闻观察

                ## 一、主要趋势
                %s

                ## 二、值得继续跟踪
                %s

                ## 三、需要谨慎看待的信息
                %s

                ## 四、下一轮建议重点关注
                %s
                """.formatted(
                renderBulletSection(response.trends(), "暂无明显趋势变化"),
                renderNumberSection(response.followUps(), "暂无新增重点跟踪项"),
                renderBulletSection(response.cautions(), "暂无明显需要额外谨慎的主题"),
                renderBulletSection(response.nextFocus(), "继续关注高频主题与后续确认信息")
        ).trim();
    }

    /**
     * 先尝试调用模型做整轮总结。
     * 一旦模型超时、不可用或返回格式异常，就退回规则兜底，保证推送链路不断。
     */
    private DigestObservationResponse buildObservationWithFallback(List<NewsDigestEntry> entries) {
        try {
            return llmClient.summarizeDigest(new DigestObservationRequest(
                    entries.stream().map(NewsDigestEntry::title).toList(),
                    entries.stream().map(NewsDigestEntry::category).toList(),
                    entries.stream().map(NewsDigestEntry::summary).toList(),
                    entries.stream().map(NewsDigestEntry::impact).toList(),
                    entries.stream().map(entry -> String.join("、", entry.tags())).toList(),
                    entries.stream()
                            .filter(entry -> entry.importance() >= 4)
                            .limit(5)
                            .map(NewsDigestEntry::title)
                            .toList()
            ));
        } catch (Exception ex) {
            return buildFallbackObservation(entries);
        }
    }

    /**
     * 规则兜底总结的目标不是“写得像模型”，而是稳定给出能用的方向感。
     * 所以这里主要基于分类聚合、重要性排序和单一来源识别，快速拼出一个可靠版本。
     */
    private DigestObservationResponse buildFallbackObservation(List<NewsDigestEntry> entries) {
        List<String> topCategories = topCategories(entries, 3);
        List<String> trends = topCategories.stream()
                .map(category -> "%s 相关新闻较为集中，当前共 %d 条，代表事件包括“%s”。".formatted(
                        category,
                        entries.stream().filter(entry -> category.equals(entry.category())).count(),
                        entries.stream().filter(entry -> category.equals(entry.category())).findFirst().map(NewsDigestEntry::title).orElse("暂无")
                ))
                .toList();

        List<String> followUps = entries.stream()
                .sorted(Comparator.comparing(NewsDigestEntry::importance).reversed()
                        .thenComparing(NewsDigestEntry::publishedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(3)
                .map(entry -> "%s：关注后续通报、更多来源确认以及实际落地影响。".formatted(entry.title()))
                .toList();

        List<String> cautions = entries.stream()
                .filter(entry -> entry.sourceCount() <= 1 || entry.summary().contains("待核实") || entry.impact().contains("待核实"))
                .limit(3)
                .map(entry -> "%s：当前信息来源仍偏少，关键判断建议继续交叉验证。".formatted(entry.title()))
                .toList();

        List<String> nextFocus = topCategories.stream()
                .map(category -> category + " 后续增量消息")
                .limit(3)
                .toList();

        return new DigestObservationResponse(trends, followUps, cautions, nextFocus);
    }

    private String buildHighlightList(List<NewsDigestEntry> entries) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            builder.append(i + 1)
                    .append(". **")
                    .append(entries.get(i).title())
                    .append("**");
            if (i < entries.size() - 1) {
                builder.append("\n");
            }
        }
        return builder.toString();
    }

    private List<String> topCategories(List<NewsDigestEntry> entries, int limit) {
        return entries.stream()
                .collect(Collectors.groupingBy(NewsDigestEntry::category, Collectors.counting()))
                .entrySet()
                .stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(limit)
                .map(Map.Entry::getKey)
                .toList();
    }

    private String summarizeCategory(List<NewsDigestEntry> entries, String category) {
        long count = entries.stream().filter(entry -> category.equals(entry.category())).count();
        String latestTitle = entries.stream()
                .filter(entry -> category.equals(entry.category()))
                .findFirst()
                .map(NewsDigestEntry::title)
                .orElse("暂无代表事件");
        return "本轮共 %d 条，最新重点是“%s”。".formatted(count, truncateText(latestTitle, 22));
    }

    private String renderBulletSection(List<String> items, String emptyText) {
        if (items == null || items.isEmpty()) {
            return "- " + emptyText;
        }
        return items.stream()
                .filter(item -> item != null && !item.isBlank())
                .map(item -> "- " + item)
                .collect(Collectors.joining("\n"));
    }

    private String renderNumberSection(List<String> items, String emptyText) {
        if (items == null || items.isEmpty()) {
            return "1. " + emptyText;
        }
        List<String> nonBlankItems = items.stream()
                .filter(item -> item != null && !item.isBlank())
                .toList();
        if (nonBlankItems.isEmpty()) {
            return "1. " + emptyText;
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < nonBlankItems.size(); i++) {
            if (i > 0) {
                builder.append("\n");
            }
            builder.append(i + 1).append(". ").append(nonBlankItems.get(i));
        }
        return builder.toString();
    }

    private String resolveTimePeriod(LocalDateTime time) {
        int hour = time.getHour();
        if (hour < 6) {
            return "凌晨";
        }
        if (hour < 12) {
            return "上午";
        }
        if (hour < 18) {
            return "下午";
        }
        return "晚间";
    }

    private String resolveHeat(int importance) {
        if (importance >= 4) {
            return "高";
        }
        if (importance == 3) {
            return "中";
        }
        return "低";
    }

    private String buildPrimarySource(List<NewsItem> items) {
        return items.stream()
                .map(NewsItem::getSource)
                .filter(Objects::nonNull)
                .filter(source -> !source.isBlank())
                .findFirst()
                .orElse("未知来源");
    }

    private String buildPrimaryUrl(List<NewsItem> items) {
        return items.stream()
                .map(NewsItem::getUrl)
                .filter(Objects::nonNull)
                .filter(url -> !url.isBlank())
                .findFirst()
                .orElse("");
    }

    private List<String> splitTags(String tags) {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        Set<String> tagSet = new LinkedHashSet<>();
        for (String tag : tags.split(",")) {
            String normalized = safeText(tag, "");
            if (!normalized.isBlank()) {
                tagSet.add(normalized);
            }
        }
        return List.copyOf(tagSet);
    }

    private String buildFallbackImpact(NewsEvent event) {
        if (event.getImportanceScore() != null && event.getImportanceScore() >= 4) {
            return "该事件关注度较高，建议优先跟踪后续确认信息和实际影响。";
        }
        return "该事件具备持续跟踪价值，建议结合后续更新判断影响范围。";
    }

    private String safeText(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String normalized = value.replace("\r", " ").replace("\n", " ").trim();
        return normalized.isBlank() ? fallback : normalized;
    }

    private String truncateText(String text, int maxLength) {
        String normalized = safeText(text, "");
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, Math.max(0, maxLength - 1)) + "…";
    }

    /**
     * 一次性把事件对应的新闻明细查出来。
     * DigestService 需要来源、原文链接等“事件表里没有”的字段，
     * 所以这里统一做一轮关联查询，避免模板渲染阶段再打散查询。
     */
    private Map<Long, List<NewsItem>> loadItems(List<NewsEvent> events) {
        List<Long> eventIds = events.stream().map(NewsEvent::getId).toList();
        List<NewsEventItem> links = newsEventItemRepository.findByEventIdIn(eventIds);
        List<Long> itemIds = links.stream().map(NewsEventItem::getNewsItemId).toList();
        Map<Long, NewsItem> itemsById = newsItemRepository.findByIdIn(itemIds).stream()
                .collect(Collectors.toMap(NewsItem::getId, Function.identity()));
        return links.stream()
                .collect(Collectors.groupingBy(
                        NewsEventItem::getEventId,
                        Collectors.mapping(link -> itemsById.get(link.getNewsItemId()), Collectors.filtering(Objects::nonNull, Collectors.toList()))
                ));
    }

    private record NewsDigestEntry(
            int sequence,
            Long eventId,
            String title,
            String summary,
            String impact,
            String category,
            String source,
            LocalDateTime publishedAt,
            String url,
            int importance,
            List<String> tags,
            int sourceCount
    ) {
    }
}
