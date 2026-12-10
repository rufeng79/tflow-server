package com.tflow.function.common.security.authentication;

import com.tflow.function.common.security.entity.AuthUser;
import org.springframework.security.core.Authentication;

public interface AuthUserAuthentication extends Authentication {
    AuthUser getAuthUser();
}
