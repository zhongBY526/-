package com.intern.backed.contract;

import com.intern.backed.common.ApiResponse;
import com.intern.backed.dto.ContractReviewRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "合同审查（LangGraph 示例）", description = "三节点图：条款切分 → 逐条比对（私有 vLLM）→ 差异报告")
@RestController
@RequestMapping("/api/contract")
public class ContractReviewController {
    private final ContractReviewGraph graph;

    public ContractReviewController(ContractReviewGraph graph) {
        this.graph = graph;
    }

    @Operation(summary = "合同审查", description = "返回 report（风险/合规分/Markdown）与 steps（节点轨迹）")
    @PostMapping("/review")
    public ApiResponse<Map<String, Object>> review(@Valid @RequestBody ContractReviewRequest request) {
        ContractState state = graph.run(request.standard(), request.contract());
        return new ApiResponse<>(200, "ok",
                Map.of("report", state.report(), "steps", state.steps(), "error", state.error()), null);
    }
}