package com.intern.backed.common;

import java.util.List;

/** 统一分页返回体，page 从 1 开始 */
public record PageResult<T>(
        List<T> list,
        long total,
        long page,
        long size,
        long pages
) {
    public static <T> PageResult<T> of(com.baomidou.mybatisplus.extension.plugins.pagination.Page<?> p,
                                       List<T> list) {
        return new PageResult<>(list, p.getTotal(), p.getCurrent(), p.getSize(), p.getPages());
    }
}