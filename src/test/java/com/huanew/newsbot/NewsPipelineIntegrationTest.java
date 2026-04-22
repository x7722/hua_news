package com.huanew.newsbot;

import com.huanew.newsbot.dto.PipelineRunResult;
import com.huanew.newsbot.entity.NewsEvent;
import com.huanew.newsbot.repository.NewsEventRepository;
import com.huanew.newsbot.repository.NewsItemRepository;
import com.huanew.newsbot.repository.PushLogRepository;
import com.huanew.newsbot.service.NewsPipelineService;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
/**
 * 新闻处理主链路集成测试。
 * 这里通过 MockWebServer 模拟 RSS 源、本地模型接口和企业微信回调，
 * 验证“采集 -> 去重 -> 聚类 -> 模型摘要 -> 推送落库”整条链路能否跑通。
 */
class NewsPipelineIntegrationTest {

    private static MockWebServer mockWebServer;

    @Autowired
    private NewsPipelineService newsPipelineService;

    @Autowired
    private NewsItemRepository newsItemRepository;

    @Autowired
    private NewsEventRepository newsEventRepository;

    @Autowired
    private PushLogRepository pushLogRepository;

    @BeforeAll
    static void beforeAll() throws IOException {
        // 启动一个本地模拟 HTTP 服务，把外部依赖都替换成可控响应，避免测试依赖真实网络环境。
        mockWebServer = new MockWebServer();
        mockWebServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath();
                if (path.startsWith("/rss/caixin")) {
                    // 模拟财新 RSS 返回一条芯片相关新闻。
                    return xmlResponse("""
                            <rss version="2.0"><channel><title>caixin</title>
                            <item><title>全球芯片市场需求回暖</title><link>https://caixin.example.com/a1</link><description>芯片订单恢复增长。</description><pubDate>Tue, 21 Apr 2026 10:00:00 +0800</pubDate></item>
                            </channel></rss>
                            """);
                }
                if (path.startsWith("/rss/reuters")) {
                    // 模拟路透 RSS 返回同一事件的另一条报道，用来验证聚类和多来源汇总。
                    return xmlResponse("""
                            <rss version="2.0"><channel><title>reuters</title>
                            <item><title>全球芯片市场需求回暖</title><link>https://reuters.example.com/b2</link><description>多家晶圆厂订单恢复。</description><pubDate>Tue, 21 Apr 2026 10:05:00 +0800</pubDate></item>
                            </channel></rss>
                            """);
                }
                if (path.startsWith("/v1/chat/completions")) {
                    // 模拟 llama-server 返回结构化 JSON，验证模型结果能被正确解析并写入事件。
                    return jsonResponse("""
                            {"choices":[{"message":{"content":"{\\"summary\\":\\"芯片产业链订单回升，市场景气度走强\\",\\"impact\\":\\"上游订单与景气度信号值得继续跟踪\\",\\"keywords\\":[\\"芯片\\",\\"市场\\"],\\"category\\":\\"科技\\",\\"importance\\":4}"}}]}
                            """);
                }
                if (path.startsWith("/wecom")) {
                    // 模拟企业微信群机器人返回成功，验证推送日志和事件状态更新。
                    return jsonResponse("{\"errcode\":0,\"errmsg\":\"ok\"}");
                }
                return new MockResponse().setResponseCode(404);
            }
        });
        mockWebServer.start();
    }

    @AfterAll
    static void afterAll() throws IOException {
        // 测试结束后关闭模拟服务，避免端口和资源泄漏。
        mockWebServer.shutdown();
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        // 把测试环境里所有外部地址重定向到 MockWebServer，确保集成测试完全可重复。
        String baseUrl = mockWebServer.url("/").toString();
        registry.add("news.sources[0].name", () -> "caixin");
        registry.add("news.sources[0].type", () -> "RSS");
        registry.add("news.sources[0].url", () -> baseUrl + "rss/caixin");
        registry.add("news.sources[0].enabled", () -> "true");
        registry.add("news.sources[1].name", () -> "reuters");
        registry.add("news.sources[1].type", () -> "RSS");
        registry.add("news.sources[1].url", () -> baseUrl + "rss/reuters");
        registry.add("news.sources[1].enabled", () -> "true");
        registry.add("llama.base-url", () -> baseUrl.substring(0, baseUrl.length() - 1));
        registry.add("push.webhook-url", () -> baseUrl + "wecom");
        registry.add("push.enabled", () -> "true");
    }

    @Test
    void shouldRunFullPipelineAndPersistDigestOutcome() {
        // 手动执行一轮新闻处理主流程。
        PipelineRunResult result = newsPipelineService.runHourlyDigest();

        // 校验采集、入库、聚类和推送的关键结果是否符合预期。
        assertThat(result.collectedCount()).isEqualTo(2);
        assertThat(result.duplicateCount()).isEqualTo(0);
        assertThat(newsItemRepository.count()).isEqualTo(2);
        assertThat(newsEventRepository.count()).isEqualTo(1);
        assertThat(pushLogRepository.count()).isEqualTo(3);

        // 再检查事件摘要、重要性和来源数，确认模型分析和聚合逻辑都已生效。
        NewsEvent event = newsEventRepository.findAll().get(0);
        assertThat(event.getEventSummary()).contains("芯片产业链订单回升");
        assertThat(event.getEventImpact()).contains("上游订单与景气度信号值得继续跟踪");
        assertThat(event.getImportanceScore()).isEqualTo(4);
        assertThat(event.getSourceCount()).isEqualTo(2);
    }

    private static MockResponse xmlResponse(String body) {
        // 构造 RSS 响应，方便复用。
        return new MockResponse()
                .setHeader("Content-Type", "application/rss+xml; charset=UTF-8")
                .setBody(body);
    }

    private static MockResponse jsonResponse(String body) {
        // 构造 JSON 响应，方便模拟模型服务和推送服务。
        return new MockResponse()
                .setHeader("Content-Type", "application/json")
                .setBody(body);
    }
}
