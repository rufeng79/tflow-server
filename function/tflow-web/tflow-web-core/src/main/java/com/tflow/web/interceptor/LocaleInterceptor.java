package com.tflow.web.interceptor;

import com.tflow.function.common.zone.LocaleZoneContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Locale;
import java.util.TimeZone;

public class LocaleInterceptor implements HandlerInterceptor {
    
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        
        Locale locale = LocaleContextHolder.getLocale();
        LocaleZoneContext.setLocale(locale);
        
        TimeZone timeZone = LocaleContextHolder.getTimeZone();
        LocaleZoneContext.setZone(timeZone.toZoneId());
        
        return HandlerInterceptor.super.preHandle(request, response, handler);
    }
    
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            @Nullable Exception ex) throws Exception {
        LocaleZoneContext.clearAll();
        HandlerInterceptor.super.afterCompletion(request, response, handler, ex);
    }
}
