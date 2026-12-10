package com.intern.backed.template;

import com.intern.backed.auth.User;
import com.intern.backed.common.PageResult;
import com.intern.backed.dto.TemplateRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 提示词模板管理：变量从正文自动解析，改内容升版本，渲染时缺变量直接报错而不是留占位符 */
@Service
public class PromptTemplateService {
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*([a-zA-Z_][a-zA-Z0-9_]*)\\s*}}");
    private final PromptTemplateRepository repository;

    public PromptTemplateService(PromptTemplateRepository repository) {
        this.repository = repository;
    }

    public PromptTemplate create(User user, TemplateRequest request) {
        if (repository.existsByName(request.name())) {
            throw new IllegalArgumentException("模板名已存在: " + request.name());
        }
        List<String> variables = parseVariables(request.content());
        boolean enabled = request.enabled() == null || request.enabled();
        long id = repository.insert(request.name(), request.scene(), request.content(),
                String.join(",", variables), enabled, user.id());
        return get(id);
    }

    public PageResult<PromptTemplate> page(String scene, Boolean enabled, String keyword,
                                           long page, long size) {
        return repository.page(scene, enabled, keyword, page, size);
    }

    public PromptTemplate get(long id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("模板不存在: " + id));
    }

    public PromptTemplate update(long id, TemplateRequest request) {
        PromptTemplate current = get(id);
        if (!current.name().equals(request.name()) && repository.existsByName(request.name())) {
            throw new IllegalArgumentException("模板名已存在: " + request.name());
        }
        List<String> variables = parseVariables(request.content());
        int nextVersion = current.content().equals(request.content())
                ? current.version() : current.version() + 1;
        repository.update(id, request.name(), request.scene(), request.content(),
                String.join(",", variables), nextVersion);
        if (request.enabled() != null) {
            repository.setEnabled(id, request.enabled());
        }
        return get(id);
    }

    public PromptTemplate setEnabled(long id, boolean enabled) {
        get(id);
        repository.setEnabled(id, enabled);
        return get(id);
    }

    public void delete(long id) {
        get(id);
        repository.deleteById(id);
    }

    /** 渲染预览：把 {{变量}} 替换成实际值，缺变量抛 400 并列出缺哪些 */
    public String render(long id, Map<String, String> values) {
        PromptTemplate template = get(id);
        List<String> missing = template.variables().stream()
                .filter(v -> values == null || values.get(v) == null || values.get(v).isBlank())
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("缺少模板变量: " + String.join(", ", missing));
        }
        Matcher matcher = VARIABLE.matcher(template.content());
        StringBuilder rendered = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(rendered, Matcher.quoteReplacement(values.get(matcher.group(1))));
        }
        matcher.appendTail(rendered);
        return rendered.toString();
    }

    public static List<String> parseVariables(String content) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = VARIABLE.matcher(content);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return new ArrayList<>(names);
    }
}