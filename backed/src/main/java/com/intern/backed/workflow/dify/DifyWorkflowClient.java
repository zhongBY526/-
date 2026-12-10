package com.intern.backed.workflow.dify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 私有 Dify Workflow 应用客户端（原生 API，不是 OpenAI 兼容协议）。
 * POST {base}/workflows/run，response_mode=blocking；Workflow 应用支持 blocking，Agent 应用不支持。
 * API Key 是应用级 app- 前缀，属内网凭据。
 */
@Slf4j
public class DifyWorkflowClient {

    private final String endpoint;
    private final String apiKey;
    private final Duration timeout;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public DifyWorkflowClient(String baseUrl, String apiKey, Duration timeout) {
        this.endpoint = baseUrl.replaceAll("/+$", "") + "/workflows/run";
        this.apiKey = apiKey;
        this.timeout = timeout;
    }

    public DifyRunResult run(Map<String, Object> inputs, String user) {
        try {
            Map<String, Object> body = Map.of(
                    "inputs", inputs,
                    "response_mode", "blocking",
                    "user", user);
            HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
            long start = System.nanoTime();
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;
            if (response.statusCode() != 200) {
                return DifyRunResult.failed("Dify HTTP " + response.statusCode() + ": "
                        + abbreviate(response.body()), elapsedMs);
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            String status = data.path("status").asText("");
            String runId = data.path("id").asText(root.path("workflow_run_id").asText(""));
            if (!"succeeded".equals(status)) {
                return DifyRunResult.failed("Dify 执行状态 " + status + ": "
                        + data.path("error").asText("未知错误"), elapsedMs);
            }
            log.info("Dify workflow 完成, runId={}, elapsedMs={}, totalTokens={}",
                    runId, elapsedMs, data.path("total_tokens").asInt(0));
            return new DifyRunResult(true, runId, data.path("outputs"), "", elapsedMs,
                    data.path("total_tokens").asInt(0));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return DifyRunResult.failed("Dify 调用被中断", 0);
        } catch (Exception e) {
            return DifyRunResult.failed("Dify 调用失败: " + e.getMessage(), 0);
        }
    }

    private static String abbreviate(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String oneLine = text.replaceAll("\\s+", " ");
        return oneLine.length() <= 300 ? oneLine : oneLine.substring(0, 300) + "...";
    }

    /** outputs 为 Dify 结束节点的输出对象；失败时 error 非空，由调用方收敛为 FAILED */
    public record DifyRunResult(boolean ok, String runId, JsonNode outputs, String error,
                                long elapsedMs, int totalTokens) {
        static DifyRunResult failed(String error, long elapsedMs) {
            return new DifyRunResult(false, "", null, error, elapsedMs, 0);
        }
    }
}