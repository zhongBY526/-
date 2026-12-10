package com.intern.backed.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.intern.backed.entity.UserEntity;
import com.intern.backed.mapper.UserMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class UserRepository {
    private final UserMapper mapper;

    public UserRepository(UserMapper mapper) {
        this.mapper = mapper;
    }

    public Optional<User> findByUsername(String username) {
        UserEntity entity = mapper.selectOne(Wrappers.<UserEntity>lambdaQuery()
                .eq(UserEntity::getUsername, username));
        return Optional.ofNullable(entity).map(UserRepository::toDomain);
    }

    public boolean existsByUsername(String username) {
        return mapper.exists(Wrappers.<UserEntity>lambdaQuery()
                .eq(UserEntity::getUsername, username));
    }

    public void insert(String username, String passwordHash, String role, String department) {
        UserEntity entity = new UserEntity();
        entity.setUsername(username);
        entity.setPasswordHash(passwordHash);
        entity.setRole(role);
        entity.setDepartment(department);
        mapper.insert(entity);
    }

    private static User toDomain(UserEntity e) {
        return new User(e.getId(), e.getUsername(), e.getPasswordHash(), e.getRole(), e.getDepartment());
    }
}