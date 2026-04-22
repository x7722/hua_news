package com.huanew.newsbot.dto;

import java.util.List;

/**
 * 模型输出的整轮新闻观察结果。
 *
 * @param trends     主要趋势
 * @param followUps  值得继续跟踪
 * @param cautions   需要谨慎看待的信息
 * @param nextFocus  下一轮建议重点关注
 */
public record DigestObservationResponse(
        List<String> trends,
        List<String> followUps,
        List<String> cautions,
        List<String> nextFocus
) {
    public static DigestObservationResponse empty() {
        return new DigestObservationResponse(List.of(), List.of(), List.of(), List.of());
    }
}
