package com.intern.backed.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SessionRenameRequest(
        @NotBlank(message = "标题不能为空")
        @Size(max = 128, message = "标题不能超过 128 字") String title
) {}