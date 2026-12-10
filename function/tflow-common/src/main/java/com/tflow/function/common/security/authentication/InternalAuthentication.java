package com.tflow.function.common.security.authentication;

import com.tflow.function.common.security.entity.AuthUser;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.List;

public class InternalAuthentication extends AbstractAuthenticationToken implements AuthUserAuthentication {

    private AuthUser authUser;
    private String clientId;

    public InternalAuthentication(AuthUser authUser, String clientId) {
        super(List.of());
        this.authUser = authUser;
        this.clientId = clientId;
        setAuthenticated(true);
    }

    public InternalAuthentication(AuthUser authUser, String clientId, @Nullable Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.authUser = authUser;
        this.clientId = clientId;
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

    @Override
    public @Nullable Object getCredentials() {
        return null;
    }

    @Override
    public @Nullable Object getPrincipal() {
        return authUser;
    }
}
