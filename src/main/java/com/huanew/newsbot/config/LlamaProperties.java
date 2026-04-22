package com.huanew.newsbot.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "llama")
@Getter
@Setter
/**
 * 本地 llama-server 调用配置。
 * 该配置决定模型服务的地址、模型名称、接口路径以及超时、采样参数。
 */
public class LlamaProperties {

    /** llama-server 的根地址。 */
    @NotBlank
    private String baseUrl = "http://localhost:8080";

    /** 模型名称或模型文件名。 */
    @NotBlank
    private String model = "gemma4";

    /** 聊天补全接口路径，默认走 OpenAI 兼容风格。 */
    @NotBlank
    private String chatPath = "/v1/chat/completions";

    /** 采样温度，越低输出越稳定。 */
    @Min(0)
    @Max(2)
    private double temperature = 0.1;

    /** 模型单次输出的最大 token 数。 */
    @Min(128)
    @Max(8192)
    private int maxTokens = 512;

    /** 连接和读取超时秒数。 */
    @Min(1)
    @Max(600)
    private int timeoutSeconds = 60;

}
