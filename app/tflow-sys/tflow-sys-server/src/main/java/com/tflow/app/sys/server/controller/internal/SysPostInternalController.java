package com.tflow.app.sys.server.controller.internal;

import com.tflow.app.sys.api.dto.PostOption;
import com.tflow.app.sys.api.feign.PostFeignClient;
import com.tflow.app.sys.server.service.SysmPostService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 岗位目录内部接口 —— 供其它模块的 {@link PostFeignClient} 调用。
 *
 * <p>只回「启用」的岗位：停用岗位不该再被授权、也不该再接到新任务。
 */
@RestController
@RequestMapping("/internal/post")
@RequiredArgsConstructor
public class SysPostInternalController implements PostFeignClient {

    private final SysmPostService postService;

    @Override
    public List<PostOption> listPosts() {
        return postService.listAllPosts(null, null).stream()
                .filter(post -> post.getStatus() == null || post.getStatus() == 1)
                .map(post -> new PostOption(post.getId(), post.getPostName(), post.getPostCode(),
                        post.getDeptId(), post.getDeptName()))
                .toList();
    }
}
