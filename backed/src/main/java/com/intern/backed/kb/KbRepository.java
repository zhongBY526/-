package com.intern.backed.kb;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.intern.backed.entity.KnowledgeBaseEntity;
import com.intern.backed.mapper.KnowledgeBaseMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class KbRepository {
    private final KnowledgeBaseMapper mapper;

    public KbRepository(KnowledgeBaseMapper mapper) {
        this.mapper = mapper;
    }

    public List<KnowledgeBase> findAll() {
        return mapper.selectList(Wrappers.<KnowledgeBaseEntity>lambdaQuery()
                        .orderByAsc(KnowledgeBaseEntity::getId))
                .stream().map(KbRepository::toDomain).toList();
    }

    public Optional<KnowledgeBase> findById(long id) {
        return Optional.ofNullable(mapper.selectById(id)).map(KbRepository::toDomain);
    }

    public long insert(String name, String description, long ownerId, String department, String visibility) {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setName(name);
        entity.setDescription(description);
        entity.setOwnerId(ownerId);
        entity.setDepartment(department);
        entity.setVisibility(visibility);
        mapper.insert(entity);
        return entity.getId();
    }

    public void update(long id, String name, String description, String visibility) {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(id);
        entity.setName(name);
        entity.setDescription(description);
        entity.setVisibility(visibility);
        mapper.updateById(entity);
    }

    public void deleteById(long id) {
        mapper.deleteById(id);
    }

    private static KnowledgeBase toDomain(KnowledgeBaseEntity e) {
        return new KnowledgeBase(e.getId(), e.getName(), e.getDescription(), e.getOwnerId(),
                e.getDepartment(), e.getVisibility(), e.getCreatedAt());
    }
}