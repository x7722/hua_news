package com.huanew.newsbot.service.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.huanew.newsbot.config.LlamaProperties;
import com.huanew.newsbot.dto.EventLlmResponse;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * llama-server 客户端测试。
 */
class LlamaServerClientTest {

    @Test
    void shouldParseJsonWrappedInMarkdown() throws Exception {
        // 模拟模型把 JSON 包在 markdown 代码块中的情况。
        LlamaProperties properties = new LlamaProperties();
        LlamaServerClient client = new LlamaServerClient(properties, new ObjectMapper(), RestClient.builder());

        EventLlmResponse response = client.parseContent("""
                ```json
                {"summary":"一句话摘要","impact":"短期内影响市场情绪","keywords":["关税","美国"],"category":"国际","importance":4}
                ```
                """);

        // 校验解析结果仍然能正确取到结构化字段。
        assertThat(response.summary()).isEqualTo("一句话摘要");
        assertThat(response.impact()).isEqualTo("短期内影响市场情绪");
        assertThat(response.keywords()).containsExactly("关税", "美国");
        assertThat(response.category()).isEqualTo("国际");
        assertThat(response.importance()).isEqualTo(4);
    }
}
