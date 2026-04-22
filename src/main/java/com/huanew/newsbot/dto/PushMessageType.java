package com.huanew.newsbot.dto;

/**
 * 推送消息类型。
 */
public enum PushMessageType {
    MARKDOWN("markdown");

    private final String wireValue;

    PushMessageType(String wireValue) {
        this.wireValue = wireValue;
    }

    public String wireValue() {
        return wireValue;
    }
}
