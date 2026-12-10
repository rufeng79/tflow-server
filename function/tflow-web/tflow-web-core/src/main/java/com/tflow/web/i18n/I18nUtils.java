package com.tflow.web.i18n;

import com.tflow.function.common.zone.LocaleZoneContext;
import com.tflow.web.utils.SpringContextUtils;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;

import java.util.Locale;

/**
 * 静态 i18n 入口。
 *
 * <p>供无法注入 {@link MessageSource} 的位置使用（静态方法、DTO 注解以外的
 * 值对象、枚举显示名等）。优先从 {@link LocaleZoneContext} 取当前请求的
 * Locale（由 {@code LocaleInterceptor} 写入），再回退到
 * {@link LocaleContextHolder}，最后回退到英文。
 *
 * <p>消息 key 约定：在 {@code i18n/messages*.properties} 中定义同名 key，
 * 至少提供默认（英文）、{@code messages_zh_CN.properties}、
 * {@code messages_en_US.properties} 三份。找不到 key 时返回 key 本身，
 * 便于在测试中暴露缺失的翻译。
 */
public final class I18nUtils {

    private I18nUtils() {
    }

    /**
     * 按当前 Locale 解析消息。
     *
     * @param key  消息 key
     * @param args MessageFormat 参数
     * @return 解析后的消息；无 Spring 上下文或 key 缺失时返回 key
     */
    public static String msg(String key, Object... args) {
        Locale locale = currentLocale();
        try {
            MessageSource messageSource = SpringContextUtils.getApplicationContext()
                    .getBean(MessageSource.class);
            return messageSource.getMessage(key, args, key, locale);
        } catch (Exception ignored) {
            // 纯单元测试等无 Spring 上下文场景：回退到 key 本身
            return key;
        }
    }

    /**
     * 取当前 Locale：请求上下文 → Spring LocaleContext → 英文兜底。
     */
    public static Locale currentLocale() {
        Locale locale = LocaleZoneContext.getLocale();
        if (locale != null) {
            return locale;
        }
        locale = LocaleContextHolder.getLocale();
        return locale != null ? locale : Locale.ENGLISH;
    }
}
