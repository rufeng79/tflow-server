package com.tflow.function.common.jackson.module;

import tools.jackson.databind.module.SimpleModule;
import tools.jackson.databind.ser.std.ToStringSerializer;

public class LongModule extends SimpleModule {
    
    public LongModule() {
        super("LongModule");
        this.addSerializer(Long.class, ToStringSerializer.instance);
        this.addSerializer(Long.TYPE, ToStringSerializer.instance);
    }
}