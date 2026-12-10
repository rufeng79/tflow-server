package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 新版「系统管理」部门 —— 对应表 {@code dept}。
 *
 * <p>与老版 {@code sys_department} 是两套独立实现，数据互不相通。
 *
 * <p><b>parentId 语义：</b>0 表示顶级部门。表结构允许为 NULL（历史遗留），
 * 读写时统一归一化成 0 —— 见 {@code SysmDeptServiceImpl}。
 */
@Data
@TableName("sys_dept")
public class SysmDept {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /**
     * 上级部门 id，0 表示顶级
     */
    private Long parentId;

    private String deptName;

    private String deptCode;

    /**
     * 机构简称
     */
    private String shortName;

    /**
     * 机构类型：company 公司 / subsidiary 子公司 / dept 部门
     */
    private String deptType;

    private String phone;

    private String fax;

    private String address;

    private String remark;

    private Integer sort;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;
}
