package com.tflow.app.sys.api.feign;

import com.tflow.app.sys.api.dto.CandidateSelector;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.dto.UserSummary;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * BPM 微服务查询用户信息的 Feign 端点。
 *
 * <p>目标服务：{@code tflow-auth-db} 暴露的 {@code SysUserInternalController}（{@code /internal/users}）。
 *
 * <p><b>{@code X-User-Context} header：</b>由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从
 * {@code SecurityContextHolder} 自动填充 —— Feign 方法签名不接收此 header，
 * 调用方无需显式透传。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/user"
)
public interface UserFeignClient {
    @GetMapping("/tenant/{tenantId}/username/{username}")
    UserInfo getByUsername(@PathVariable("tenantId") Long tenantId, @PathVariable("username") String username);

    @GetMapping("/id/{id}")
    UserInfo getById(@PathVariable("id") Long id);

    /**
     * 取用户的职务 / 角色编码 —— 登录时放进 JWT。
     *
     * <p>和 {@link #getById(Long)} 分开是因为编码要查 3 张关联表，
     * 只有登录时需要，别让每个请求都多查几遍。
     */
    @GetMapping("/tenant/{tenantId}/id/{id}/codes")
    UserCodes getCodesById(@PathVariable("tenantId") Long tenantId, @PathVariable("id") Long id);

    /**
     * 候选条件 → 具体的人（登录名，去重）。
     *
     * <p>流程任务创建时用：候选池解析出来只有一个人就直接指派，一个人都没有就跳过该节点。
     * 组织范围的判断口径与「待认领」列表一致 —— 候选编码里的组织 id 命中这个人的
     * 部门 / 顶级部门 / 公司三者之一即算匹配。
     */
    @PostMapping("/candidates")
    List<String> resolveCandidates(@RequestBody List<CandidateSelector> selectors);

    /**
     * 按用户名 / 姓名搜索用户 —— 流程授权选人时用。
     *
     * <p>只返回在职（{@code status = 1}）用户；{@code keyword} 为空时返回前 {@code limit} 条，
     * 方便下拉一打开就有候选。
     */
    @GetMapping("/search")
    List<UserSummary> searchUsers(@RequestParam("keyword") String keyword,
                                 @RequestParam("limit") int limit);
}
