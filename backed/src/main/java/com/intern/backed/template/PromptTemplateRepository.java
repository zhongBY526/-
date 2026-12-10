package com.intern.backed.template;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.intern.backed.common.PageResult;
import com.intern.backed.entity.PromptTemplateEntity;
import com.intern.backed.mapper.PromptTemplateMapper;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
public class PromptTemplateRepository {
    private final PromptTemplateMapper mapper;

    public PromptTemplateRepository(PromptTemplateMapper mapper) {
        this.mapper = mapper;
    }

    public long insert(String name, String scene, String content, String variables,
                       boolean enabled, long createdBy) {
        PromptTemplateEntity entity = new PromptTemplateEntity();
        entity.setName(name);
        entity.setScene(scene);
        entity.setContent(content);
        entity.setVariables(variables);
        entity.setVersion(1);
        entity.setEnabled(enabled ? 1 : 0);
        entity.setCreatedBy(createdBy);
        mapper.insert(entity);
        return entity.getId();
    }

    public Optional<PromptTemplate> findById(long id) {
        return Optional.ofNullable(mapper.selectById(id)).map(PromptTemplateRepository::toDomain);
    }

    public boolean existsByName(String name) {
        return mapper.exists(Wrappers.<PromptTemplateEntity>lambdaQuery()
                .eq(PromptTemplateEntity::getName, name));
    }

    public PageResult<PromptTemplate> page(String scene, Boolean enabled, String keyword,
                                           long page, long size) {
        Page<PromptTemplateEntity> p = new Page<>(page, size);
        mapper.selectPage(p, Wrappers.<PromptTemplateEntity>lambdaQuery()
                .eq(scene != null && !scene.isBlank(), PromptTemplateEntity::getScene, scene)
                .eq(enabled != null, PromptTemplateEntity::getEnabled, enabled == null ? null : (enabled ? 1 : 0))
                .like(keyword != null && !keyword.isBlank(), PromptTemplateEntity::getName, keyword)
                .orderByDesc(PromptTemplateEntity::getId));
        return PageResult.of(p, p.getRecords().stream().map(PromptTemplateRepository::toDomain).toList());
    }

    /** 改内容即升版本，便于 A/B 对比时追溯用的是哪一版提示词 */
    public void update(long id, String name, String scene, String content, String variables, int version) {
        PromptTemplateEntity entity = new PromptTemplateEntity();
        entity.setId(id);
        entity.setName(name);
        entity.setScene(scene);
        entity.setContent(content);
        entity.setVariables(variables);
        entity.setVersion(version);
        mapper.updateById(entity);
    }

    public void setEnabled(long id, boolean enabled) {
        mapper.update(null, Wrappers.<PromptTemplateEntity>lambdaUpdate()
                .eq(PromptTemplateEntity::getId, id)
                .set(PromptTemplateEntity::getEnabled, enabled ? 1 : 0));
    }

    public void deleteById(long id) {
        mapper.deleteById(id);
    }

    private static PromptTemplate toDomain(PromptTemplateEntity e) {
        String vars = e.getVariables() == null ? "" : e.getVariables();
        return new PromptTemplate(e.getId(), e.getName(), e.getScene(), e.getContent(),
                vars.isBlank() ? List.of() : Arrays.stream(vars.split(",")).map(String::trim).toList(),
                e.getVersion(), e.getEnabled() != null && e.getEnabled() == 1,
                e.getCreatedBy(), e.getCreatedAt(), e.getUpdatedAt());
    }
}