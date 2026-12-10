package com.tflow.function.message.email;

public class PhoneCodeConstant {

    /**
     * Key 前缀    作用    过期时间
     * phone:code:138xxxx    存储真实验证码    5 分钟
     * phone:limit:send:138xxxx    控制发送冷却防狂刷    60 秒
     * phone:error:count:138xxxx    记录错误次数 + 锁定    10 分钟
     */
    // 验证码长度
    public static final int CODE_LENGTH = 6;
    // 验证码有效期 分钟
    public static final long CODE_EXPIRE_MIN = 5;
    // 发送冷却时间 秒：同一个手机号频繁发送限制
    public static final long SEND_COOL_SEC = 60;
    // 最大错误尝试次数
    public static final int MAX_ERROR_TIMES = 3;
    // 错误超限锁定时长 分钟
    public static final long LOCK_EXPIRE_MIN = 10;

    // 缓存key前缀隔离
    public static final String PREFIX_PHONE_CODE = "phone:code:";
    public static final String PREFIX_PHONE_LIMIT = "phone:limit:send:";
    public static final String PREFIX_PHONE_ERROR = "phone:error:count:";
}
