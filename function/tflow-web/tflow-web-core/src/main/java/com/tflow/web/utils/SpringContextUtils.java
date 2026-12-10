package com.tflow.web.utils;

import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.util.Assert;

public class SpringContextUtils {
    
    private static ApplicationContext applicationContext;
    
    public static void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        SpringContextUtils.applicationContext = applicationContext;
    }
    
    public static ApplicationContext getApplicationContext() {
        Assert.notNull(SpringContextUtils.applicationContext, "SpringContextUtils is not initialized");
        return SpringContextUtils.applicationContext;
    }
}
