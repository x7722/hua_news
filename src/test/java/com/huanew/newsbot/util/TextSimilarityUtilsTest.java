package com.huanew.newsbot.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文本相似度工具测试。
 */
class TextSimilarityUtilsTest {

    private final TextSimilarityUtils similarityUtils = new TextSimilarityUtils(new TextNormalizer());

    @Test
    void shouldGiveHigherSimilarityToSimilarTitles() {
        // 相似标题应该明显高于无关标题。
        double similar = similarityUtils.hybridSimilarity("全球芯片市场需求回暖", "全球芯片市场需求持续回暖");
        double different = similarityUtils.hybridSimilarity("全球芯片市场需求回暖", "欧洲足球联赛今晚开赛");

        assertThat(similar).isGreaterThan(different);
        assertThat(similar).isGreaterThan(0.6);
        assertThat(different).isLessThan(0.4);
    }
}
