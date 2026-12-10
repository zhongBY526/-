package com.intern.backed.session;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.intern.backed.common.PageResult;
import com.intern.backed.entity.ChatMessageEntity;
import com.intern.backed.entity.ChatSessionEntity;
import com.intern.backed.mapper.ChatMessageMapper;
import com.intern.backed.mapper.ChatSessionMapper;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Repository
public class ChatSessionRepository {
    private final ChatSessionMapper sessionMapper;
    private final ChatMessageMapper messageMapper;

    public ChatSessionRepository(ChatSessionMapper sessionMapper, ChatMessageMapper messageMapper) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
    }

    public long insert(long userId, String title, String scene, String memoryId, List<Long> kbIds) {
        ChatSessionEntity entity = new ChatSessionEntity();
        entity.setUserId(userId);
        entity.setTitle(title);
        entity.setScene(scene);
        entity.setMemoryId(memoryId);
        entity.setKbIds(String.join(",", kbIds.stream().map(String::valueOf).toList()));
        sessionMapper.insert(entity);
        return entity.getId();
    }

    public Optional<ChatSession> findById(long id) {
        return Optional.ofNullable(sessionMapper.selectById(id)).map(ChatSessionRepository::toDomain);
    }

    public Optional<ChatSession> findByMemoryId(String memoryId) {
        return Optional.ofNullable(sessionMapper.selectOne(Wrappers.<ChatSessionEntity>lambdaQuery()
                .eq(ChatSessionEntity::getMemoryId, memoryId))).map(ChatSessionRepository::toDomain);
    }

    public PageResult<ChatSession> page(long userId, boolean admin, String scene,
                                        String keyword, long page, long size) {
        Page<ChatSessionEntity> p = new Page<>(page, size);
        sessionMapper.selectPage(p, Wrappers.<ChatSessionEntity>lambdaQuery()
                .eq(!admin, ChatSessionEntity::getUserId, userId)
                .eq(scene != null && !scene.isBlank(), ChatSessionEntity::getScene, scene)
                .like(keyword != null && !keyword.isBlank(), ChatSessionEntity::getTitle, keyword)
                .orderByDesc(ChatSessionEntity::getUpdatedAt));
        return PageResult.of(p, p.getRecords().stream().map(ChatSessionRepository::toDomain).toList());
    }

    public void rename(long id, String title) {
        ChatSessionEntity entity = new ChatSessionEntity();
        entity.setId(id);
        entity.setTitle(title);
        sessionMapper.updateById(entity);
    }

    /** @TableLogic 生效：这里执行 UPDATE deleted=1，不是物理删除 */
    public void deleteById(long id) {
        sessionMapper.deleteById(id);
    }

    public long appendMessage(long sessionId, String role, String content, String sources,
                              String traceId, int promptTokens, int completionTokens, long elapsedMs) {
        ChatMessageEntity entity = new ChatMessageEntity();
        entity.setSessionId(sessionId);
        entity.setRole(role);
        entity.setContent(content);
        entity.setSources(sources);
        entity.setTraceId(traceId == null ? "" : traceId);
        entity.setPromptTokens(promptTokens);
        entity.setCompletionTokens(completionTokens);
        entity.setElapsedMs(elapsedMs);
        messageMapper.insert(entity);
        return entity.getId();
    }

    public PageResult<SessionMessage> pageMessages(long sessionId, long page, long size) {
        Page<ChatMessageEntity> p = new Page<>(page, size);
        messageMapper.selectPage(p, Wrappers.<ChatMessageEntity>lambdaQuery()
                .eq(ChatMessageEntity::getSessionId, sessionId)
                .orderByAsc(ChatMessageEntity::getId));
        return PageResult.of(p, p.getRecords().stream().map(ChatSessionRepository::toMessage).toList());
    }

    /** 取最近 limit 条并按时间正序返回，用于恢复上下文窗口 */
    public List<SessionMessage> recentMessages(long sessionId, int limit) {
        List<SessionMessage> desc = messageMapper.selectList(Wrappers.<ChatMessageEntity>lambdaQuery()
                        .eq(ChatMessageEntity::getSessionId, sessionId)
                        .orderByDesc(ChatMessageEntity::getId)
                        .last("LIMIT " + limit))
                .stream().map(ChatSessionRepository::toMessage).toList();
        return desc.stream().sorted(Comparator.comparingLong(SessionMessage::id)).toList();
    }

    public void deleteMessages(long sessionId) {
        messageMapper.delete(Wrappers.<ChatMessageEntity>lambdaQuery()
                .eq(ChatMessageEntity::getSessionId, sessionId));
    }

    private static ChatSession toDomain(ChatSessionEntity e) {
        String kbIds = e.getKbIds() == null ? "" : e.getKbIds();
        return new ChatSession(e.getId(), e.getUserId(), e.getTitle(), e.getScene(), e.getMemoryId(),
                kbIds.isBlank() ? List.of() : Arrays.stream(kbIds.split(",")).map(Long::valueOf).toList(),
                e.getCreatedAt(), e.getUpdatedAt());
    }

    private static SessionMessage toMessage(ChatMessageEntity e) {
        return new SessionMessage(e.getId(), e.getSessionId(), e.getRole(),
                e.getContent() == null ? "" : e.getContent(),
                e.getSources() == null ? "" : e.getSources(),
                e.getTraceId(),
                e.getPromptTokens() == null ? 0 : e.getPromptTokens(),
                e.getCompletionTokens() == null ? 0 : e.getCompletionTokens(),
                e.getElapsedMs() == null ? 0 : e.getElapsedMs(),
                e.getCreatedAt());
    }
}