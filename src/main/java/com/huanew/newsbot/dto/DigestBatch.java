package com.huanew.newsbot.dto;

import java.util.List;

/**
 * 一条待发送的新闻批次消息。
 *
 * @param batchType       批次类型
 * @param batchIndex      当前批次序号，从 1 开始
 * @param totalBatches    总批次数
 * @param markdownContent markdown 正文
 * @param eventIds        该批次关联的事件 ID 列表
 */
public record DigestBatch(
        DigestBatchType batchType,
        int batchIndex,
        int totalBatches,
        String markdownContent,
        List<Long> eventIds
) {
}
