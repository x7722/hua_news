package com.huanew.newsbot.util;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.Set;

@Component
@RequiredArgsConstructor
/**
 * 文本相似度工具类。
 * 同时提供 Jaccard、编辑距离和混合相似度，用于标题去重和事件聚类。
 */
public class TextSimilarityUtils {

    private final TextNormalizer textNormalizer;

    /**
     * 计算两个文本的 Jaccard 相似度。
     * 这里基于关键词集合来算交集/并集的比例。
     *
     * @param left  左侧文本
     * @param right 右侧文本
     * @return 0 到 1 之间的相似度分数
     */
    public double jaccardSimilarity(String left, String right) {
        Set<String> leftTokens = new HashSet<>(textNormalizer.extractKeywords(left));
        Set<String> rightTokens = new HashSet<>(textNormalizer.extractKeywords(right));
        if (leftTokens.isEmpty() && rightTokens.isEmpty()) {
            return 1.0;
        }
        if (leftTokens.isEmpty() || rightTokens.isEmpty()) {
            return 0.0;
        }
        Set<String> union = new HashSet<>(leftTokens);
        union.addAll(rightTokens);
        Set<String> intersection = new HashSet<>(leftTokens);
        intersection.retainAll(rightTokens);
        return intersection.size() / (double) union.size();
    }

    /**
     * 计算归一化编辑距离相似度。
     * 先算 Levenshtein 编辑距离，再除以最长字符串长度，最终得到 0 到 1 之间的相似度。
     *
     * @param left  左侧文本
     * @param right 右侧文本
     * @return 0 到 1 之间的相似度分数
     */
    public double normalizedEditSimilarity(String left, String right) {
        if (!StringUtils.hasText(left) && !StringUtils.hasText(right)) {
            return 1.0;
        }
        if (!StringUtils.hasText(left) || !StringUtils.hasText(right)) {
            return 0.0;
        }
        int distance = levenshteinDistance(left, right);
        int maxLength = Math.max(left.length(), right.length());
        return maxLength == 0 ? 1.0 : 1.0 - (distance / (double) maxLength);
    }

    /**
     * 计算混合相似度。
     * 这里把关键词重合度和编辑距离按 6:4 混合，兼顾语义和字面差异。
     *
     * @param left  左侧文本
     * @param right 右侧文本
     * @return 综合相似度分数
     */
    public double hybridSimilarity(String left, String right) {
        double jaccard = jaccardSimilarity(left, right);
        double edit = normalizedEditSimilarity(left, right);
        return (jaccard * 0.6) + (edit * 0.4);
    }

    /**
     * 计算 Levenshtein 编辑距离。
     * 这个方法使用经典动态规划算法，逐步求出从左文本变到右文本所需的最小编辑次数。
     *
     * @param left  左侧文本
     * @param right 右侧文本
     * @return 最小编辑距离
     */
    private int levenshteinDistance(String left, String right) {
        int[][] dp = new int[left.length() + 1][right.length() + 1];
        // 第一列表示把左侧文本删空所需的步数。
        for (int i = 0; i <= left.length(); i++) {
            dp[i][0] = i;
        }
        // 第一行表示从空串插入成右侧文本所需的步数。
        for (int j = 0; j <= right.length(); j++) {
            dp[0][j] = j;
        }
        // 逐格计算最优值：删除、插入、替换三种操作里选最小。
        for (int i = 1; i <= left.length(); i++) {
            for (int j = 1; j <= right.length(); j++) {
                int cost = left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(
                        Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                        dp[i - 1][j - 1] + cost
                );
            }
        }
        return dp[left.length()][right.length()];
    }
}
