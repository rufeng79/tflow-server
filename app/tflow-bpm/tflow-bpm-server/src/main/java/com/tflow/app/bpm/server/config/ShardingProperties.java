package com.tflow.app.bpm.server.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 分表配置。
 *
 * <p>只描述「分几张、历史表盖到哪一年」这类随环境变化的东西；
 * 表名和分片键写死在 {@link com.tflow.app.bpm.server.support.sharding.ShardingTables} 里，
 * 不跟着配置走 —— 表名改了代码也要改，放进配置只会多一个能配错的地方。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "bpm.sharding")
public class ShardingProperties {

    /** RU 表按 tenant_id 取模的模数，默认三张 */
    private int tenantModulus = 3;

    /**
     * HIS 季度表的起始年份（含）。
     *
     * <p>这个区间只决定 {@code actual-data-nodes} 能识别哪些季度表；
     * 表本身要先用「创建历史表」建出来，否则路由过去会报表不存在。
     */
    private int hisFromYear = 2024;

    /** HIS 季度表的结束年份（含），默认盖到十年后，留够余量 */
    private int hisToYear = 2035;

    /** 物理连接池大小：Flowable 和业务表共用一个池 */
    private int maximumPoolSize = 20;
}
