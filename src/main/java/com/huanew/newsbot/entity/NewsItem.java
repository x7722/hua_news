package com.huanew.newsbot.entity;

import com.huanew.newsbot.common.NewsItemStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "news_item")
@Getter
@Setter
/**
 * 原始新闻实体。
 * 这张表记录的是“采集后的单篇新闻”，是整个系统最基础的数据来源。
 */
public class NewsItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 新闻来源名称，例如 ithome、路透等。 */
    @Column(nullable = false, length = 100)
    private String source;

    /** 原始标题或轻度清洗后的展示标题。 */
    @Column(nullable = false, length = 500)
    private String title;

    /** 用于规则去重和聚类的规范化标题。 */
    @Column(nullable = false, length = 500)
    private String normalizedTitle;

    /** 规范化标题对应的哈希值，用于快速精确判重。 */
    @Column(nullable = false, length = 64)
    private String normalizedTitleHash;

    /** 原始新闻链接。 */
    @Column(nullable = false, length = 1000)
    private String url;

    /** 规范化链接的哈希值，用于 URL 去重。 */
    @Column(nullable = false, length = 64)
    private String normalizedUrlHash;

    /** 清洗后的正文纯文本。 */
    @Column(columnDefinition = "TEXT")
    private String content;

    /** 统一后的发布时间。 */
    private LocalDateTime publishedAt;

    /** 新闻分类。 */
    @Column(length = 100)
    private String category;

    /** 当前新闻在流水线中的处理状态。 */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NewsItemStatus status = NewsItemStatus.COLLECTED;

    /** 创建时间。 */
    @Column(nullable = false)
    private LocalDateTime createdAt;

    /** 更新时间。 */
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        // 新记录首次落库时，同时初始化创建时间和更新时间。
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        // 每次更新实体时自动刷新更新时间，避免业务代码重复设置。
        this.updatedAt = LocalDateTime.now();
    }
}
