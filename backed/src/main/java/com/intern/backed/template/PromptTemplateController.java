package com.intern.backed.template;

import com.intern.backed.auth.AdminOnly;
import com.intern.backed.auth.UserContext;
import com.intern.backed.common.ApiResponse;
import com.intern.backed.common.PageResult;
import com.intern.backed.dto.TemplateRequest;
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

import java.util.Map;

@Tag(name = "提示词模板管理", description = "模板 CRUD、启停、版本管理与变量渲染；写操作仅管理员")
@RestController
@RequestMapping("/api/templates")
public class PromptTemplateController {
    private final PromptTemplateService service;

    public PromptTemplateController(PromptTemplateService service) {
        this.service = service;
    }

    @Operation(summary = "模板分页列表", description = "支持 scene / enabled 筛选与名称模糊查询")
    @GetMapping
    public ApiResponse<PageResult<PromptTemplate>> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size,
            @RequestParam(required = false) String scene,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String keyword) {
        return new ApiResponse<>(200, "ok", service.page(scene, enabled, keyword, page, size), null);
    }

    @Operation(summary = "模板详情")
    @GetMapping("/{id}")
    public ApiResponse<PromptTemplate> get(@PathVariable long id) {
        return new ApiResponse<>(200, "ok", service.get(id), null);
    }

    @AdminOnly
    @Operation(summary = "新建模板", description = "变量从正文 {{变量}} 自动解析")
    @PostMapping
    public ApiResponse<PromptTemplate> create(@Valid @RequestBody TemplateRequest request) {
        return new ApiResponse<>(200, "ok", service.create(UserContext.currentUser(), request), null);
    }

    @AdminOnly
    @Operation(summary = "修改模板", description = "正文变化时 version 自动 +1")
    @PutMapping("/{id}")
    public ApiResponse<PromptTemplate> update(@PathVariable long id,
                                              @Valid @RequestBody TemplateRequest request) {
        return new ApiResponse<>(200, "ok", service.update(id, request), null);
    }

    @AdminOnly
    @Operation(summary = "启用/停用模板")
    @PutMapping("/{id}/enabled")
    public ApiResponse<PromptTemplate> setEnabled(@PathVariable long id,
                                                  @RequestParam boolean enabled) {
        return new ApiResponse<>(200, "ok", service.setEnabled(id, enabled), null);
    }

    @AdminOnly
    @Operation(summary = "删除模板", description = "逻辑删除")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable long id) {
        service.delete(id);
        return new ApiResponse<>(200, "ok", null, null);
    }

    @Operation(summary = "渲染预览", description = "传入变量值，返回替换后的完整提示词；缺变量返回 400")
    @PostMapping("/{id}/render")
    public ApiResponse<String> render(@PathVariable long id,
                                      @RequestBody Map<String, String> values) {
        return new ApiResponse<>(200, "ok", service.render(id, values), null);
    }
}