package com.tflow.app.auth.server.security.jackson;

import com.tflow.function.common.security.authentication.UsernameAuthentication;
import com.tflow.function.common.security.entity.AuthUser;
import org.springframework.security.jackson.SecurityJacksonModule;
import tools.jackson.core.Version;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

public class TFlowJacksonModule extends SecurityJacksonModule {

    public TFlowJacksonModule() {
        super(TFlowJacksonModule.class.getName(), new Version(1, 0, 0, null, null, null));
    }

    protected TFlowJacksonModule(String name, Version version) {
        super(name, version);
    }

    @Override
    public void configurePolymorphicTypeValidator(BasicPolymorphicTypeValidator.Builder builder) {
        builder
                .allowIfSubType(UsernameAuthentication.class)
                .allowIfSubType(AuthUser.class)
                .allowIfSubType(Long.class)
        ;
    }

    @Override
    public void setupModule(SetupContext context) {
        context.setMixIn(AuthUser.class, AuthUserMixin.class);
        context.setMixIn(UsernameAuthentication.class, UsernameAuthenticationMixin.class);
    }

}