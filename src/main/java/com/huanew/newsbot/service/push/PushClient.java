package com.huanew.newsbot.service.push;

import com.huanew.newsbot.dto.PushMessage;

/**
 * 推送客户端统一接口。
 * 业务层只依赖这个抽象，不依赖具体的企业微信、PushPlus 等实现。
 */
public interface PushClient {

    /**
     * 发送一条推送消息。
     *
     * @param pushMessage 待发送的推送消息
     */
    void push(PushMessage pushMessage);
}
