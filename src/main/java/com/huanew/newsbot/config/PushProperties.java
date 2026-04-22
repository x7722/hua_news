package com.huanew.newsbot.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "push")
@Getter
@Setter
/**
 * 推送渠道配置。
 * 当前只实现企业微信群机器人，但保留了渠道类型字段，便于后续扩展。
 */
public class PushProperties {

    /** 推送渠道类型标识，例如 wecom。 */
    @NotBlank
    private String type = "wecom";

    /** 是否真的启用推送；本地调试时可关闭以免误发。 */
    private boolean enabled = false;

    /** 企业微信群机器人 webhook 地址。 */
    @NotBlank
    private String webhookUrl = "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=replace-me";

    /** 单条 markdown 消息的安全长度预算。 */
    @Min(500)
    @Max(4096)
    private int maxMarkdownChars = 3500;

}
