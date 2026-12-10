package com.intern.backed.contract;

import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 合同审查图状态：条款切分 → 逐条比对 → 差异报告 */
public class ContractState extends AgentState {
    public ContractState(Map<String, Object> initData) {
        super(initData);
    }

    public static final String STANDARD = "standard";
    public static final String CONTRACT = "contract";
    public static final String CLAUSES = "clauses";
    public static final String FINDINGS = "findings";
    public static final String REPORT = "report";
    public static final String STEPS = "steps";
    public static final String ERROR = "error";

    public static final Map<String, Channel<?>> SCHEMA = Map.ofEntries(
            Map.entry(STANDARD, Channels.base(() -> "")),
            Map.entry(CONTRACT, Channels.base(() -> "")),
            Map.entry(CLAUSES, Channels.<List<String>>base(() -> List.of())),
            Map.entry(FINDINGS, Channels.<List<Map<String, Object>>>base(() -> List.of())),
            Map.entry(REPORT, Channels.<Map<String, Object>>base(() -> Map.of())),
            Map.entry(STEPS, Channels.<List<Map<String, Object>>>base(() -> List.of())),
            Map.entry(ERROR, Channels.base(() -> ""))
    );

    public String standard() { return this.<String>value(STANDARD).orElse(""); }
    public String contract() { return this.<String>value(CONTRACT).orElse(""); }
    public List<String> clauses() { return this.<List<String>>value(CLAUSES).orElse(List.of()); }
    public List<Map<String, Object>> findings() {
        return this.<List<Map<String, Object>>>value(FINDINGS).orElse(List.of());
    }
    public Map<String, Object> report() {
        return this.<Map<String, Object>>value(REPORT).orElse(Map.of());
    }
    public List<Map<String, Object>> steps() {
        return this.<List<Map<String, Object>>>value(STEPS).orElse(List.of());
    }
    public String error() { return this.<String>value(ERROR).orElse(""); }

    public List<Map<String, Object>> appendStep(String node, String status, String detail) {
        List<Map<String, Object>> next = new ArrayList<>(steps());
        next.add(Map.of("node", node, "status", status, "detail", detail,
                "ts", System.currentTimeMillis()));
        return next;
    }
}