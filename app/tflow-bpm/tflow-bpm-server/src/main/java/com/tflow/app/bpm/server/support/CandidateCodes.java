package com.tflow.app.bpm.server.support;

/**
 * 候选池编码（{@code bpm_ru_task_candidate.candidate_code}）的格式约定。
 *
 * <p>职务 / 职级候选的编码带组织前缀，格式 {@code 组织id:标识}：
 * <pre>
 * 38:7                职务（组织 id 是发起人当前部门，值是 {@code position.id}）
 * 38:3                职级（{@code position.pos_level}，与 3 号职务 id 巧合同值，靠 candidate_type 区分）
 * </pre>
 *
 * <p>都用 <strong>id</strong>，不用编码：编码（{@code pos_code}）是业务可改的字段，
 * 改了名字历史任务上的候选池就对不上了。
 *
 * <p>候选用户不带前缀，值是登录名。
 *
 * <p>组织 id 是发起人所在的公司 / 子公司 / 顶级部门 / 当前部门 ——
 * 由节点的 {@code candidateGroupOrgType} 决定。认领时把自己的当前部门、顶级部门、
 * 公司（或子公司）各拼一份去 IN 匹配，组织范围不再单独比对。
 */
public final class CandidateCodes {

    /**
     * 组织 id 与编码之间的分隔符
     */
    public static final String SEPARATOR = ":";

    private CandidateCodes() {
    }

    /**
     * 拼成 {@code 组织id:标识}
     *
     * @param orgId 组织 id；为空时退化成裸标识（这类候选匹配不上，只用于留痕）
     * @param code  原始标识：职务 id / 职级值
     */
    public static String of(Long orgId, String code) {
        return orgId == null ? code : orgId + SEPARATOR + code;
    }

    /**
     * 拆出 {@code 组织id:标识} 里的标识部分（没有前缀时原样返回）
     */
    public static String codeOf(String candidateCode) {
        if (candidateCode == null) {
            return null;
        }
        int index = candidateCode.indexOf(SEPARATOR);
        return index < 0 ? candidateCode : candidateCode.substring(index + 1);
    }
}
