package com.huanew.newsbot.util;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Component
/**
 * URL 规范化工具类。
 * 目标是把同一条新闻在不同参数形式下的链接尽量归一到统一表达，方便做 URL 去重。
 */
public class UrlNormalizer {

    /**
     * 规范化 URL。
     * 处理步骤包括：
     * 1. 统一协议和主机名大小写。
     * 2. 处理空路径。
     * 3. 清理常见追踪参数。
     * 4. 对剩余参数按键名排序，确保相同语义的 URL 有相同结果。
     *
     * @param rawUrl 原始链接
     * @return 规范化后的链接；如果输入为空则返回空字符串
     */
    public String normalize(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            return "";
        }
        try {
            URI uri = new URI(rawUrl.trim());
            // 协议默认兜底为 https，避免缺省协议导致 hash 不一致。
            String scheme = uri.getScheme() == null ? "https" : uri.getScheme().toLowerCase(Locale.ROOT);
            // 主机名转小写，避免大小写差异。
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
            // 路径为空时统一成根路径。
            String path = uri.getPath() == null || uri.getPath().isBlank() ? "/" : uri.getPath();
            // 统一 query 部分，去掉追踪参数并排序。
            String query = normalizeQuery(uri.getQuery());
            return new URI(scheme, null, host, uri.getPort(), path, query, null).toString();
        } catch (URISyntaxException ex) {
            // 如果链接本身不符合 URI 语法，就回退到原始字符串，避免整个处理链路报错。
            return rawUrl.trim();
        }
    }

    /**
     * 规范化 query 参数。
     *
     * @param rawQuery 原始 query 串
     * @return 清洗并排序后的 query 串；如果没有有效参数则返回 null
     */
    private String normalizeQuery(String rawQuery) {
        if (!StringUtils.hasText(rawQuery)) {
            return null;
        }
        Map<String, String> filtered = Arrays.stream(rawQuery.split("&"))
                .map(part -> part.split("=", 2))
                .filter(parts -> parts.length > 0)
                // 去掉 utm、spm 等常见统计追踪参数。
                .filter(parts -> !isTrackingParam(parts[0]))
                .collect(Collectors.toMap(
                        parts -> parts[0].toLowerCase(Locale.ROOT),
                        parts -> parts.length > 1 ? parts[1] : "",
                        (left, right) -> left,
                        TreeMap::new
                ));
        if (filtered.isEmpty()) {
            return null;
        }
        return filtered.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&"));
    }

    /**
     * 判断某个 query 参数是不是追踪参数。
     *
     * @param name 参数名
     * @return 如果是追踪参数则返回 true
     */
    private boolean isTrackingParam(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.startsWith("utm_")
                || lower.equals("spm")
                || lower.equals("from")
                || lower.equals("source")
                || lower.equals("ref")
                || lower.equals("fbclid");
    }
}
