package com.tflow.function.security.resource.converter;

import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@RequiredArgsConstructor
public class JwtAuthenticationAuthUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private static final String AUTHORITY = FactorGrantedAuthority.BEARER_AUTHORITY;

    private Converter<Jwt, Collection<GrantedAuthority>> jwtGrantedAuthoritiesConverter = new JwtGrantedAuthoritiesConverter();

    @Override
    public final AbstractAuthenticationToken convert(Jwt jwt) {
        Collection<GrantedAuthority> authorities = new HashSet<>(this.jwtGrantedAuthoritiesConverter.convert(jwt));
        authorities.add(FactorGrantedAuthority.fromAuthority(AUTHORITY));

        Long userId = jwt.getClaim("user_id");
        String username = jwt.getClaim("username");
        Long tenantId = jwt.getClaim("tenant_id");
        // 所属公司 / 子公司 / 部门 —— 登录时带进来的，业务侧圈候选人时要用
        Long companyId = jwt.getClaim("company_id");
        Long subsidiaryId = jwt.getClaim("subsidiary_id");
        Long deptId = jwt.getClaim("dept_id");
        // 顶级部门 —— 候选池「发起人所在 = 顶级部门」时按它圈人
        Long topDeptId = jwt.getClaim("top_dept_id");
        // 当前登录岗位 —— /currentUser 回给前端，用来判断 token 里的岗位上下文是否过期
        Long currentPostId = jwt.getClaim("current_post_id");
        // 当前岗位对应的职务 / 职级（单值）—— 岗位部门就是上面的 dept_id 等
        Number positionIdValue = jwt.getClaim("position_id");
        Number positionLevelValue = jwt.getClaim("position_level");
        AuthUser authUser = new AuthUser(tenantId, userId, username, null, List.of(),
                companyId, subsidiaryId, deptId);
        authUser.setTopDeptId(topDeptId);
        authUser.setCurrentPostId(currentPostId);
        authUser.setPositionId(positionIdValue == null ? null : positionIdValue.longValue());
        authUser.setPositionLevel(positionLevelValue == null ? null : positionLevelValue.intValue());
        // 岗位角色 / 额外角色 + 数据范围 —— 格式 {角色id:范围:部门id,部门id}
        authUser.setPostRoleCodes(claimSet(jwt, "post_role_codes"));
        authUser.setUserRoleCodes(claimSet(jwt, "user_role_codes"));
        return new UsernameAuthentication(authUser, authorities);

    }

    /**
     * 取 JWT 里的字符串集合 claim —— 没有就返回空集合
     *
     * <p>逐个转成字符串：claim 里的元素类型不保证是 String，
     * 直接强转会在 ClassCastException 里炸掉。
     */
    private Set<String> claimSet(Jwt jwt, String name) {
        List<?> values = jwt.getClaim(name);
        if (values == null || values.isEmpty()) {
            return new LinkedHashSet<>();
        }
        Set<String> codes = new LinkedHashSet<>();
        for (Object value : values) {
            if (value != null) {
                codes.add(value.toString());
            }
        }
        return codes;
    }
}
