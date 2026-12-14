package com.tflow.function.security.resource.repository;

import com.tflow.function.common.context.TenantContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;

public class MyInMemoryClientRegistrationRepository implements ClientRegistrationRepository {

    private final String clientDomain;
    private final String appName;
    private final InMemoryClientRegistrationRepository delegate;

    public MyInMemoryClientRegistrationRepository(String clientDomain, String appName, ClientRegistration... registrations) {
        this.delegate = new InMemoryClientRegistrationRepository(registrations);
        this.clientDomain = clientDomain;
        this.appName = appName;
    }

    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        ClientRegistration clientRegistration = delegate.findByRegistrationId(registrationId);


        // *.dev.myservice.xin
        // *.myservice.xin
        if (!clientDomain.startsWith("*")) {
            return clientRegistration;
        }

        String[] split = clientDomain.split("\\.", 2);

        String redirectUri = "https://" + TenantContextHolder.getTenantCodeDirectly() + "."
                + split[split.length - 1] + "/api/" + appName + "/login/oauth2/code/" + appName;

        return ClientRegistration.withClientRegistration(clientRegistration)
                .redirectUri(redirectUri)
                .build();
    }
}
