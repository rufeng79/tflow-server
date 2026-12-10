package com.tflow.web.aspect;

import com.tflow.web.annotation.FieldMappingStrategy;

import java.util.List;

public  interface FieldMappingHandler<S, T> {

    boolean support(FieldMappingStrategy strategy);

    void handle(String sourceField, String targetField, List<Object> result);
}
