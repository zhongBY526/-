package com.intern.backed.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SessionCreateRequest(
        @Size(max = 128, message = "标题不能超过 128 字") String title,
        @NotBlank(message = "scene 不能为空")
        @Pattern(regexp = "CHAT|RAG", message = "scene 仅支持 CHAT/RAG") String scene,
        @Size(max = 10, message = "一次最多选择 10 个知识库")
        List<@Positive(message = "kbId 必须为正整数") Long> kbIds
) {}