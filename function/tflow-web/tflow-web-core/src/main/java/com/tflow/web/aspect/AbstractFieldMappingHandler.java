package com.tflow.web.aspect;

import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public abstract class AbstractFieldMappingHandler<S, T> implements FieldMappingHandler<S, T> {

    public void handle(String sourceField, String targetField, List<Object> result) {
        if (result == null || result.isEmpty()) {
            return;
        }

        List<S> sourceFieldValues = getSourceFieldValues(sourceField, result);
        if (sourceFieldValues.isEmpty()) {
            return;
        }

        // 2. 获取 targetField 值的 map
        Map<S, T> map = getTargetFieldValues(sourceFieldValues);

        // 3. 遍历 result，进行填充
        for (Object item : result) {
            try {
                Object sourceFieldValue = getFieldValue(item, sourceField);
                if (sourceFieldValue != null) {
                    T username = map.get(sourceFieldValue);
                    setFieldValue(item, targetField, username);
                }
            } catch (Exception ignored) {
            }
        }
    }

    protected List<S> getSourceFieldValues(String sourceField, List<Object> result) {
        // 1. 获取 sourceField 值的列表
        List<S> userIds = new ArrayList<>();
        for (Object item : result) {
            try {
                Object userId = getFieldValue(item, sourceField);
                if (userId != null) {
                    userIds.add((S) userId);
                }
            } catch (Exception ignored) {
            }
        }
        return userIds;
    }

    protected abstract Map<S, T> getTargetFieldValues(List<S> sourceFieldValues);

    protected Object getFieldValue(Object obj, String fieldName) {
        String getterName = "get" + capitalize(fieldName);
        try {
            Method method = ReflectionUtils.findMethod(obj.getClass(), getterName);
            if (method == null) {
                return null;
            }
            return method.invoke(obj);
        } catch (Exception e) {
            return null;
        }
    }


    protected void setFieldValue(Object obj, String fieldName, Object value) { //setCreateUsername
        String setterName = "set" + capitalize(fieldName);
        try {
            Method method = ReflectionUtils.findMethod(obj.getClass(), setterName, value.getClass());
            if (method == null) {
                return;
            }
            method.invoke(obj, value);
        } catch (Exception ignored) {
        }
    }

    protected String capitalize(String str) {
        if (str == null || str.isEmpty()) {
            return str;
        }
        return Character.toUpperCase(str.charAt(0)) + str.substring(1);
    }
}
