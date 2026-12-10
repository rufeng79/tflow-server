package com.tflow.function.common.jackson.deser;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;

public class DateWithZoneDeserializer extends StdDeserializer<Date> {
    
    public DateWithZoneDeserializer(Class<?> vc) {
        super(vc);
    }
    
    @Override
    public Date deserialize(JsonParser p, DeserializationContext ctxt) throws JacksonException {
        String text = p.getString();
        if (text == null || text.trim().isBlank()) {
            return null;
        }
        ZonedDateTime zdt = ZonedDateTime.parse(text, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        return Date.from(zdt.toInstant());
    }
}