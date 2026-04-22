package com.huanew.newsbot.repository;

import com.huanew.newsbot.entity.PushLog;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 推送日志仓储。
 */
public interface PushLogRepository extends JpaRepository<PushLog, Long> {

    /** 判断某个事件是否已经通过指定渠道推送过。 */
    boolean existsByEventIdAndPushChannel(Long eventId, String pushChannel);
}
