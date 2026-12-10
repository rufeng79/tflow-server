package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * §13.7 按实例查询当前任务响应
 */
@Data
public class CurrentTaskResponse {

    private TaskItem task;
}
