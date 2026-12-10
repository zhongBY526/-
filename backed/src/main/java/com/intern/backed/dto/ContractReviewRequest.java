package com.intern.backed.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ContractReviewRequest(
        @NotBlank(message = "标准条款不能为空")
        @Size(max = 4000, message = "标准条款不能超过 4000 字") String standard,
        @NotBlank(message = "待审合同不能为空")
        @Size(max = 8000, message = "待审合同不能超过 8000 字") String contract
) {}