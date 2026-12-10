package com.intern.backed.config;

import com.intern.backed.retrieval.DashScopeScoringModel;
import com.intern.backed.retrieval.TeiScoringModel;
import dev.langchain4j.model.scoring.ScoringModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Slf4j
@Configuration
public class ScoringModelConfig {
    /**
     * 默认 tei：私有化 bge-reranker，内网无 Key。
     * dashscope 为公有云对照实现，需显式配置 provider 与 QWEN_API_KEY 才启用（私有化验收时不要用）。
     * none 或地址为空时不注册模型，检索链路通过 ObjectProvider 判空降级为 RRF 排序。
     */
    @Bean
    public ScoringModel scoringModel(
            @Value("${rag.rerank.provider:tei}") String provider,
            @Value("${rag.rerank.base-url:}") String baseUrl,
            @Value("${rag.rerank.api-key:}") String apiKey,
            @Value("${rag.rerank.model-name:}") String modelName,
            @Value("${rag.rerank.timeout:30s}") Duration timeout) {
        if ("none".equalsIgnoreCase(provider) || baseUrl == null || baseUrl.isBlank()) {
            log.info("rerank 未启用（provider={}），检索降级为 RRF 排序", provider);
            return null;
        }
        if ("dashscope".equalsIgnoreCase(provider)) {
            if (apiKey == null || apiKey.isBlank()) {
                log.warn("provider=dashscope 但未配置 QWEN_API_KEY，检索降级为 RRF 排序");
                return null;
            }
            log.info("注册公有云百炼 rerank: baseUrl={}, model={}", baseUrl, modelName);
            return new DashScopeScoringModel(baseUrl, apiKey, modelName, timeout);
        }
        log.info("注册私有 rerank(TEI): baseUrl={}", baseUrl);
        return new TeiScoringModel(baseUrl, timeout);
    }
}