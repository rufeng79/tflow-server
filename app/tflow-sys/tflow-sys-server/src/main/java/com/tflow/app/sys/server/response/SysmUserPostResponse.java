package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.Date;

/**
 * 用户-岗位任职记录 —— docs/API.md §16.6.1。
 *
 * <p>除了岗位本身，还把岗位所属的部门 / 职务一起带出来，前端列表直接能看。
 */
@Data
public class SysmUserPostResponse {

    private Long id;

    private Long userId;

    private Long postId;

    /**
     * 岗位名称（冗余字段，仅展示）
     */
    private String postName;

    /**
     * 岗位编码（冗余字段，仅展示）
     */
    private String postCode;

    /**
     * 岗位所属部门 id（冗余字段，仅展示）
     */
    private Long deptId;

    /**
     * 岗位所属部门名称（冗余字段，仅展示）
     */
    private String deptName;

    /**
     * 岗位关联的职务 id（冗余字段，仅展示）
     */
    private Long positionId;

    /**
     * 岗位关联的职务名称（冗余字段，仅展示）
     */
    private String posName;

    /**
     * 任职开始时间
     */
    private Date startAt;

    /**
     * 离任时间，null 表示在职
     */
    private Date endAt;

    /**
     * 1 在职 / 0 离任
     */
    private Integer status;

    /**
     * 1 默认岗位 / 0 非默认 —— 管理员在「分配岗位」里设置，用户当前岗位失效时作为兜底
     */
    private Integer isDefault;

    /**
     * 1 当前登录岗位 / 0 非当前 —— token 里的部门 / 公司 / 岗位角色取这个岗位
     */
    private Integer isCurrent;
}
