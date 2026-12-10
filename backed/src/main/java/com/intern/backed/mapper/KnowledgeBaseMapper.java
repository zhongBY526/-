package com.intern.backed.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.intern.backed.entity.KnowledgeBaseEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface KnowledgeBaseMapper extends BaseMapper<KnowledgeBaseEntity> {
}