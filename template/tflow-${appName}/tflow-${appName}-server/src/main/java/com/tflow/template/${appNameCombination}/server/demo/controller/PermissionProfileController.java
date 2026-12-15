package com.tflow.template.${appNameCombination}.server.demo.controller;

import com.tflow.template.${appNameCombination}.server.demo.DemoPermission;
import com.tflow.template.${appNameCombination}.server.demo.dto.PermissionProfileResponse;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.Result;
import com.tflow.function.mybatisplus.bo.DataPermRule;
import com.tflow.function.mybatisplus.spi.DataPermProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 权限自检 —— 把「我是谁 + 我在数据权限上是什么范围」吐给前端。
 *
 * <p><b>这个接口故意不挂 {@code @PreAuthorize}</b>：它的语义是「登录即可看自己」。
 * 安全链上 {@code anyRequest().authenticated()} 已经保证未登录进不来。
 *
 * <p><b>为什么能直接调 {@link DataPermProvider}：</b>它平时是被
 * {@code DataPermissionInterceptor} 在 SQL 改写时回调的，但方法本身是纯函数
 * （读 JWT + 问一次 sys-server），所以也能在 Controller 里主动调一次 ——
 * 这样就得到一个「我现在的数据范围」的快照，用来对照列表结果。
 */
@RestController
@RequestMapping("/api/" + DemoPermission.APP_NAME + "/demo")
@RequiredArgsConstructor
public class PermissionProfileController {

    /**
     * 用 {@code ObjectProvider} 而不是直接注入：没引 mybatis-plus 的应用里
     * 这个 Bean 根本不存在（{@code RemoteDataPermProvider} 有 {@code @ConditionalOnClass}）。
     */
    private final ObjectProvider<DataPermProvider> dataPermProvider;

    /**
     * 当前登录用户的身份与数据范围
     */
    @GetMapping("/permission-profile")
    public Result<PermissionProfileResponse> profile() {
        AuthUser user = UserUtils.currentUser();

        PermissionProfileResponse response = new PermissionProfileResponse();
        if (user == null) {
            return Result.ok(response);
        }
        response.setUserId(user.getUserId());
        response.setUsername(user.getUsername());
        response.setTenantId(user.getTenantId());
        response.setCompanyId(user.getCompanyId());
        response.setSubsidiaryId(user.getSubsidiaryId());
        response.setTopDeptId(user.getTopDeptId());
        response.setDeptId(user.getDeptId());
        response.setCurrentPostId(user.getCurrentPostId());
        response.setPostRoleCodes(user.getPostRoleCodes());
        response.setUserRoleCodes(user.getUserRoleCodes());

        DataPermProvider provider = dataPermProvider.getIfAvailable();
        if (provider != null) {
            // 传的就是 Mapper 上 @DataPerm 用的那个码，所以这里看到的范围
            // 就是工单列表真正会被收窄到的范围
            DataPermRule rule = provider.resolve(DemoPermission.DATA_TICKET_LIST);
            response.setDataScope(rule == null ? null : PermissionProfileResponse.DataScope.of(rule));
        }
        return Result.ok(response);
    }
}
