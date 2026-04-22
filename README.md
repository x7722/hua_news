# AI 新闻整理与微信推送系统 MVP

这是一个基于 `Spring Boot 3 + MySQL + Flyway + Rome + llama-server` 的本地新闻整理 MVP。系统会按小时抓取 RSS 新闻，完成清洗、去重、事件聚类、调用本地 Gemma 模型生成结构化摘要，并将事件简报推送到企业微信群机器人。

## 项目结构

```text
src/main/java/com/huanew/newsbot
├── common
├── config
├── controller
├── dto
├── entity
├── repository
├── scheduler
├── service
│   ├── cleaner
│   ├── cluster
│   ├── collector
│   ├── dedup
│   ├── digest
│   ├── llm
│   └── push
└── util
```

## 运行要求

- JDK 17
- Maven 3.8+
- MySQL 8
- 本地 `llama-server.exe`
- 可选：企业微信群机器人 webhook

## 1. 初始化数据库

创建数据库：

```sql
CREATE DATABASE newsbot DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

应用启动时会自动执行 Flyway 迁移。当前迁移对应的核心 SQL 如下：

```sql
CREATE TABLE news_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    source VARCHAR(100) NOT NULL,
    title VARCHAR(500) NOT NULL,
    normalized_title VARCHAR(500) NOT NULL,
    normalized_title_hash VARCHAR(64) NOT NULL,
    url VARCHAR(1000) NOT NULL,
    normalized_url_hash VARCHAR(64) NOT NULL,
    content TEXT NULL,
    published_at TIMESTAMP NULL,
    category VARCHAR(100) NULL,
    status VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE news_event (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_title VARCHAR(500) NOT NULL,
    event_summary TEXT NULL,
    category VARCHAR(100) NULL,
    tags TEXT NULL,
    importance_score INT NULL,
    source_count INT NOT NULL DEFAULT 1,
    published_at_min TIMESTAMP NULL,
    published_at_max TIMESTAMP NULL,
    push_status VARCHAR(40) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE news_event_item (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    news_item_id BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE push_log (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    push_channel VARCHAR(50) NOT NULL,
    push_content TEXT NULL,
    push_result TEXT NULL,
    pushed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```

## 2. 启动 llama-server

当前项目默认直连 OpenAI 风格接口的 `llama-server`。下面是基于你本机路径的示例命令：

```powershell
  .\llama-server.exe -m Gemma-4-E4B-Uncensored-HauhauCS-Aggressive-Q6_K_P.gguf   --mmproj mmproj-Gemma-4-E4B-Uncensored-HauhauCS-Aggressive-f16.gguf  -ngl 42 --port 8888

```

如果你后续切换模型，只需要修改 `application.yml` 中的 `llama.model` 和启动参数。

## 3. 修改配置

编辑 [src/main/resources/application.yml](C:/app/developer/my/HuaNew/src/main/resources/application.yml)：

- `spring.datasource.*`：改成你的 MySQL 地址和账号。
- `news.sources`：填写真实 RSS 地址。
- `llama.base-url`：默认 `http://localhost:8080`。
- `push.enabled`：联通企业微信后改为 `true`。
- `push.webhook-url`：改为企业微信群机器人 webhook。

## 4. 启动项目

```powershell
mvn spring-boot:run
```

默认能力：

- 健康检查：`GET /api/health`
- 手动跑一轮：`POST /api/jobs/news-digest/run`
- 定时任务：每小时整点自动执行

## 5. 处理链路

```text
RSS 抓取
-> 标题/URL/正文清洗
-> 同源 URL/标题/相似标题去重
-> 6 小时窗口内简单事件聚类
-> llama-server 生成 JSON 摘要/标签/分类/重要性
-> 生成每小时事件简报
-> 企业微信群机器人推送
```

## 6. 测试

```powershell
mvn test
```

测试覆盖：

- 标题、URL、内容清洗
- 相似度计算
- 聚类基础行为
- LLM JSON 解析
- 简报格式
- RSS -> 聚类 -> LLM -> 推送 的集成流程

## 7. 后续扩展建议

- 增加网页抓取实现
- 为 `PushClient` 扩展 PushPlus / Server 酱
- 为 `LlmClient` 增加 Ollama 适配器
- 增强跨来源事件聚类
- 增加后台管理和多用户订阅
