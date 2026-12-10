package com.intern.backed.session;

import java.time.LocalDateTime;

/** 归档消息：只追加不改写，带 traceId 与 token 用量，供历史回看和评测复盘 */
public record SessionMessage(
        long id,
        long sessionId,
        String role,
        String content,
        String sources,
        String traceId,
        int promptTokens,
        int completionTokens,
        long elapsedMs,
        LocalDateTime createdAt
) {
    public static final String USER = "user";
    public static final String ASSISTANT = "assistant";
}