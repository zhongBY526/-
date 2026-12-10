package com.intern.backed.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TemplateRequest(
        @NotBlank(message = "模板名不能为空")
        @Size(max = 128, message = "模板名不能超过 128 字") String name,
        @NotBlank(message = "scene 不能为空")
        @Pattern(regexp = "CHAT|EXTRACT|WORKFLOW", message = "scene 仅支持 CHAT/EXTRACT/WORKFLOW") String scene,
        @NotBlank(message = "模板内容不能为空")
        @Size(max = 8000, message = "模板内容不能超过 8000 字") String content,
        Boolean enabled
) {}