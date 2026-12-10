package com.intern.backed.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.intern.backed.entity.PromptTemplateEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PromptTemplateMapper extends BaseMapper<PromptTemplateEntity> {
}