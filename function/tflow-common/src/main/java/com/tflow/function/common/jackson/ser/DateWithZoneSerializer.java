package com.tflow.function.common.jackson.ser;


import com.tflow.function.common.zone.LocaleZoneContext;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ser.std.StdSerializer;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;

public class DateWithZoneSerializer extends StdSerializer<Date> {
    
    public DateWithZoneSerializer(Class<?> t) {
        super(t);
    }
    
    @Override
    public void serialize(Date value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
        if (value == null) {
            gen.writeNull();
            return;
        }
        Instant instant = value.toInstant();
        // 优先取请求上下文时区，没有则用默认东八区
        ZoneId zone = LocaleZoneContext.getZone();
        if (zone == null) {
            zone = ZoneOffset.UTC;
        }
        String result = DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atZone(zone));
        gen.writeString(result);
    }
}