package com.huanew.newsbot.service.dedup;

import com.huanew.newsbot.common.NewsItemStatus;
import com.huanew.newsbot.config.NewsProperties;
import com.huanew.newsbot.dto.CleanNewsDto;
import com.huanew.newsbot.entity.NewsItem;
import com.huanew.newsbot.repository.NewsItemRepository;
import com.huanew.newsbot.util.TextSimilarityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
/**
 * 新闻去重服务。
 * 当前采用三层策略：
 * 1. URL 精确去重
 * 2. 标题哈希去重
 * 3. 相似标题去重
 */
public class NewsDedupService {

    private final NewsProperties newsProperties;
    private final NewsItemRepository newsItemRepository;
    private final TextSimilarityUtils textSimilarityUtils;

    /**
     * 对一批清洗后的新闻做去重，并把每条新闻都落库记录状态。
     *
     * @param cleanItems 清洗后的新闻列表
     * @return 通过去重、可进入聚类阶段的新闻列表
     */
    public List<NewsItem> persistAndFilterNewItems(List<CleanNewsDto> cleanItems) {
        List<NewsItem> uniqueItems = new ArrayList<>();
        // 只取最近一段时间的历史新闻参与相似度判断，既降低计算量，也更符合新闻时效性。
        List<NewsItem> recentItems = newsItemRepository.findByPublishedAtAfter(
                LocalDateTime.now().minusHours(newsProperties.getDedupLookbackHours())
        );

        for (CleanNewsDto cleanItem : cleanItems) {
            // 先把 DTO 转成实体，方便统一落库。
            NewsItem newsItem = toEntity(cleanItem);
            // 根据规则判断当前新闻属于哪一种状态。
            NewsItemStatus status = classify(cleanItem, recentItems);
            newsItem.setStatus(status);
            NewsItem saved = newsItemRepository.save(newsItem);
            // 把当前已保存新闻加入 recentItems，保证同一批次后续新闻也能与它比较。
            recentItems.add(saved);
            if (status == NewsItemStatus.READY_FOR_CLUSTERING) {
                uniqueItems.add(saved);
            }
        }
        return uniqueItems;
    }

    /**
     * 判定一条新闻的去重状态。
     *
     * @param item        当前待判定新闻
     * @param recentItems 历史新闻列表
     * @return 去重状态
     */
    private NewsItemStatus classify(CleanNewsDto item, List<NewsItem> recentItems) {
        // 第一层：同一来源同一 URL，直接判定为重复链接。
        if (newsItemRepository.existsBySourceAndNormalizedUrlHash(item.source(), item.normalizedUrlHash())) {
            return NewsItemStatus.DUPLICATE_URL;
        }
        // 第二层：同一来源规范化标题哈希相同，判定为重复标题。
        if (newsItemRepository.existsBySourceAndNormalizedTitleHash(item.source(), item.normalizedTitleHash())) {
            return NewsItemStatus.DUPLICATE_TITLE;
        }
        // 第三层：同一来源标题高度相似，判定为相似重复。
        boolean similar = recentItems.stream()
                .filter(existing -> item.source().equalsIgnoreCase(existing.getSource()))
                .filter(existing -> existing.getNormalizedTitle() != null)
                .anyMatch(existing -> textSimilarityUtils.hybridSimilarity(
                        item.normalizedTitle(),
                        existing.getNormalizedTitle()
                ) >= newsProperties.getSimilarityThreshold());
        return similar ? NewsItemStatus.DUPLICATE_SIMILAR : NewsItemStatus.READY_FOR_CLUSTERING;
    }

    /**
     * 把清洗 DTO 转成数据库实体。
     *
     * @param cleanItem 清洗后的新闻
     * @return 对应的实体对象
     */
    private NewsItem toEntity(CleanNewsDto cleanItem) {
        NewsItem entity = new NewsItem();
        entity.setSource(cleanItem.source());
        entity.setTitle(cleanItem.title());
        entity.setNormalizedTitle(cleanItem.normalizedTitle());
        entity.setNormalizedTitleHash(cleanItem.normalizedTitleHash());
        entity.setUrl(cleanItem.url());
        entity.setNormalizedUrlHash(cleanItem.normalizedUrlHash());
        entity.setContent(cleanItem.content());
        entity.setPublishedAt(cleanItem.publishedAt());
        entity.setCategory(cleanItem.category());
        entity.setStatus(NewsItemStatus.COLLECTED);
        return entity;
    }
}
