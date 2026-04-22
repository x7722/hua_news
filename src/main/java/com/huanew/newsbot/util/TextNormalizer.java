package com.huanew.newsbot.util;

import org.jsoup.Jsoup;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Component
/**
 * 文本规范化工具类。
 * 这里负责把标题、正文等文本清洗成更稳定的形式，方便去重、聚类和关键词提取。
 */
public class TextNormalizer {

    private static final Pattern BRACKET_NOISE = Pattern.compile("[\\[【(（].{0,8}?(快讯|组图|视频|图集|直播|更新|专题).{0,8}?[\\]】)）]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern SITE_SUFFIX = Pattern.compile("\\s*[-|｜丨_].{1,18}$");

    /**
     * 规范化新闻标题。
     * 处理步骤包括：
     * 1. 做 Unicode 归一化，避免全角半角差异影响去重。
     * 2. 去掉快讯、图集、专题等噪声词。
     * 3. 去掉新闻站点常见的尾缀。
     * 4. 折叠多余空白，得到更稳定的标题。
     *
     * @param title 原始标题
     * @return 规范化后的标题；如果原值为空，则返回空字符串
     */
    public String normalizeTitle(String title) {
        if (!StringUtils.hasText(title)) {
            return "";
        }
        // 统一字符宽度和兼容字符，降低同一标题的表现差异。
        String normalized = Normalizer.normalize(title, Normalizer.Form.NFKC);
        // 去掉快讯、直播、图集等对语义贡献较小的噪声标签。
        normalized = BRACKET_NOISE.matcher(normalized).replaceAll(" ");
        // 去掉类似“ - 某某新闻网”这样的站点尾缀。
        normalized = SITE_SUFFIX.matcher(normalized).replaceAll("");
        // 补充处理常见的前缀标签。
        normalized = normalized.replace("快讯：", "")
                .replace("快讯:", "")
                .replace("独家：", "")
                .replace("独家:", "");
        // 把连续空白压缩成一个空格，避免因为格式差异导致标题不同。
        normalized = WHITESPACE.matcher(normalized).replaceAll(" ").trim();
        return normalized;
    }

    /**
     * 规范化正文内容。
     * 这里主要做两件事：去 HTML 标签，以及统一空白字符。
     *
     * @param content 原始正文或摘要
     * @return 适合规则处理和模型输入的纯文本内容
     */
    public String normalizeContent(String content) {
        if (!StringUtils.hasText(content)) {
            return "";
        }
        // 把 HTML 文本转成纯文字，避免标签噪声影响后续处理。
        String text = Jsoup.parse(content).text();
        // 再次做字符归一化，减少不同编码形式带来的差异。
        text = Normalizer.normalize(text, Normalizer.Form.NFKC);
        return WHITESPACE.matcher(text).replaceAll(" ").trim();
    }

    /**
     * 对分类字段做兜底处理。
     *
     * @param category 原始分类
     * @return 非空的分类值
     */
    public String safeCategory(String category) {
        if (!StringUtils.hasText(category)) {
            return "未分类";
        }
        return WHITESPACE.matcher(category).replaceAll(" ").trim();
    }

    /**
     * 计算字符串的 SHA-256 哈希值。
     * 主要用于标题哈希和 URL 哈希，便于高效去重。
     *
     * @param value 待计算的原始字符串
     * @return 64 位十六进制哈希字符串
     */
    public String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256 哈希算法。", e);
        }
    }

    /**
     * 从文本中提取关键词集合。
     * 对中文会额外切出双字片段，提升相似度计算时对中文标题的识别效果。
     *
     * @param text 待提取的文本
     * @return 去重后的关键词集合
     */
    public Set<String> extractKeywords(String text) {
        String normalized = normalizeTitle(text).toLowerCase(Locale.ROOT);
        Set<String> keywords = new LinkedHashSet<>();
        for (String token : normalized.split("[^\\p{IsAlphabetic}\\p{IsDigit}\\p{IsIdeographic}]+")) {
            if (token.length() >= 2) {
                keywords.add(token);
                // 对中文长词继续拆成双字片段，解决中文没有天然空格分词的问题。
                if (containsIdeographic(token) && token.length() > 2) {
                    keywords.addAll(toCharacterBigrams(token));
                }
            }
        }
        if (keywords.isEmpty()) {
            // 如果没有分出稳定 token，就退化为纯字符双字切分，尽量保证后续相似度可用。
            for (String gram : toCharacterBigrams(normalized)) {
                if (gram.length() >= 2) {
                    keywords.add(gram);
                }
            }
        }
        return keywords;
    }

    /**
     * 从关键词集合中取出长度优先的前 N 个关键词。
     *
     * @param text  待提取文本
     * @param limit 最多返回多少个关键词
     * @return 排序后的关键词列表
     */
    public List<String> topKeywords(String text, int limit) {
        return extractKeywords(text).stream()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .limit(limit)
                .toList();
    }

    /**
     * 为发布时间做兜底。
     * 如果外部源没有提供时间，就用当前时间补齐，防止后续聚类和排序出现空值问题。
     *
     * @param publishedAt 原始发布时间
     * @return 一定非空的发布时间
     */
    public LocalDateTime coalescePublishedAt(LocalDateTime publishedAt) {
        return publishedAt != null ? publishedAt : LocalDateTime.now();
    }

    /**
     * 把一段文本切成连续双字片段。
     *
     * @param text 原始文本
     * @return 双字片段列表
     */
    private List<String> toCharacterBigrams(String text) {
        List<String> grams = new ArrayList<>();
        String compact = text.replace(" ", "");
        for (int i = 0; i < compact.length() - 1; i++) {
            grams.add(compact.substring(i, i + 2));
        }
        return grams;
    }

    /**
     * 判断文本中是否包含中文字符。
     *
     * @param text 待判断文本
     * @return 包含中文返回 true，否则返回 false
     */
    private boolean containsIdeographic(String text) {
        return text.codePoints().anyMatch(codePoint -> Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN);
    }
}
