package com.huanew.newsbot.dto;

/**
 * 一轮新闻流水线执行后的结果汇总。
 *
 * @param collectedCount     采集到的原始新闻数量
 * @param persistedCount     经过清洗后尝试入库的数量
 * @param duplicateCount     被判定为重复的数量
 * @param impactedEventCount 本轮受影响的事件数量
 * @param pushCandidateCount 进入推送候选的事件数量
 * @param pushedCount        实际成功推送的事件数量
 * @param message            面向调用方的中文结果说明
 */
public record PipelineRunResult(
        int collectedCount,
        int persistedCount,
        int duplicateCount,
        int impactedEventCount,
        int pushCandidateCount,
        int pushedCount,
        String message
) {
}
