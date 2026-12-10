package com.tflow.function.common.security.authentication;

import com.tflow.function.common.security.entity.AuthUser;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.List;

public class ExternalAuthentication extends AbstractAuthenticationToken implements AuthUserAuthentication {

    private AuthUser authUser;
    private String clientId;
    private Long tenantId;

    public ExternalAuthentication(AuthUser authUser, String clientId, Long tenantId) {
        super(List.of());
        this.authUser = authUser;
        this.clientId = clientId;
        this.tenantId = tenantId;
        setAuthenticated(true);
    }

    public ExternalAuthentication(AuthUser authUser, String clientId, Long tenantId, @Nullable Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.authUser = authUser;
        this.clientId = clientId;
        this.tenantId = tenantId;
        setAuthenticated(true);
    }

    @Override
    public AuthUser getAuthUser() {
        return authUser;
    }

    public void setAuthUser(AuthUser authUser) {
        this.authUser = authUser;
    }

    public String getClientId() {
        return clientId;
    }

    public Long getTenantId() {
        return tenantId;
    }

    @Override
    public @Nullable Object getCredentials() {
        return null;
    }

    @Override
    public @Nullable Object getPrincipal() {
        return authUser;
    }
}
