package com.huanew.newsbot.service.push;

import com.huanew.newsbot.config.PushProperties;
import com.huanew.newsbot.dto.PushMessage;
import com.huanew.newsbot.dto.PushMessageType;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 企业微信机器人推送测试。
 */
class WeComWebhookPushClientTest {

    @Test
    void shouldSendMarkdownPayload() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(200).setBody("{\"errcode\":0}"));
            server.start();

            PushProperties properties = new PushProperties();
            properties.setEnabled(true);
            properties.setWebhookUrl(server.url("/wecom").toString());
            WeComWebhookPushClient client = new WeComWebhookPushClient(properties, RestClient.builder());

            client.push(new PushMessage("wecom", "新闻总览", PushMessageType.MARKDOWN, "# 测试消息"));

            RecordedRequest request = server.takeRequest();
            String body = request.getBody().readUtf8();
            assertThat(body).contains("\"msgtype\":\"markdown\"");
            assertThat(body).contains("\"content\":\"# 测试消息\"");
        }
    }
}
