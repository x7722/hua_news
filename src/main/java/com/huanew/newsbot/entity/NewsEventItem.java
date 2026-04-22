package com.huanew.newsbot.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "news_event_item")
@Getter
@Setter
/**
 * 事件与新闻的关联实体。
 * 这张表用来表达“哪几篇新闻属于哪个事件”，方便追溯来源和统计来源数。
 */
public class NewsEventItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 事件主键。 */
    @Column(nullable = false)
    private Long eventId;

    /** 新闻主键。 */
    @Column(nullable = false)
    private Long newsItemId;

    /** 关系创建时间。 */
    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        // 关系落库时自动写入创建时间。
        this.createdAt = LocalDateTime.now();
    }
}
