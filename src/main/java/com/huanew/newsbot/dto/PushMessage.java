package com.huanew.newsbot.dto;

/**
 * 统一的推送消息对象。
 *
 * @param channel     推送渠道标识
 * @param title       消息标题
 * @param messageType 消息类型
 * @param content     消息正文
 */
public record PushMessage(
        String channel,
        String title,
        PushMessageType messageType,
        String content
) {
}
