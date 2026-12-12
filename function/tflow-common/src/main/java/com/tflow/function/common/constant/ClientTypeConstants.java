package com.tflow.function.common.constant;

/**
 * 客户端类型请求头契约：由网关解析 User-Agent 后写入，后台应用直接读取。
 *
 * <p>头名和取值在网关与后台应用之间共享，修改时需保证两边同步。
 */
public final class ClientTypeConstants {

    /** 客户端类型请求头名 */
    public static final String HEADER_NAME = "X-Client-Type";

    /** 移动端 */
    public static final String MOBILE = "mobile";

    /** Web 端（含无 User-Agent 的请求） */
    public static final String WEB = "web";

    private ClientTypeConstants() {
    }
}
