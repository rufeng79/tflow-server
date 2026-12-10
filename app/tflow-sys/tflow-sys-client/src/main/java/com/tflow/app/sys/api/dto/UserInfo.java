package com.tflow.app.sys.api.dto;

import lombok.Data;

import java.util.List;

@Data
public class UserInfo {
    private Long id;
    private Long tenantId;
    private String username;

    /**
     * 姓名
     */
    private String displayName;

    private String password;

    private String email;

    /**
     * 手机号 —— 新版 {@code user} 表的 {@code phone} 列，未填写时为 {@code null}。
     */
    private String phone;

    private Integer status;
    private Long deptId;
    private Long leaderUserId;

    /**
     * 所属公司 id —— 人事表 {@code user.company_id} 的冗余列
     */
    private Long companyId;

    /**
     * 所属子公司 id —— 人事表 {@code user.subsidiary_id} 的冗余列
     */
    private Long subsidiaryId;

    /**
     * 在职岗位 id 列表 —— 人事表 {@code user.post_ids} 的冗余列（JSON 数组）
     *
     * <p>流转条件按「岗位」圈人时（如「申请人 岗位 = xxx」）用它比对。
     */
    private List<Long> postIds;
}
