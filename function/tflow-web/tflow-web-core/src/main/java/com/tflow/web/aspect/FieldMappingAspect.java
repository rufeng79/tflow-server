package com.tflow.web.aspect;

import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import com.tflow.web.annotation.FieldMapping;
import com.tflow.web.annotation.FieldMappingStrategy;
import com.tflow.web.annotation.FieldMappings;
import com.tflow.web.annotation.UserIdToUsername;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 字段映射切面
 * <p>
 * 拦截带有 {@link FieldMapping} 或 {@link FieldMappings} 注解的方法，
 * 在方法返回后根据策略将源字段的值映射到目标字段。
 * </p>
 */
@Aspect
@Component
public class FieldMappingAspect {

    @Autowired(required = false)
    private List<FieldMappingHandler> handlers;

    @AfterReturning(pointcut = "@annotation(userIdToUsername)", returning = "result")
    public void processFieldMapping(JoinPoint joinPoint, UserIdToUsername userIdToUsername, Object result) {
        List<Object> resultList = extractResultList(result);
        if (resultList == null || resultList.isEmpty()) {
            return;
        }

        if (userIdToUsername.create()) {
            doMapping("createBy", "createUsername", FieldMappingStrategy.UserIdToUserName, resultList);
        }

        if (userIdToUsername.update()) {
            doMapping("updateBy", "updateUsername", FieldMappingStrategy.UserIdToUserName, resultList);
        }
    }

    /**
     * 拦截带有 {@link FieldMapping} 或 {@link FieldMappings} 注解的方法，
     * 在方法正常返回后执行字段映射逻辑。
     *
     * @param joinPoint    连接点
     * @param fieldMapping 单个字段映射注解
     */
    @AfterReturning(pointcut = "@annotation(fieldMapping)", returning = "result")
    public void processFieldMapping(JoinPoint joinPoint, FieldMapping fieldMapping, Object result) {
        // 1. 返回值有几种情况，这几种情况都要处理
        //   1) 返回是包裹类型的 Result<Object>
        //       a. Object 是 List<Object>
        //       b. Object 是 PageResponse<Object>
        //   2) 返回是普通对象
        // 其他类型不处理
        List<Object> resultList = extractResultList(result);
        if (resultList == null || resultList.isEmpty()) {
            return;
        }

        // 2. 根据不同的类型转换成 List<Object> resultList =
        doMapping(fieldMapping.sourceField(), fieldMapping.targetField(), fieldMapping.strategy(), resultList);
    }

    /**
     * 从返回值中提取 List<Object>
     *
     * @param result 方法返回值
     * @return 提取出的列表，如果不符合任何已知类型则返回 null
     */
    private List<Object> extractResultList(Object result) {
        if (result == null) {
            return null;
        }

        // 情况 1a: Result<Object>，Object 是 List<Object>
        if (result instanceof Result) {
            Result<?> resultWrapper = (Result<?>) result;
            Object data = resultWrapper.getData();
            if (data instanceof List) {
                return new ArrayList<>((List<?>) data);
            }
            // 情况 1b: Result<Object>，Object 是 PageResponse<Object>
            if (data instanceof PageResponse) {
                PageResponse<?> pageResponse = (PageResponse<?>) data;
                return new ArrayList<>(pageResponse.getList());
            }
            // Result<Object> 但 Object 不是 List，当作普通对象处理
            return Collections.singletonList(data);
        }

        // 情况 2: 普通对象，直接包装成列表
        if (!(result instanceof List)) {
            return Collections.singletonList(result);
        }

        // 已经是 List
        return new ArrayList<>((List<?>) result);
    }

    @AfterReturning(pointcut = "@annotation(fieldMappings)", returning = "result")
    public void processFieldMappings(JoinPoint joinPoint, FieldMappings fieldMappings, Object result) {
        Arrays.stream(fieldMappings.value()).forEach(fieldMapping -> processFieldMapping(joinPoint, fieldMapping, result));
    }

    /**
     * 根据策略执行字段映射
     *
     * @param sourceField 源字段名
     * @param targetField 目标字段名
     * @param strategy    映射策略
     * @param result      方法返回值对象
     */
    private void doMapping(String sourceField, String targetField, FieldMappingStrategy strategy, List<Object> result) {

        if (handlers == null) {
            return;
        }
        for (FieldMappingHandler handler : handlers) {
            if (handler.support(strategy)) {
                handler.handle(sourceField, targetField, result);
                return;
            }
        }
    }
}
