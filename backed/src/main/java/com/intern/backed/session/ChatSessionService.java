package com.intern.backed.session;

import com.intern.backed.auth.User;
import com.intern.backed.common.ForbiddenException;
import com.intern.backed.common.PageResult;
import com.intern.backed.dto.SessionCreateRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * 会话与消息历史服务。
 * 归档（chat_message，只追加）与上下文窗口（ChatMemory，最近 10 条）分开：
 * 归档用于历史回看，窗口用于续聊；restore 把归档回灌进窗口，实现重启后历史会话可恢复。
 */
@Slf4j
@Service
public class ChatSessionService {
    private static final int WINDOW = 10;
    private final ChatSessionRepository repository;
    private final ChatMemoryProvider chatMemoryProvider;

    public ChatSessionService(ChatSessionRepository repository, ChatMemoryProvider chatMemoryProvider) {
        this.repository = repository;
        this.chatMemoryProvider = chatMemoryProvider;
    }

    public ChatSession create(User user, SessionCreateRequest request) {
        String title = request.title() == null || request.title().isBlank() ? "新会话" : request.title().trim();
        List<Long> kbIds = request.kbIds() == null ? List.of() : request.kbIds();
        String memoryId = user.id() + ":" + UUID.randomUUID();
        long id = repository.insert(user.id(), title, request.scene(), memoryId, kbIds);
        return get(user, id);
    }

    public PageResult<ChatSession> page(User user, String scene, String keyword, long page, long size) {
        return repository.page(user.id(), user.isAdmin(), scene, keyword, page, size);
    }

    public ChatSession get(User user, long id) {
        ChatSession session = repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在: " + id));
        requireOwner(user, session);
        return session;
    }

    public ChatSession rename(User user, long id, String title) {
        get(user, id);
        repository.rename(id, title);
        return get(user, id);
    }

    /** 逻辑删除会话，同时清掉内存窗口，避免删掉的会话还能续聊 */
    @Transactional
    public void delete(User user, long id) {
        ChatSession session = get(user, id);
        repository.deleteById(id);
        chatMemoryProvider.get(session.memoryId()).clear();
    }

    public PageResult<SessionMessage> messages(User user, long id, long page, long size) {
        get(user, id);
        return repository.pageMessages(id, page, size);
    }

    /** 历史会话恢复：把最近 WINDOW 条归档消息回灌进 ChatMemory，之后可直接续聊 */
    public List<SessionMessage> restore(User user, long id) {
        ChatSession session = get(user, id);
        List<SessionMessage> recent = repository.recentMessages(id, WINDOW);
        ChatMemory memory = chatMemoryProvider.get(session.memoryId());
        memory.clear();
        for (SessionMessage m : recent) {
            memory.add(SessionMessage.USER.equals(m.role())
                    ? UserMessage.from(m.content())
                    : AiMessage.from(m.content()));
        }
        log.info("会话 {} 已恢复上下文, memoryId={}, 回灌 {} 条", id, session.memoryId(), recent.size());
        return recent;
    }

    /** 请求线程内调用：校验归属后落用户消息 */
    public void recordUserMessage(User user, long sessionId, String content, String traceId) {
        get(user, sessionId);
        repository.appendMessage(sessionId, SessionMessage.USER, content, null, traceId, 0, 0, 0);
    }

    /** SSE 回调线程内调用：UserContext 是 ThreadLocal，这里只用已校验过的 sessionId */
    public void recordAssistantMessage(long sessionId, String content, String sources, String traceId,
                                       int promptTokens, int completionTokens, long elapsedMs) {
        try {
            repository.appendMessage(sessionId, SessionMessage.ASSISTANT, content, sources,
                    traceId, promptTokens, completionTokens, elapsedMs);
        } catch (Exception e) {
            // 归档失败不能影响已经推送给用户的流式结果
            log.error("消息归档失败, sessionId={}, traceId={}", sessionId, traceId, e);
        }
    }

    private void requireOwner(User user, ChatSession session) {
        if (session.userId() != user.id() && !user.isAdmin()) {
            throw new ForbiddenException("无权访问他人的会话");
        }
    }
}