package com.barezen.saas.common.web.api;

import java.util.List;

/**
 * 统一分页结构。
 *
 * @param items 当前页数据
 * @param page  页码，从 0 开始
 * @param size  每页数量
 * @param total 总记录数
 * @param <T>   数据类型
 */
public record PageResponse<T>(List<T> items, int page, int size, long total) {

    public PageResponse {
        if (items == null) {
            throw new IllegalArgumentException("分页数据不能为空");
        }
        if (page < 0) {
            throw new IllegalArgumentException("页码不能为负数");
        }
        if (size < 1) {
            throw new IllegalArgumentException("每页数量必须大于 0");
        }
        if (total < 0) {
            throw new IllegalArgumentException("总数不能为负数");
        }
        items = List.copyOf(items);
    }

    public static <T> PageResponse<T> of(List<T> items, int page, int size, long total) {
        return new PageResponse<>(items, page, size, total);
    }
}
