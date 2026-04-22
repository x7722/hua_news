package com.huanew.newsbot.repository;

import com.huanew.newsbot.entity.NewsEventItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/**
 * 事件与新闻关系仓储。
 */
public interface NewsEventItemRepository extends JpaRepository<NewsEventItem, Long> {

    /** 批量查询多个事件对应的关系记录。 */
    List<NewsEventItem> findByEventIdIn(Collection<Long> eventIds);

    /** 查询单个事件下的所有关系记录。 */
    List<NewsEventItem> findByEventId(Long eventId);
}
