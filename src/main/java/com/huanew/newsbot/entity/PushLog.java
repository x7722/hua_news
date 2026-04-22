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
@Table(name = "push_log")
@Getter
@Setter
/**
 * 推送日志实体。
 * 每次推送都会记录内容、结果和时间，便于避免重复推送以及后续排查失败原因。
 */
public class PushLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 对应的事件 ID。 */
    @Column(nullable = false)
    private Long eventId;

    /** 推送渠道类型。 */
    @Column(nullable = false, length = 50)
    private String pushChannel;

    /** 实际推送出去的内容。 */
    @Column(columnDefinition = "TEXT")
    private String pushContent;

    /** 推送结果说明，例如成功或失败原因。 */
    @Column(columnDefinition = "TEXT")
    private String pushResult;

    /** 推送时间。 */
    @Column(nullable = false)
    private LocalDateTime pushedAt;

    @PrePersist
    void onCreate() {
        // 推送日志写入时自动记录当前时间。
        this.pushedAt = LocalDateTime.now();
    }
}
