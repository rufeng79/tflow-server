package com.tflow.web.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 字段映射注解
 *
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface FieldMapping {

    /** 源字段名 */
    String sourceField();

    /** 目标字段名 */
    String targetField();

    /** 映射策略 */
    FieldMappingStrategy strategy();
}
