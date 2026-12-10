package com.tflow.app.sys.api.feign;

import com.tflow.app.sys.api.dto.PostOption;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.List;

/**
 * 岗位目录的 Feign 端点 —— BPM 的流程授权需要按岗位圈人。
 *
 * <p>目标服务：{@code sys-server} 暴露的 {@code SysPostInternalController}
 * （{@code /internal/post}）。岗位数量有限（一个租户几十到几百个），
 * 一次取全量，由调用方按关键字过滤即可，不必做服务端搜索。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/post"
)
public interface PostFeignClient {

    /**
     * 当前租户的全部在用岗位（含所属部门名称），按部门 + 排序返回
     */
    @GetMapping("/list")
    List<PostOption> listPosts();
}
