package com.leisure.mianshiya.config;

import org.apache.http.HttpHost;
import org.elasticsearch.client.RestClient;
import org.elasticsearch.client.RestHighLevelClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Elasticsearch 高阶客户端装配。
 * <p>
 * 注意：不能依赖 Spring Boot 自动配置 + {@code @ConditionalOnBean} 的组合——
 * {@code @ConditionalOnBean} 用在普通 {@code @Service} 上时，条件评估发生在自动配置
 * bean 注册之前，永远为 false，导致 RAG 服务永远装配不上（本次排查的根因）。
 * 这里改为项目自己声明客户端 bean：创建客户端不会主动建连，ES 未启动时也不影响应用起来，
 * RAG 检索失败由 RagRetrievalService 内部 try-catch 降级兜底。
 */
@Configuration
public class ElasticsearchClientConfig {

    @Value("${spring.elasticsearch.rest.uris:http://localhost:9200}")
    private String uris;

    @Bean(destroyMethod = "close")
    public RestHighLevelClient restHighLevelClient() {
        String[] hosts = uris.split(",");
        HttpHost[] httpHosts = new HttpHost[hosts.length];
        for (int i = 0; i < hosts.length; i++) {
            httpHosts[i] = HttpHost.create(hosts[i].trim());
        }
        return new RestHighLevelClient(RestClient.builder(httpHosts));
    }
}
