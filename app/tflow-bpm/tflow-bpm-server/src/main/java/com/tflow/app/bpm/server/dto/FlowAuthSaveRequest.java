package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.List;

/**
 * 保存流程授权 —— 整份替换：请求里没有的岗位 / 用户会被删掉。
 *
 * <p>做成「整份替换」而不是逐条增删，前端只要把选中的名单提交一次，
 * 不用关心中间过程；后端在一个事务里先删后插。
 */
@Data
public class FlowAuthSaveRequest {

    /** 授权岗位 id 列表；null 或空表示不授权给任何岗位 */
    private List<Long> postIds;

    /** 授权用户 id 列表；null 或空表示不授权给任何用户 */
    private List<Long> userIds;
}
