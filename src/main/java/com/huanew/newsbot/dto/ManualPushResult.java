package com.huanew.newsbot.dto;

/**
 * 手动推送数据库当前新闻事件后的结果汇总。
 *
 * @param requestedCount 用户请求推送的条数
 * @param candidateCount 实际进入推送候选的事件数量
 * @param pushedCount    实际成功推送的事件数量
 * @param message        面向调用方的中文结果说明
 */
public record ManualPushResult(
        int requestedCount,
        int candidateCount,
        int pushedCount,
        String message
) {
}
