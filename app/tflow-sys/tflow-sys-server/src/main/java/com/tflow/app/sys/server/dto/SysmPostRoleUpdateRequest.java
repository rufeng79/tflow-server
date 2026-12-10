package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.util.List;

/**
 * 修改岗位-角色绑定的数据权限范围。
 *
 * <p>岗位和角色本身不可改 —— 换角色等价于删掉重建。
 */
@Data
public class SysmPostRoleUpdateRequest {

    /**
     * 数据权限范围：COMPANY / SUBSIDIARY / TOP_DEPT / DEPT / SELF，必填
     */
    private String dataScope;

    /**
     * 选填的部门 id；不传或传空数组表示不限部门
     */
    private List<Long> dataScopeDeptIds;
}
