package com.intern.backed.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.intern.backed.entity.ChatSessionEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ChatSessionMapper extends BaseMapper<ChatSessionEntity> {
}