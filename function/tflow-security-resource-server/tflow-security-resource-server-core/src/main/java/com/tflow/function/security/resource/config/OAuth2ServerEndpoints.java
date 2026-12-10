package com.tflow.function.security.resource.config;

/**
 * 授权服务器地址 —— 各资源服务器模块按自己的部署形态提供。
 *
 * <p><b>两个地址要分开：</b>
 * <ul>
 *   <li>{@code authorizationBaseUri} 是给浏览器跳转用的，必须是用户能访问到的地址
 *       （内部部署形如 {@code https://dev.auth.myservice.xin}）；</li>
 *   <li>{@code backendBaseUri} 是本进程反向调用授权服务器用的，内部部署走服务名
 *       （形如 {@code http://auth-server}），外部部署没有服务发现，只能走公网域名。</li>
 * </ul>
 * 把两者混成一个值，内网服务名会被拼进浏览器地址，公网域名又会把内网调用拖出去绕一圈。
 *
 * @param authorizationBaseUri 授权端点（{@code /oauth2/authorize}）的基址，含 scheme
 * @param backendBaseUri       取 token / 拉 JWKS 的基址，含 scheme
 */
public record OAuth2ServerEndpoints(String authorizationBaseUri, String backendBaseUri) {

    private static final String AUTH_SERVER_PATH = "/api/auth-server/oauth2";

    public OAuth2ServerEndpoints {
        authorizationBaseUri = trimTrailingSlash(authorizationBaseUri);
        backendBaseUri = trimTrailingSlash(backendBaseUri);
    }

    /**
     * 浏览器跳转的授权端点
     */
    public String authorizationUri() {
        return authorizationBaseUri + AUTH_SERVER_PATH + "/authorize";
    }

    /**
     * 授权码换 token 的端点
     */
    public String tokenUri() {
        return backendBaseUri + AUTH_SERVER_PATH + "/token";
    }

    /**
     * 拉取验签公钥的端点
     */
    public String jwkSetUri() {
        return backendBaseUri + AUTH_SERVER_PATH + "/jwks";
    }

    private static String trimTrailingSlash(String uri) {
        if (uri == null || uri.isEmpty()) {
            return "";
        }
        return uri.endsWith("/") ? uri.substring(0, uri.length() - 1) : uri;
    }
}
