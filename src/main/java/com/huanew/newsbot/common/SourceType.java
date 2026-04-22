package com.huanew.newsbot.common;

/**
 * 新闻来源类型枚举。
 * 当前 MVP 真正实现的是 RSS，网页抓取只保留了扩展位。
 */
public enum SourceType {
    /** RSS/Atom 等订阅流类型。 */
    RSS,
    /** 网页抓取类型，当前项目仅预留接口。 */
    WEBPAGE
}
