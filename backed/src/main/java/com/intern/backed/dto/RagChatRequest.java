package com.intern.backed.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RagChatRequest(
        @NotBlank(message = "问题不能为空") String question,
        // 校验 List 本身用 @Size，校验元素用容器元素约束 List<@Positive Long>；
        // @Pattern 只支持 CharSequence，加在 List 上会抛 UnexpectedTypeException
        @Size(max = 10, message = "一次最多选择 10 个知识库")
        List<@Positive(message = "kbId 必须为正整数") Long> kbIds,
        // 可选：传入则把本轮问答落库到该会话，用于历史回看与上下文恢复
        @Positive(message = "sessionId 必须为正整数") Long sessionId
) {}