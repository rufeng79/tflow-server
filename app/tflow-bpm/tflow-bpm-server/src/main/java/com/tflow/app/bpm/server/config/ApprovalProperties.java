package com.tflow.app.bpm.server.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 审批行为配置，绑定 {@code bpm.approval.*}。
 *
 * <pre>
 * bpm:
 *   approval:
 *     same-assignee-policy: auto_pass   # auto_pass / mark / forbid / ignore
 *     same-assignee-max-skip: 20        # 自动通过最多连续跳过多少个任务
 * </pre>
 *
 * <p>策略项故意用 {@code String} 而不是枚举：配置写错（少个下划线、大小写不对）
 * 只是回退到默认的自动通过，不会让服务起不来。解析见 {@link #resolvePolicy()}。
 */
@ConfigurationProperties("bpm.approval")
@Validated
@Data
public class ApprovalProperties {

    /**
     * 申请人与处理人是同一人时的处理策略，默认 {@code auto_pass}（自动通过并留痕）
     *
     * @see SameAssigneePolicy
     */
    private String sameAssigneePolicy = "auto_pass";

    /**
     * 自动通过最多连续跳过多少个任务。
     *
     * <p>同一人连着占多个节点时会一路跳下去（这是预期），但流程万一画成环、
     * 总是回到同一个人，不能无限循环 —— 到上限就停下，剩下的任务留给人手动处理。
     */
    private int sameAssigneeMaxSkip = 20;

    /**
     * 策略解析结果；空值或拼错都按自动通过
     */
    public SameAssigneePolicy resolvePolicy() {
        return SameAssigneePolicy.of(sameAssigneePolicy);
    }
}
