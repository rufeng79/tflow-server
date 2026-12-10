package com.tflow.web.locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.TimeZoneAwareLocaleContext;
import org.springframework.web.servlet.LocaleContextResolver;
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver;

import java.util.Locale;
import java.util.TimeZone;

public class HeaderLocaleAndZoneResolver implements LocaleContextResolver {

    public static final String LOCALE_REQUEST_ATTRIBUTE_NAME = HeaderLocaleAndZoneResolver.class.getName() + ".LOCALE";

    public static final String TIME_ZONE_REQUEST_ATTRIBUTE_NAME =
            HeaderLocaleAndZoneResolver.class.getName() + ".TIME_ZONE";

    public static final String TIME_ZONE_HEADER_NAME = "X-Timezone";

    private final AcceptHeaderLocaleResolver localeResolver = new AcceptHeaderLocaleResolver();

    public HeaderLocaleAndZoneResolver() {
        localeResolver.setDefaultLocale(Locale.ENGLISH);
    }

    @Override
    public LocaleContext resolveLocaleContext(@NonNull HttpServletRequest request) {
        parse(request);
        return new TimeZoneAwareLocaleContext() {
            @Override
            public @Nullable Locale getLocale() {
                return (Locale) request.getAttribute(LOCALE_REQUEST_ATTRIBUTE_NAME);
            }

            @Override
            public @Nullable TimeZone getTimeZone() {
                return (TimeZone) request.getAttribute(TIME_ZONE_REQUEST_ATTRIBUTE_NAME);
            }
        };
    }

    private void parse(HttpServletRequest request) {
        Locale locale = localeResolver.resolveLocale(request);

        String tzId = request.getHeader(TIME_ZONE_HEADER_NAME);
        TimeZone zone;
        if (tzId == null || tzId.isEmpty()) {
            zone = TimeZone.getTimeZone("UTC");
        } else {
            zone = TimeZone.getTimeZone(tzId);
        }

        request.setAttribute(LOCALE_REQUEST_ATTRIBUTE_NAME, locale);
        request.setAttribute(TIME_ZONE_REQUEST_ATTRIBUTE_NAME, zone);
    }

    @Override
    public void setLocaleContext(HttpServletRequest request, @Nullable HttpServletResponse response,
                                 @Nullable LocaleContext localeContext) {
        // todo 暂时空实现
    }
}