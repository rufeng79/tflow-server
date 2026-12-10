package com.tflow.app.bpm.server.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个授权对象 —— 前端列表展示用
 *
 * <p>{@code id} 对岗位是 {@code post.id}、对用户是 {@code user.id}；
 * 保存时按 {@code id} 回传即可。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FlowAuthSubject {

    /** 岗位 id / 用户 id */
    private Long id;

    /** 名称：岗位名 / 用户姓名 */
    private String name;

    /** 编码：岗位编码 / 登录名 */
    private String code;

    /** 岗位所属部门名称；用户为 {@code null} */
    private String deptName;
}
