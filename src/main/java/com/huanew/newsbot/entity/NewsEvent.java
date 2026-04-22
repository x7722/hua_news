package com.huanew.newsbot.entity;

import com.huanew.newsbot.common.PushStatus;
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
@Table(name = "news_event")
@Getter
@Setter
/**
 * 聚类事件实体。
 * 一条事件通常由多篇相关新闻组成，后续推送、摘要和重要性判断都以事件为单位。
 */
public class NewsEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 事件标题，通常选用信息量更高的一篇新闻标题。 */
    @Column(nullable = false, length = 500)
    private String eventTitle;

    /** 事件摘要，可由模型生成，也可由规则兜底。 */
    @Column(columnDefinition = "TEXT")
    private String eventSummary;

    /** 事件看点或潜在影响。 */
    @Column(columnDefinition = "TEXT")
    private String eventImpact;

    /** 事件分类。 */
    @Column(length = 100)
    private String category;

    /** 事件关键词，当前以逗号拼接形式存储。 */
    @Column(columnDefinition = "TEXT")
    private String tags;

    /** 事件重要性分数，范围一般为 1 到 5。 */
    private Integer importanceScore;

    /** 报道该事件的来源数。 */
    @Column(nullable = false)
    private Integer sourceCount = 1;

    /** 事件内最早的新闻发布时间。 */
    private LocalDateTime publishedAtMin;

    /** 事件内最新的新闻发布时间。 */
    private LocalDateTime publishedAtMax;

    /** 推送状态。 */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private PushStatus pushStatus = PushStatus.NEW;

    /** 创建时间。 */
    @Column(nullable = false)
    private LocalDateTime createdAt;

    /** 更新时间。 */
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        // 首次插入时初始化时间字段。
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        // 更新时只刷新更新时间。
        this.updatedAt = LocalDateTime.now();
    }
}
