package com.intern.backed.session;

import java.time.LocalDateTime;
import java.util.List;

public record ChatSession(
        long id,
        long userId,
        String title,
        String scene,
        String memoryId,
        List<Long> kbIds,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static final String CHAT = "CHAT";
    public static final String RAG = "RAG";
}