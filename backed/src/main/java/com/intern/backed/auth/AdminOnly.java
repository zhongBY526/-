package com.intern.backed.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 简化 RBAC：标注在 Controller 方法上，仅 ADMIN 可访问，由 AuthInterceptor 统一校验 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AdminOnly {
}