package com.tflow.web.utils;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;

public class WebUtils {
    /**
     * 清除Cookie
     *
     * @param response   响应
     * @param cookieName cookie名称
     * @param path       路径，写入时是什么路径这里就要填什么
     * @param domain     域名，没有就传null
     */
    public static void clearCookie(HttpServletResponse response, String cookieName, String path, String domain) {
        Cookie cookie = new Cookie(cookieName, null);
        cookie.setMaxAge(0); // 过期时间0，立即删除
        cookie.setPath(path);

        if (StringUtils.hasText(domain)) {
            cookie.setDomain(domain);
        }

        // 如果当初设置了 Secure、HttpOnly、SameSite，这里必须原样加上！
//        cookie.setSecure(true);
        cookie.setHttpOnly(true);

        response.addCookie(cookie);
    }
}
