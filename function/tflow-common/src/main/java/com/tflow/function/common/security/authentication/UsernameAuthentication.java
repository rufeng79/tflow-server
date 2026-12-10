package com.tflow.function.common.security.authentication;

import com.tflow.function.common.security.entity.AuthUser;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.List;

public class UsernameAuthentication extends AbstractAuthenticationToken implements AuthUserAuthentication {

    private AuthUser authUser;

    public UsernameAuthentication(AuthUser authUser) {
        super(List.of());
        this.authUser = authUser;
        setAuthenticated(true);
    }

    public UsernameAuthentication(AuthUser authUser, @Nullable Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.authUser = authUser;
        setAuthenticated(true);
    }

    @Override
    public AuthUser getAuthUser() {
        return authUser;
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
