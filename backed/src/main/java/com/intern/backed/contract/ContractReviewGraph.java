package com.intern.backed.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.openai.OpenAiChatModel;
import lombok.extern.slf4j.Slf4j;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * W6 LangGraph 示例：合同审查三节点图 START → split → compare → report → END。
 * split / report 用确定性规则（可复现、零成本），compare 调私有 vLLM 逐条比对；
 * 单条比对失败只降级该条结论，不中断整张图。
 */
@Slf4j
@Component
public class ContractReviewGraph {

    /** 按「第X条」「1.」「一、」等条款起始标记切分，避免把整份合同塞进一次上下文 */
    private static final Pattern CLAUSE_START =
            Pattern.compile("(?m)^\\s*(第[一二三四五六七八九十百零\\d]+条|\\d+[.、]|[一二三四五六七八九十]+[、.])");
    private static final int MAX_CLAUSES = 8;

    private final OpenAiChatModel jsonChatModel;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CompiledGraph<ContractState> graph;

    public ContractReviewGraph(@Qualifier("openAiJsonChatModel") OpenAiChatModel jsonChatModel)
            throws GraphStateException {
        this.jsonChatModel = jsonChatModel;
        var workflow = new StateGraph<>(ContractState.SCHEMA, ContractState::new);
        workflow.addNode("split", node_async(this::split));
        workflow.addNode("compare", node_async(this::compare));
        workflow.addNode("report", node_async(this::report));
        workflow.addEdge(START, "split");
        workflow.addEdge("split", "compare");
        workflow.addEdge("compare", "report");
        workflow.addEdge("report", END);
        this.graph = workflow.compile();
    }

    public ContractState run(String standard, String contract) {
        return graph.invoke(Map.of(ContractState.STANDARD, standard, ContractState.CONTRACT, contract),
                RunnableConfig.builder().build()).orElseThrow();
    }

    /** 节点 1：条款切分 */
    private Map<String, Object> split(ContractState state) {
        List<String> clauses = new ArrayList<>();
        var matcher = CLAUSE_START.matcher(state.contract());
        List<Integer> starts = new ArrayList<>();
        while (matcher.find()) {
            starts.add(matcher.start());
        }
        if (starts.isEmpty()) {
            // 没有条款标记时按空行分段兜底
            clauses.addAll(Arrays.stream(state.contract().split("\\n\\s*\\n"))
                    .map(String::trim).filter(s -> !s.isBlank()).toList());
        } else {
            for (int i = 0; i < starts.size(); i++) {
                int end = i + 1 < starts.size() ? starts.get(i + 1) : state.contract().length();
                String clause = state.contract().substring(starts.get(i), end).trim();
                if (!clause.isBlank()) {
                    clauses.add(clause);
                }
            }
        }
        boolean truncated = clauses.size() > MAX_CLAUSES;
        if (truncated) {
            clauses = clauses.subList(0, MAX_CLAUSES);
        }
        String detail = "切分出 " + clauses.size() + " 条" + (truncated ? "（超上限已截断）" : "");
        log.info("contract split: {}", detail);
        return Map.of(ContractState.CLAUSES, clauses,
                ContractState.STEPS, state.appendStep("split", clauses.isEmpty() ? "error" : "ok", detail));
    }

    /** 节点 2：逐条比对（私有模型），单条失败降级为 UNKNOWN */
    private Map<String, Object> compare(ContractState state) {
        List<Map<String, Object>> findings = new ArrayList<>();
        int failed = 0;
        for (int i = 0; i < state.clauses().size(); i++) {
            String clause = state.clauses().get(i);
            String prompt = """
                    你是合同审查助手。对照标准条款，判断待审条款是否存在偏离。
                    只输出 JSON：{"risk":"HIGH|MEDIUM|LOW|NONE","issue":"偏离点，无偏离填无","suggestion":"修改建议，无偏离填无"}
                    风险判定：HIGH=权利义务实质失衡或违反标准；MEDIUM=表述不严谨可能产生歧义；LOW=文字性差异；NONE=一致。
                    标准条款：
                    %s
                    待审条款：
                    %s
                    """.formatted(state.standard(), clause);
            String risk = "UNKNOWN";
            String issue = "模型比对失败，需人工复核";
            String suggestion = "人工复核该条款";
            try {
                JsonNode node = objectMapper.readTree(jsonChatModel.chat(prompt));
                risk = node.path("risk").asText("UNKNOWN");
                issue = node.path("issue").asText("无");
                suggestion = node.path("suggestion").asText("无");
            } catch (Exception e) {
                failed++;
                log.warn("contract compare 第 {} 条失败: {}", i + 1, e.getMessage());
            }
            findings.add(Map.of("index", i + 1, "clause", clause, "risk", risk,
                    "issue", issue, "suggestion", suggestion));
        }
        String status = failed == 0 ? "ok" : (failed == findings.size() ? "error" : "fallback");
        return Map.of(ContractState.FINDINGS, findings,
                ContractState.STEPS, state.appendStep("compare", status,
                        "比对 " + findings.size() + " 条，失败 " + failed + " 条"));
    }

    /** 节点 3：差异报告（确定性聚合，便于复现与打分） */
    private Map<String, Object> report(ContractState state) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String level : List.of("HIGH", "MEDIUM", "LOW", "NONE", "UNKNOWN")) {
            counts.put(level, 0);
        }
        for (Map<String, Object> f : state.findings()) {
            String risk = String.valueOf(f.get("risk"));
            counts.merge(counts.containsKey(risk) ? risk : "UNKNOWN", 1, Integer::sum);
        }
        String overall = counts.get("HIGH") > 0 ? "HIGH"
                : counts.get("MEDIUM") > 0 ? "MEDIUM"
                : counts.get("UNKNOWN") > 0 ? "UNKNOWN"
                : counts.get("LOW") > 0 ? "LOW" : "NONE";
        int score = Math.max(0, 100 - counts.get("HIGH") * 30 - counts.get("MEDIUM") * 15
                - counts.get("LOW") * 5 - counts.get("UNKNOWN") * 10);

        StringBuilder md = new StringBuilder("# 合同审查差异报告\n\n");
        md.append("- 总体风险：**").append(overall).append("**　合规分：").append(score).append("/100\n");
        md.append("- 条款数：").append(state.findings().size()).append("　")
                .append("HIGH ").append(counts.get("HIGH")).append(" / MEDIUM ").append(counts.get("MEDIUM"))
                .append(" / LOW ").append(counts.get("LOW")).append(" / NONE ").append(counts.get("NONE"))
                .append(" / UNKNOWN ").append(counts.get("UNKNOWN")).append("\n\n");
        for (Map<String, Object> f : state.findings()) {
            md.append("## 条款 ").append(f.get("index")).append("　[").append(f.get("risk")).append("]\n")
                    .append("> ").append(String.valueOf(f.get("clause")).replace("\n", "\n> ")).append("\n\n")
                    .append("- 偏离点：").append(f.get("issue")).append("\n")
                    .append("- 建议：").append(f.get("suggestion")).append("\n\n");
        }
        Map<String, Object> report = Map.of("overallRisk", overall, "score", score,
                "counts", counts, "markdown", md.toString());
        return Map.of(ContractState.REPORT, report,
                ContractState.STEPS, state.appendStep("report", "ok",
                        "总体风险=" + overall + ", 合规分=" + score));
    }
}