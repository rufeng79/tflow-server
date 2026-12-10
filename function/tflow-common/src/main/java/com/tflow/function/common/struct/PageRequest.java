package com.tflow.function.common.struct;

import java.io.Serializable;

/**
 * 分页请求
 */
public class PageRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 页码，从 1 开始
     */
    private int page = 1;

    /**
     * 每页条数
     */
    private int size = 10;

    public PageRequest() {
    }

    public PageRequest(int page, int size) {
        this.page = page;
        this.size = size;
    }

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }
}
