package com.tflow.web.utils;

import com.tflow.web.exception.BizException;

public abstract class AssertUtils {

    public static void assertTrue(boolean expression, String errorMessage) {
        if (!expression) {
            throw new BizException(errorMessage);
        }
    }

    public static void assertTrue(boolean expression, String errorCode, String errorMessage) {
        if (!expression) {
            throw new BizException(errorCode, errorMessage);
        }
    }
}
