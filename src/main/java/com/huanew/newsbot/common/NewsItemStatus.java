package com.huanew.newsbot.common;

/**
 * 原始新闻在处理流水线中的状态枚举。
 * 这个状态主要用于排查问题和避免一条新闻被重复处理。
 */
public enum NewsItemStatus {
    /** 刚从外部源采集回来，尚未做去重和聚类。 */
    COLLECTED,
    /** 命中 URL 精确去重，说明同一来源同一链接已经入库。 */
    DUPLICATE_URL,
    /** 命中标题哈希去重，说明同一来源的规范化标题已经存在。 */
    DUPLICATE_TITLE,
    /** 命中相似标题去重，说明同一来源里已经有高度相似的报道。 */
    DUPLICATE_SIMILAR,
    /** 通过去重，可继续参与事件聚类。 */
    READY_FOR_CLUSTERING,
    /** 已经被归并进某个事件中。 */
    CLUSTERED
}
