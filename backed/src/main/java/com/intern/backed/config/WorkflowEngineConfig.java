package com.intern.backed.config;

import com.intern.backed.workflow.DocWorkflow;
import com.intern.backed.workflow.DocWorkflowEngine;
import com.intern.backed.workflow.dify.DifyDocWorkflow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
public class WorkflowEngineConfig {
    /**
     * 引擎选择：dify = 私有 Dify Workflow（汇报主链路），langgraph = 本地 langgraph4j 图。
     * 选 dify 但未配置应用 Key 时降级到本地图，保证服务始终可跑（异常不中断）。
     */
    @Bean("activeWorkflowEngine")
    public DocWorkflowEngine activeWorkflowEngine(
            @Value("${rag.workflow.engine:dify}") String engine,
            DocWorkflow langGraphWorkflow,
            DifyDocWorkflow difyWorkflow) {
        if ("dify".equalsIgnoreCase(engine)) {
            if (difyWorkflow.isConfigured()) {
                log.info("工作流引擎 = 私有 Dify Workflow");
                return difyWorkflow;
            }
            log.warn("rag.workflow.engine=dify 但未配置 DIFY_WORKFLOW_API_KEY，降级为本地 langgraph4j 图");
        }
        log.info("工作流引擎 = 本地 langgraph4j 图");
        return langGraphWorkflow;
    }
}