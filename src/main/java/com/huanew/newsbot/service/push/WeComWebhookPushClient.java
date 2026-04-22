package com.huanew.newsbot.service.push;

import com.huanew.newsbot.config.PushProperties;
import com.huanew.newsbot.dto.PushMessage;
import com.huanew.newsbot.dto.PushMessageType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Map;

@Component
@Slf4j
/**
 * 企业微信群机器人推送实现。
 * 把内部统一的 PushMessage 转换成企业微信机器人要求的 JSON 结构并发出去。
 */
public class WeComWebhookPushClient implements PushClient {

    private final PushProperties pushProperties;
    private final RestClient restClient;

    public WeComWebhookPushClient(PushProperties pushProperties, RestClient.Builder restClientBuilder) {
        this.pushProperties = pushProperties;
        this.restClient = restClientBuilder.build();
    }

    @Override
    public void push(PushMessage pushMessage) {
        if (!pushProperties.isEnabled()) {
            log.info("推送开关未开启，跳过发送消息：{}。", pushMessage.title());
            return;
        }
        if (pushMessage.messageType() != PushMessageType.MARKDOWN) {
            throw new IllegalArgumentException("当前企业微信机器人仅支持 markdown 推送。");
        }
        restClient.post()
                .uri(pushProperties.getWebhookUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "msgtype", pushMessage.messageType().wireValue(),
                        "markdown", Map.of("content", pushMessage.content())
                ))
                .retrieve()
                .toBodilessEntity();
        log.info("企业微信群机器人推送完成，消息标题：{}。", pushMessage.title());
    }
}
