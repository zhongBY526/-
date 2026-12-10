package com.intern.backed.template;

import java.time.LocalDateTime;
import java.util.List;

public record PromptTemplate(
        long id,
        String name,
        String scene,
        String content,
        List<String> variables,
        int version,
        boolean enabled,
        long createdBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {}