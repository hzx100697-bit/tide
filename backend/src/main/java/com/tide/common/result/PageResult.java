package com.tide.common.result;

import lombok.Data;

import java.util.List;

/** 分页响应。字段名与附录 A.1 约定一致：total + items。 */
@Data
public class PageResult<T> {

    private List<T> items;
    private long total;
    private int page;
    private int size;

    public static <T> PageResult<T> of(List<T> items, long total, int page, int size) {
        PageResult<T> r = new PageResult<>();
        r.items = items;
        r.total = total;
        r.page = page;
        r.size = size;
        return r;
    }
}
