package com.tflow.app.auth.server.security.handler;

import com.tflow.function.common.struct.Result;
import com.tflow.function.common.utils.ResponseUtils;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.web.servlet.LocaleResolver;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.Locale;

@RequiredArgsConstructor
public class AjaxAuthenticationFailureHandler implements AuthenticationFailureHandler {

    private final JsonMapper jsonMapper;
    private final LocaleResolver localeResolver;
    private final MessageSource messageSource;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException, ServletException {
        Locale locale = localeResolver.resolveLocale(request);

        Result<String> result = Result.error(messageSource.getMessage("validation.user.notfound", null, null, locale));
        ResponseUtils.writeJson(response, jsonMapper, result);
    }
}
