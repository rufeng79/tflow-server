package com.tflow.function.message.email;

public class EmailCodeConstant {

    /**
     * Key 前缀	作用	过期时间
     * email:code:xxx@xx.com	存储真实验证码	5 分钟
     * email:limit:send:xxx@xx.com	控制发送冷却防狂刷	60 秒
     * email:error:count:xxx@xx.com	记录错误次数 + 锁定	10 分钟
     */
    // 验证码长度
    public static final int CODE_LENGTH = 6;
    // 验证码有效期 分钟
    public static final long CODE_EXPIRE_MIN = 5;
    // 发送冷却时间 秒：同一个邮箱频繁发送限制
    public static final long SEND_COOL_SEC = 60;
    // 最大错误尝试次数
    public static final int MAX_ERROR_TIMES = 3;
    // 错误超限锁定时长 分钟
    public static final long LOCK_EXPIRE_MIN = 10;

    // 缓存key前缀隔离
    public static final String PREFIX_EMAIL_CODE = "email:code:";
    public static final String PREFIX_EMAIL_LIMIT = "email:limit:send:";
    public static final String PREFIX_EMAIL_ERROR = "email:error:count:";
}