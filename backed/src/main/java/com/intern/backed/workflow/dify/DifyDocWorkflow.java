package com.intern.backed.workflow.dify;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intern.backed.workflow.DocWorkflowEngine;
import com.intern.backed.workflow.DocWorkflowState;
import com.intern.backed.workflow.skill.OfficialDocFormatSkill;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 私有 Dify Workflow 引擎适配器。
 * Dify 侧负责：意图分类(LLM) → 条件分支 → 知识检索 / HTTP 时间工具 → 生成 → 结束。
 * 应用侧负责：人工确认状态机（Dify 1.18 无原生人工审核节点）、格式校验兜底、落库与 traceId。
 */
@Slf4j
@Component
public class DifyDocWorkflow implements DocWorkflowEngine {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final OfficialDocFormatSkill formatSkill;
    private final String apiKey;
    private final DifyWorkflowClient client;

    public DifyDocWorkflow(OfficialDocFormatSkill formatSkill,
                           @Value("${rag.dify.base-url}") String baseUrl,
                           @Value("${rag.dify.api-key:}") String apiKey,
                           @Value("${rag.dify.timeout:180s}") Duration timeout) {
        this.formatSkill = formatSkill;
        this.apiKey = apiKey;
        this.client = new DifyWorkflowClient(baseUrl, apiKey, timeout);
    }

    /** 未配置应用级 Key 时不可用，由 WorkflowEngineConfig 降级到本地 langgraph4j 图 */
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public DocWorkflowState run(String question, List<Long> kbIds) {
        String kbIdStr = String.join(",", kbIds.stream().map(String::valueOf).toList());
        DifyWorkflowClient.DifyRunResult result = client.run(
                Map.of("question", question, "kb_ids", kbIdStr), "intern-workflow");

        List<Map<String, Object>> steps = new ArrayList<>();
        if (!result.ok()) {
            steps.add(step("difyWorkflow", "error", result.error()));
            return new DocWorkflowState(Map.of(
                    DocWorkflowState.QUESTION, question,
                    DocWorkflowState.KB_IDS, kbIds,
                    DocWorkflowState.ERROR, result.error(),
                    DocWorkflowState.STEPS, steps));
        }

        JsonNode outputs = result.outputs();
        String intent = normalizeIntent(outputs.path("intent").asText("QA"));
        String draft = outputs.path("draft").asText("");
        List<Map<String, Object>> sources = mapSources(outputs.path("sources"));
        Map<String, Object> formatReport = readMap(outputs.path("format_report").asText(""));

        steps.add(step("difyWorkflow", "ok",
                "runId=" + result.runId() + ", 耗时=" + result.elapsedMs()
                        + "ms, tokens=" + result.totalTokens()));

        // Dify 未产出格式报告时，用本地 Skill 兜底，保证公文任务始终有校验结论
        if ("DRAFT".equals(intent) && formatReport.isEmpty()) {
            formatReport = formatSkill.checkAsMap(draft);
            steps.add(step("formatCheckFallback", "ok", "Dify 未返回格式报告，本地 Skill 兜底"));
        }

        return new DocWorkflowState(Map.of(
                DocWorkflowState.QUESTION, question,
                DocWorkflowState.KB_IDS, kbIds,
                DocWorkflowState.INTENT, intent,
                DocWorkflowState.DRAFT, draft,
                DocWorkflowState.SOURCES, sources,
                DocWorkflowState.FORMAT_REPORT, formatReport,
                DocWorkflowState.STEPS, steps));
    }

    private static Map<String, Object> step(String node, String status, String detail) {
        return Map.of("node", node, "status", status, "detail", detail, "ts", System.currentTimeMillis());
    }

    /** 小模型常输出「标签：QA」这类前缀，按关键词归一化，避免下游状态判断失配 */
    private static String normalizeIntent(String raw) {
        if (raw == null) {
            return "QA";
        }
        if (raw.contains("DRAFT")) {
            return "DRAFT";
        }
        if (raw.contains("CHAT")) {
            return "CHAT";
        }
        return "QA";
    }

    /**
     * Dify 知识检索输出的是 {title, content, metadata{document_name, segment_position, score}}，
     * 前端与导出用的是 {file_name, chunk_index, text, score}，这里做契约转换。
     * 已是本地格式的数组直接透传，便于两种引擎共用同一前端。
     */
    private List<Map<String, Object>> mapSources(JsonNode node) {
        JsonNode arr = node;
        if (!arr.isArray()) {
            String text = arr.asText("");
            if (text.isBlank()) {
                return List.of();
            }
            try {
                arr = objectMapper.readTree(text);
            } catch (Exception e) {
                log.warn("Dify sources 解析失败: {}", e.getMessage());
                return List.of();
            }
        }
        if (!arr.isArray()) {
            return List.of();
        }
        List<Map<String, Object>> mapped = new ArrayList<>();
        int index = 1;
        for (JsonNode item : arr) {
            if (item.has("file_name")) {
                mapped.add(objectMapper.convertValue(item, new TypeReference<Map<String, Object>>() {}));
                index++;
                continue;
            }
            JsonNode meta = item.path("metadata");
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("index", index++);
            row.put("file_name", meta.path("document_name").asText(item.path("title").asText("未知文档")));
            row.put("chunk_index", String.valueOf(meta.path("segment_position").asInt(1) - 1));
            row.put("text", item.path("content").asText(""));
            row.put("score", meta.path("score").asDouble(0));
            row.put("score_type", "rerank");
            mapped.add(row);
        }
        return mapped;
    }

    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            log.warn("Dify format_report 解析失败: {}", e.getMessage());
            return Map.of();
        }
    }
}