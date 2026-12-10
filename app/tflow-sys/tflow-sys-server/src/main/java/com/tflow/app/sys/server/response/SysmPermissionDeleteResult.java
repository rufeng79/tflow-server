package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 删除权限的结果汇总 —— docs/API.md §16.5.6。
 */
@Data
public class SysmPermissionDeleteResult {

    /**
     * 请求传入的权限 id 数
     */
    private int requested;

    /**
     * 实际删除的权限数（开了级联时大于 requested）
     */
    private int deleted;

    /**
     * 实际被删除的权限 id 列表
     */
    private List<Long> ids = new ArrayList<>();
}
