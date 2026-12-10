package com.intern.backed.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.intern.backed.entity.UserEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper extends BaseMapper<UserEntity> {
}