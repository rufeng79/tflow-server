package com.tflow.function.common.jackson.module;

import com.tflow.function.common.jackson.deser.DateWithZoneDeserializer;
import com.tflow.function.common.jackson.ser.DateWithZoneSerializer;
import tools.jackson.databind.module.SimpleModule;

import java.util.Date;

public class DateTimeModule extends SimpleModule {
    
    public DateTimeModule() {
        super("DateTimeModule");
        addSerializer(Date.class, new DateWithZoneSerializer(Date.class));
        addDeserializer(Date.class, new DateWithZoneDeserializer(Date.class));
    }
}
