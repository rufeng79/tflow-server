package com.tflow.function.common.utils;

import com.tflow.function.common.struct.Result;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

public class ResponseUtils {

    public static void writeJson(HttpServletResponse response, JsonMapper jsonMapper, Result<?> result) throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setStatus(HttpServletResponse.SC_OK);
        response.getWriter().write(jsonMapper.writeValueAsString(result));
    }
}
