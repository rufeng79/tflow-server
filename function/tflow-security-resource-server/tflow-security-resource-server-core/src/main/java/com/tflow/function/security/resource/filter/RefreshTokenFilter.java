package com.tflow.function.security.resource.filter;

import com.tflow.function.common.constant.TokenConstants;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.endpoint.DefaultOAuth2TokenRequestHeadersConverter;
import org.springframework.security.oauth2.client.endpoint.OAuth2RefreshTokenGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientRefreshTokenTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collection;

import static com.tflow.function.common.constant.TokenConstants.REFRESH_TOKEN_ATTR_NAME;

public class RefreshTokenFilter extends OncePerRequestFilter {

    private final RequestMatcher requestMatcher;

    private final RestClientRefreshTokenTokenResponseClient refreshTokenTokenResponseClient;
    private final ClientRegistration clientRegistration;
    private final OAuth2AuthorizedClientRepository oAuth2AuthorizedClientRepository;
    private final NimbusJwtDecoder jwtDecoder;
    private final String tenantCode;

    public RefreshTokenFilter(String appName, RestClient restClient,
                              ClientRegistration clientRegistration,
                              OAuth2AuthorizedClientRepository oAuth2AuthorizedClientRepository,
                              JwtDecoderFactory<ClientRegistration> jwtDecoderFactory, String tenantCode) {
        this.requestMatcher = PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.PUT, "/api/" + appName + "/refreshToken");
        this.clientRegistration = clientRegistration;
        this.oAuth2AuthorizedClientRepository = oAuth2AuthorizedClientRepository;
        this.tenantCode = tenantCode;

        this.jwtDecoder = (NimbusJwtDecoder) jwtDecoderFactory.createDecoder(null);
        this.jwtDecoder.setJwtValidator(new OAuth2TokenValidator<Jwt>() {

            private OAuth2TokenValidator<Jwt> jwtValidator = JwtValidators.createDefault();

            private static final String DECODING_ERROR_MESSAGE_TEMPLATE = "An error occurred while attempting to decode the Jwt: %s";

            @Override
            public OAuth2TokenValidatorResult validate(Jwt jwt) {
                OAuth2TokenValidatorResult result = this.jwtValidator.validate(jwt);
                if (result.hasErrors()) {
                    Collection<OAuth2Error> errors = result.getErrors();
                    String validationErrorString = getJwtValidationExceptionMessage(errors);

                    if (errors.size() > 1) {
                        throw new JwtValidationException(validationErrorString, errors);
                    }

                    if (errors.size() == 1) {
                        OAuth2Error oAuth2Error = errors.stream().findFirst().get();
                        if (!oAuth2Error.getDescription().startsWith("Jwt expired at ")) {
                            throw new JwtValidationException(validationErrorString, errors);
                        }
                    }
                }
                return OAuth2TokenValidatorResult.success();
            }

            private String getJwtValidationExceptionMessage(Collection<OAuth2Error> errors) {
                for (OAuth2Error oAuth2Error : errors) {
                    if (StringUtils.hasLength(oAuth2Error.getDescription())) {
                        return String.format(DECODING_ERROR_MESSAGE_TEMPLATE, oAuth2Error.getDescription());
                    }
                }
                return "Unable to validate Jwt";
            }
        });

        RestClientRefreshTokenTokenResponseClient refreshTokenTokenResponseClient = new RestClientRefreshTokenTokenResponseClient();
        refreshTokenTokenResponseClient.setRestClient(restClient);
        this.refreshTokenTokenResponseClient = refreshTokenTokenResponseClient;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        if (!requestMatcher.matches(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        String refreshToken = (String) request.getAttribute(REFRESH_TOKEN_ATTR_NAME);
        if (!StringUtils.hasText(refreshToken)) {
            filterChain.doFilter(request, response);
            return;
        }

        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "xxx", null, null);
        OAuth2RefreshToken oAuth2RefreshToken = new OAuth2RefreshToken(refreshToken, null);

        refreshTokenTokenResponseClient.setHeadersConverter(addTenantIdHeader());

        OAuth2RefreshTokenGrantRequest tokenGrantRequest = new OAuth2RefreshTokenGrantRequest(clientRegistration, accessToken, oAuth2RefreshToken);

        OAuth2AccessTokenResponse tokenResponse = refreshTokenTokenResponseClient.getTokenResponse(tokenGrantRequest);

        OAuth2AuthorizedClient refreshedAuthorizedClient = new OAuth2AuthorizedClient(
                clientRegistration, "xxx",
                tokenResponse.getAccessToken(), tokenResponse.getRefreshToken());

        oAuth2AuthorizedClientRepository.saveAuthorizedClient(refreshedAuthorizedClient, null, request, response);
    }

    private @NonNull Converter<OAuth2RefreshTokenGrantRequest, HttpHeaders> addTenantIdHeader() {
        return new Converter<OAuth2RefreshTokenGrantRequest, HttpHeaders>() {

            private Converter<OAuth2RefreshTokenGrantRequest, HttpHeaders> headersConverter = new DefaultOAuth2TokenRequestHeadersConverter<>();

            @Override
            public HttpHeaders convert(OAuth2RefreshTokenGrantRequest source) {
                HttpHeaders headers = headersConverter.convert(source);
                headers.add(TokenConstants.FEIGN_TENANT_CODE_HEADER_NAME, tenantCode);

                return headers;
            }
        };
    }
}
