package com.huanew.newsbot.repository;

import com.huanew.newsbot.entity.NewsEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 事件仓储。
 * 负责事件表的读写和按时间窗口检索候选事件。
 */
public interface NewsEventRepository extends JpaRepository<NewsEvent, Long> {

    /** 查询某个时间点之后仍然活跃的事件，并按最新时间倒序返回。 */
    List<NewsEvent> findByPublishedAtMaxAfterOrderByPublishedAtMaxDesc(LocalDateTime publishedAtMax);
}
