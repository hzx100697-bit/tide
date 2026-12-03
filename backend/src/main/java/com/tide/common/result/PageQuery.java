package com.tide.common.result;

import lombok.Data;

/** 分页入参。默认 20，上限 100，防止一次拉全表。 */
@Data
public class PageQuery {

    private int page = 1;
    private int size = 20;

    public int getOffset() {
        return (Math.max(page, 1) - 1) * getSafeSize();
    }

    public int getSafeSize() {
        if (size <= 0) {
            return 20;
        }
        return Math.min(size, 100);
    }
}
