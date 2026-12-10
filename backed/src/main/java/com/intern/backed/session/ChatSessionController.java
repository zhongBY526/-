package com.intern.backed.session;

import com.intern.backed.auth.UserContext;
import com.intern.backed.common.ApiResponse;
import com.intern.backed.common.PageResult;
import com.intern.backed.dto.SessionCreateRequest;
import com.intern.backed.dto.SessionRenameRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "会话与消息历史", description = "会话 CRUD、分页、消息归档与上下文恢复")
@RestController
@RequestMapping("/api/sessions")
public class ChatSessionController {
    private final ChatSessionService service;

    public ChatSessionController(ChatSessionService service) {
        this.service = service;
    }

    @Operation(summary = "创建会话", description = "返回 memoryId，后续对话带上 sessionId 即可落库")
    @PostMapping
    public ApiResponse<ChatSession> create(@Valid @RequestBody SessionCreateRequest request) {
        return new ApiResponse<>(200, "ok", service.create(UserContext.currentUser(), request), null);
    }

    @Operation(summary = "会话分页列表", description = "支持 scene 精确筛选与 title 模糊查询；普通用户只看自己的")
    @GetMapping
    public ApiResponse<PageResult<ChatSession>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String scene,
            @RequestParam(required = false) String keyword) {
        return new ApiResponse<>(200, "ok",
                service.page(UserContext.currentUser(), scene, keyword, page, size), null);
    }

    @Operation(summary = "会话详情")
    @GetMapping("/{id}")
    public ApiResponse<ChatSession> get(@PathVariable long id) {
        return new ApiResponse<>(200, "ok", service.get(UserContext.currentUser(), id), null);
    }

    @Operation(summary = "重命名会话")
    @PutMapping("/{id}")
    public ApiResponse<ChatSession> rename(@PathVariable long id,
                                           @Valid @RequestBody SessionRenameRequest request) {
        return new ApiResponse<>(200, "ok",
                service.rename(UserContext.currentUser(), id, request.title()), null);
    }

    @Operation(summary = "删除会话", description = "逻辑删除，deleted 置 1，消息归档保留")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable long id) {
        service.delete(UserContext.currentUser(), id);
        return new ApiResponse<>(200, "ok", null, null);
    }

    @Operation(summary = "消息历史分页", description = "按时间正序，含 traceId 与 token 用量")
    @GetMapping("/{id}/messages")
    public ApiResponse<PageResult<SessionMessage>> messages(
            @PathVariable long id,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return new ApiResponse<>(200, "ok",
                service.messages(UserContext.currentUser(), id, page, size), null);
    }

    @Operation(summary = "恢复会话上下文", description = "把最近 10 条归档回灌进 ChatMemory，可直接续聊")
    @PostMapping("/{id}/restore")
    public ApiResponse<List<SessionMessage>> restore(@PathVariable long id) {
        return new ApiResponse<>(200, "ok", service.restore(UserContext.currentUser(), id), null);
    }
}