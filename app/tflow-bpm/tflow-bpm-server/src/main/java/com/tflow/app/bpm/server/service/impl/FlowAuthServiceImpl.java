package com.tflow.app.bpm.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.tflow.app.bpm.server.dto.FlowAuthResponse;
import com.tflow.app.bpm.server.dto.FlowAuthSaveRequest;
import com.tflow.app.bpm.server.dto.FlowAuthSubject;
import com.tflow.app.bpm.server.entity.FlowAuth;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.mapper.normal.FlowAuthMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowDefinitionMapper;
import com.tflow.app.bpm.server.service.FlowAuthService;
import com.tflow.app.sys.api.dto.PostOption;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.api.feign.PostFeignClient;
import com.tflow.app.sys.api.feign.UserFeignClient;
import com.tflow.function.common.security.UserUtils;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 流程授权服务实现。
 *
 * <p>授权关系只存 id（{@code post_id} / {@code user_id}），名称每次都向 sys-server 实时取 ——
 * 岗位改名、用户换姓名之后授权页立刻就是新名字，不用同步冗余字段。
 *
 * <p>sys-server 不可用时只降级成「名字显示成 id」，不影响保存：
 * 授权本身是幂等的 id 集合，跟名称没关系。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FlowAuthServiceImpl implements FlowAuthService {

    /**
     * 「这个流程没有任何授权记录」—— 没配授权就是不限制
     */
    private static final String NO_AUTH_SQL =
            "NOT EXISTS (SELECT 1 FROM bpm_flow_auth fa WHERE fa.flow_definition_id = bpm_flow_definition.id)";

    /**
     * 「授权名单里命中当前岗位 / 当前用户」
     *
     * <p>两个 {@code {n}} 占位符分别对应岗位 id、用户 id，由 MyBatis-Plus 参数化绑定。
     */
    private static final String MATCHED_SQL =
            "EXISTS (SELECT 1 FROM bpm_flow_auth fa WHERE fa.flow_definition_id = bpm_flow_definition.id"
                    + " AND ((fa.auth_type = 'post' AND fa.post_id = {0})"
                    + " OR (fa.auth_type = 'user' AND fa.user_id = {1})))";

    private final FlowAuthMapper authMapper;
    private final FlowDefinitionMapper definitionMapper;
    private final PostFeignClient postFeignClient;
    private final UserFeignClient userFeignClient;

    @Override
    public FlowAuthResponse getAuth(Long flowDefinitionId) {
        requireDefinition(flowDefinitionId);

        List<FlowAuth> rows = authMapper.selectList(new LambdaQueryWrapper<FlowAuth>()
                .eq(FlowAuth::getFlowDefinitionId, flowDefinitionId)
                .orderByAsc(FlowAuth::getId));

        Set<Long> postIds = new LinkedHashSet<>();
        Set<Long> userIds = new LinkedHashSet<>();
        for (FlowAuth row : rows) {
            if (FlowAuth.AUTH_TYPE_POST.equals(row.getAuthType()) && row.getPostId() != null) {
                postIds.add(row.getPostId());
            } else if (FlowAuth.AUTH_TYPE_USER.equals(row.getAuthType()) && row.getUserId() != null) {
                userIds.add(row.getUserId());
            }
        }

        FlowAuthResponse response = new FlowAuthResponse();
        response.setFlowDefinitionId(flowDefinitionId);
        response.setPosts(toPostSubjects(postIds));
        response.setUsers(toUserSubjects(userIds));
        return response;
    }

    @Override
    @Transactional
    public FlowAuthResponse saveAuth(Long flowDefinitionId, FlowAuthSaveRequest request) {
        requireDefinition(flowDefinitionId);

        List<Long> postIds = distinct(request == null ? null : request.getPostIds());
        List<Long> userIds = distinct(request == null ? null : request.getUserIds());

        // 整份替换：先清空这个流程的授权，再按新名单插入
        authMapper.delete(new LambdaQueryWrapper<FlowAuth>()
                .eq(FlowAuth::getFlowDefinitionId, flowDefinitionId));

        for (Long postId : postIds) {
            FlowAuth auth = new FlowAuth();
            auth.setFlowDefinitionId(flowDefinitionId);
            auth.setAuthType(FlowAuth.AUTH_TYPE_POST);
            auth.setPostId(postId);
            authMapper.insert(auth);
        }
        for (Long userId : userIds) {
            FlowAuth auth = new FlowAuth();
            auth.setFlowDefinitionId(flowDefinitionId);
            auth.setAuthType(FlowAuth.AUTH_TYPE_USER);
            auth.setUserId(userId);
            authMapper.insert(auth);
        }

        log.info("流程授权已更新：definition={}，岗位 {} 个，用户 {} 个，操作人={}",
                flowDefinitionId, postIds.size(), userIds.size(), UserUtils.currentUserId());
        return getAuth(flowDefinitionId);
    }

    @Override
    public List<FlowAuthSubject> listPostOptions() {
        try {
            List<PostOption> posts = postFeignClient.listPosts();
            if (posts == null) {
                return List.of();
            }
            List<FlowAuthSubject> subjects = new ArrayList<>(posts.size());
            for (PostOption post : posts) {
                subjects.add(new FlowAuthSubject(post.id(), post.postName(), post.postCode(), post.deptName()));
            }
            return subjects;
        } catch (RuntimeException e) {
            log.warn("查询岗位候选失败，授权页岗位下拉为空", e);
            return List.of();
        }
    }

    @Override
    public List<FlowAuthSubject> searchUsers(String keyword) {
        try {
            List<UserSummary> users = userFeignClient.searchUsers(keyword == null ? "" : keyword.trim(), 20);
            if (users == null) {
                return List.of();
            }
            List<FlowAuthSubject> subjects = new ArrayList<>(users.size());
            for (UserSummary user : users) {
                String name = user.displayName() == null || user.displayName().isBlank()
                        ? user.username() : user.displayName();
                subjects.add(new FlowAuthSubject(user.id(), name, user.username(), null));
            }
            return subjects;
        } catch (RuntimeException e) {
            log.warn("搜索用户候选失败，授权页用户下拉为空", e);
            return List.of();
        }
    }

    @Override
    public void applyStartableFilter(LambdaQueryWrapper<FlowDefinition> wrapper, Long postId, Long userId) {
        wrapper.and(w -> w.apply(NO_AUTH_SQL).or().apply(MATCHED_SQL, postId, userId));
    }

    @Override
    public boolean canStart(Long flowDefinitionId, Long postId, Long userId) {
        if (flowDefinitionId == null) {
            return false;
        }
        long total = authMapper.selectCount(new LambdaQueryWrapper<FlowAuth>()
                .eq(FlowAuth::getFlowDefinitionId, flowDefinitionId));
        if (total == 0) {
            // 没配授权 = 不限制
            return true;
        }
        LambdaQueryWrapper<FlowAuth> matched = new LambdaQueryWrapper<FlowAuth>()
                .eq(FlowAuth::getFlowDefinitionId, flowDefinitionId)
                .and(w -> w.eq(FlowAuth::getAuthType, FlowAuth.AUTH_TYPE_POST).eq(FlowAuth::getPostId, postId)
                        .or(inner -> inner.eq(FlowAuth::getAuthType, FlowAuth.AUTH_TYPE_USER)
                                .eq(FlowAuth::getUserId, userId)));
        return authMapper.selectCount(matched) > 0;
    }

    // ==================== 私有方法 ====================

    private void requireDefinition(Long flowDefinitionId) {
        if (flowDefinitionId == null || definitionMapper.selectById(flowDefinitionId) == null) {
            throw new BizException("validation.flow.notfound");
        }
    }

    /**
     * 去重并剔除 null —— 前端多选可能带重复 id
     */
    private List<Long> distinct(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Set<Long> values = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null) {
                values.add(id);
            }
        }
        return List.copyOf(values);
    }

    /**
     * 岗位 id → 展示信息；取不到的岗位显示成 {@code #id}，避免整页报错
     */
    private List<FlowAuthSubject> toPostSubjects(Set<Long> postIds) {
        if (postIds.isEmpty()) {
            return List.of();
        }
        List<FlowAuthSubject> all = listPostOptions();
        List<FlowAuthSubject> result = new ArrayList<>(postIds.size());
        for (Long postId : postIds) {
            FlowAuthSubject found = all.stream()
                    .filter(subject -> Objects.equals(subject.getId(), postId))
                    .findFirst()
                    .orElse(null);
            result.add(found != null ? found : new FlowAuthSubject(postId, "#" + postId, null, null));
        }
        return result;
    }

    /**
     * 用户 id → 展示信息；逐个查 sys-server（授权的用户通常只有几个）
     */
    private List<FlowAuthSubject> toUserSubjects(Set<Long> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        List<FlowAuthSubject> result = new ArrayList<>(userIds.size());
        for (Long userId : userIds) {
            result.add(toUserSubject(userId));
        }
        return result;
    }

    private FlowAuthSubject toUserSubject(Long userId) {
        try {
            UserInfo user = userFeignClient.getById(userId);
            if (user == null) {
                return new FlowAuthSubject(userId, "#" + userId, null, null);
            }
            String name = user.getDisplayName() == null || user.getDisplayName().isBlank()
                    ? user.getUsername() : user.getDisplayName();
            return new FlowAuthSubject(userId, name, user.getUsername(), null);
        } catch (RuntimeException e) {
            log.warn("查询用户 {} 失败，授权列表用 id 兜底", userId, e);
            return new FlowAuthSubject(userId, "#" + userId, null, null);
        }
    }
}
