package com.intern.backed.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.intern.backed.entity.WorkflowTaskEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface WorkflowTaskMapper extends BaseMapper<WorkflowTaskEntity> {
}