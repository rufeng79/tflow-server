package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.List;

/**
 * §13.7 设计器操作目录响应包装
 */
@Data
public class OperationsResponse {

    private List<Operation> operations;
}