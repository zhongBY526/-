package com.intern.backed.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intern.backed.auth.User;
import com.intern.backed.auth.UserContext;
import com.intern.backed.common.ApiResponse;
import com.intern.backed.common.TraceIdFilter;
import com.intern.backed.dto.RagChatRequest;
import com.intern.backed.dto.RagResult;
import com.intern.backed.graph.RagWorkflow;
import com.intern.backed.kb.KbAccessService;
import com.intern.backed.session.ChatSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@Tag(name = "知识库问答", description = "混合检索 + 重排 + 可溯源问答，支持流式与会话落库")
@RestController
@RequestMapping("/api/rag")
public class RagChatController {
    private final RagWorkflow ragWorkflow;
    private final KbAccessService accessService;
    private final ChatSessionService sessionService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public RagChatController(RagWorkflow ragWorkflow, KbAccessService accessService,
                             ChatSessionService sessionService) {
        this.ragWorkflow = ragWorkflow;
        this.accessService = accessService;
        this.sessionService = sessionService;
    }

    @Operation(summary = "阻塞式问答", description = "传 sessionId 则本轮问答落库到该会话")
    @PostMapping("/chat")
    public ApiResponse<RagResult> chat(@Valid @RequestBody RagChatRequest request,
                                       @RequestAttribute(TraceIdFilter.TRACE_ID_ATTRIBUTE) String traceId) {
        User user = UserContext.currentUser();
        List<Long> kbIds = resolveKbIds(user, request);
        long startedAt = System.nanoTime();
        RagResult result = ragWorkflow.chat(request.question(), kbIds);
        if (request.sessionId() != null) {
            sessionService.recordUserMessage(user, request.sessionId(), request.question(), traceId);
            sessionService.recordAssistantMessage(request.sessionId(), result.answer(),
                    toJson(result.sources()), traceId, 0, 0,
                    (System.nanoTime() - startedAt) / 1_000_000);
        }
        return new ApiResponse<>(200, "ok", result, null);
    }

    @Operation(summary = "流式问答（SSE）", description = "事件：sources / token / done / error；传 sessionId 则落库")
    @PostMapping(value = "/chat/stream", produces = "text/event-stream")
    public SseEmitter chatStream(@Valid @RequestBody RagChatRequest request, HttpServletResponse response,
                                 @RequestAttribute(TraceIdFilter.TRACE_ID_ATTRIBUTE) String traceId) {
        User user = UserContext.currentUser();
        List<Long> kbIds = resolveKbIds(user, request);
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache");
        // 权限校验与用户消息落库必须留在请求线程：UserContext 是 ThreadLocal，异步线程拿不到
        if (request.sessionId() != null) {
            sessionService.recordUserMessage(user, request.sessionId(), request.question(), traceId);
        }
        long startedAt = System.nanoTime();
        SseEmitter emitter = new SseEmitter(360_000L);
        ragWorkflow.chatStream(request.question(), kbIds, emitter, result -> {
            if (request.sessionId() != null) {
                sessionService.recordAssistantMessage(request.sessionId(), result.answer(),
                        toJson(result.sources()), traceId, 0, 0,
                        (System.nanoTime() - startedAt) / 1_000_000);
            }
        });
        return emitter;
    }

    private List<Long> resolveKbIds(User user, RagChatRequest request) {
        List<Long> kbIds = (request.kbIds() == null || request.kbIds().isEmpty())
                ? accessService.accessibleKbIds(user)
                : request.kbIds();
        // 用户显式指定的 kbId 也要逐个校验权限，防越权检索
        kbIds.forEach(id -> accessService.requireAccess(user, id));
        return kbIds;
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }
}