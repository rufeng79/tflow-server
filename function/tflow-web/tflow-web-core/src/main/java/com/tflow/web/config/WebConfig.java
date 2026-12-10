package com.tflow.web.config;

import com.tflow.function.common.jackson.module.DateTimeModule;
import com.tflow.function.common.jackson.module.LongModule;
import com.tflow.function.common.yml.YamlPropertySourceFactory;
import com.tflow.web.exception.GlobalExceptionHandler;
import com.tflow.web.filter.TraceIdFilter;
import com.tflow.web.interceptor.LocaleInterceptor;
import com.tflow.web.locale.HeaderLocaleAndZoneResolver;
import io.micrometer.tracing.Tracer;
import org.jspecify.annotations.NonNull;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.Ordered;
import org.springframework.core.convert.converter.Converter;
import org.springframework.format.FormatterRegistry;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.json.JsonMapper;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;

@Configuration
@PropertySource(value = "classpath:web.yml", factory = YamlPropertySourceFactory.class)
public class WebConfig implements WebMvcConfigurer {

    /**
     * 序列化和反序列化格式：2011-12-03T10:15:30+01:00
     *
     * @return
     */
    @Bean
    public JsonMapperBuilderCustomizer jsonMapperBuilderCustomizer() {
        return new JsonMapperBuilderCustomizer() {
            @Override
            public void customize(JsonMapper.@NonNull Builder builder) {
                builder.addModule(new DateTimeModule());
                builder.addModule(new LongModule());
            }
        };
    }

    /**
     * 解析格式 2011-12-03T10:15:30
     *
     * @param registry
     */
    @Override
    public void addFormatters(@NonNull FormatterRegistry registry) {
        registry.addConverter(new StringToDateConverter());
    }

    @Bean
    @Primary
    public LocaleResolver localeResolver() {
        return new HeaderLocaleAndZoneResolver();
    }

    /**
     * 所有接口统一在响应头回传 traceId，方便前端/调用方定位日志。
     * 排在 observation filter（HIGHEST_PRECEDENCE + 1）之后，才能拿到当前 span 的 traceId；
     * 同时早于 security filter（默认 -100），安全校验失败时也有响应头。
     */
    @Bean
    public FilterRegistrationBean<TraceIdFilter> traceIdFilter(Tracer tracer) {
        FilterRegistrationBean<TraceIdFilter> registration =
                new FilterRegistrationBean<>(new TraceIdFilter(tracer));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new LocaleInterceptor());
    }

    private static class StringToDateConverter implements Converter<String, Date> {

        @Override
        public Date convert(String source) {
            ZonedDateTime zdt = ZonedDateTime.parse(source, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            return Date.from(zdt.toInstant());
        }
    }


    @Bean
    public GlobalExceptionHandler globalExceptionHandler(MessageSource messageSource) {
        return new GlobalExceptionHandler(messageSource);
    }
}
