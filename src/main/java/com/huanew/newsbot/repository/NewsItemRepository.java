package com.huanew.newsbot.repository;

import com.huanew.newsbot.entity.NewsItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 原始新闻仓储。
 * 封装新闻表的常用查询，供去重、聚类和事件溯源使用。
 */
public interface NewsItemRepository extends JpaRepository<NewsItem, Long> {

    /** 判断某个来源下是否已经存在相同 URL 哈希的新闻。 */
    boolean existsBySourceAndNormalizedUrlHash(String source, String normalizedUrlHash);

    /** 判断某个来源下是否已经存在相同标题哈希的新闻。 */
    boolean existsBySourceAndNormalizedTitleHash(String source, String normalizedTitleHash);

    /** 查询某个时间点之后发布的新闻，用于去重回看。 */
    List<NewsItem> findByPublishedAtAfter(LocalDateTime publishedAt);

    /** 按主键批量查询新闻列表。 */
    List<NewsItem> findByIdIn(Collection<Long> ids);
}
