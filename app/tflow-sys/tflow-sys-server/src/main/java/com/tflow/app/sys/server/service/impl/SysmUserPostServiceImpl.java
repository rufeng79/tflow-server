package com.tflow.app.sys.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.dto.SysmUserPostCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserPostUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPosition;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.entity.SysmUserPost;
import com.tflow.app.sys.server.mapper.SysmPositionMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.mapper.SysmUserMapper;
import com.tflow.app.sys.server.mapper.SysmUserPostMapper;
import com.tflow.app.sys.server.response.SysmUserPostResponse;
import com.tflow.app.sys.server.service.SysmDeptService;
import com.tflow.app.sys.server.service.SysmUserPostService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.app.sys.server.support.UserRedundantRefresher;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 新版「系统管理」用户-岗位服务实现 —— docs/API.md §16.6。
 */
@Service
@RequiredArgsConstructor
public class SysmUserPostServiceImpl extends ServiceImpl<SysmUserPostMapper, SysmUserPost>
        implements SysmUserPostService {

    private final SysmUserMapper userMapper;
    private final SysmPostMapper postMapper;
    private final SysmPositionMapper positionMapper;
    private final SysmDeptService deptService;
    private final UserRedundantRefresher redundantRefresher;
    private final SysUserPermissionSnapshotService snapshotService;

    @Override
    public List<SysmUserPostResponse> listUserPosts(Long userId) {
        List<SysmUserPost> relations = baseMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .orderByAsc(SysmUserPost::getId));
        return toResponses(relations);
    }

    @Override
    public List<SysmUserPostResponse> listActiveUserPosts(Long userId) {
        List<SysmUserPost> relations = baseMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .eq(SysmUserPost::getStatus, 1)
                .orderByAsc(SysmUserPost::getId));
        return toResponses(relations);
    }

    @Override
    @Transactional
    public SysmUserPostResponse createUserPost(SysmUserPostCreateRequest request) {
        SystemErrors.require(request.getUserId() != null, "USER-POST-400", "system.userpost.user.notfound");
        SysmUser user = userMapper.selectById(request.getUserId());
        SystemErrors.require(user != null, "USER-POST-400", "system.userpost.user.notfound");
        // 部门由岗位决定，所以这里不再要求用户先有部门 —— 分配岗位本身就是给他一个部门
        SystemErrors.require(request.getPostId() != null && postMapper.selectById(request.getPostId()) != null,
                "USER-POST-400", "system.userpost.post.notfound");
        SystemErrors.require(!exists(request.getUserId(), request.getPostId()),
                "USER-POST-409", "system.userpost.duplicate");

        SysmUserPost relation = new SysmUserPost();
        relation.setUserId(request.getUserId());
        relation.setPostId(request.getPostId());
        relation.setStartAt(request.getStartAt() == null ? new Date() : request.getStartAt());
        relation.setEndAt(request.getEndAt());
        relation.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        baseMapper.insert(relation);

        // 分配岗位时只能指定「默认岗位」—— 当前登录岗位是用户自己的选择，不在这里改。
        // 离任记录不参与默认岗位，避免一上来就挂在一条无效记录上。
        if (Boolean.TRUE.equals(request.getIsDefault()) && relation.getStatus() == 1) {
            redundantRefresher.switchDefaultPost(relation.getUserId(), relation.getId());
        }
        // 补齐默认 / 当前岗位：首次分配岗位时当前岗位也落在这一条上
        redundantRefresher.ensurePosts(relation.getUserId());
        // 岗位变了 → 角色 / 权限集合变了，刷新鉴权快照
        snapshotService.refreshUser(relation.getUserId());
        return toResponse(relation);
    }

    @Override
    @Transactional
    public SysmUserPostResponse updateUserPost(Long id, SysmUserPostUpdateRequest request) {
        SysmUserPost relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "USER-POST-404", "system.userpost.notfound");

        if (request.getStartAt() != null) {
            relation.setStartAt(request.getStartAt());
        }
        if (request.hasEndAt()) {
            // 传 null 表示恢复在职
            relation.setEndAt(request.getEndAt());
        }
        if (request.getStatus() != null) {
            relation.setStatus(request.getStatus());
        }
        baseMapper.updateById(relation);
        if (relation.getStatus() != null && relation.getStatus() == 0) {
            // 离任的记录不能再占着默认 / 当前岗位，否则恢复在职时会跟别人抢
            redundantRefresher.clearFlags(id);
        }
        if (request.getStatus() != null) {
            // 可能把当前 / 默认岗位设成了离任 —— 要重新挑一个，否则用户会失去部门
            redundantRefresher.ensurePosts(relation.getUserId());
        } else {
            // 只改了起止时间 —— 用户表里的岗位 id list 同步一下即可
            redundantRefresher.refreshUser(relation.getUserId());
        }
        // 在职 / 离任会改变角色集合，快照跟着重算
        snapshotService.refreshUser(relation.getUserId());
        return toResponse(relation);
    }

    @Override
    @Transactional
    public SysmUserPostResponse deleteUserPost(Long id) {
        SysmUserPost relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "USER-POST-404", "system.userpost.notfound");
        baseMapper.deleteById(id);
        // 删掉的可能正是默认 / 当前岗位 —— 两个标记都要重新兜底
        redundantRefresher.ensurePosts(relation.getUserId());
        snapshotService.refreshUser(relation.getUserId());
        return toResponse(relation);
    }

    @Override
    @Transactional
    public SysmUserPostResponse setDefaultUserPost(Long id) {
        SysmUserPost relation = baseMapper.selectById(id);
        SystemErrors.require(relation != null, "USER-POST-404", "system.userpost.notfound");
        requireActive(relation);
        // 只改默认岗位，不动用户当前登录岗位
        redundantRefresher.switchDefaultPost(relation.getUserId(), relation.getId());
        return toResponse(baseMapper.selectById(id));
    }

    @Override
    @Transactional
    public SysmUserPostResponse switchOwnCurrentPost(Long userId, Long postId) {
        SystemErrors.require(userId != null, "401", "system.currentuser.notlogin");
        SystemErrors.require(postId != null, "USER-POST-400", "system.userpost.post.notfound");
        // 只允许切到自己名下、仍在职的岗位
        SysmUserPost relation = baseMapper.selectOne(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .eq(SysmUserPost::getPostId, postId)
                .last("LIMIT 1"));
        SystemErrors.require(relation != null, "USER-POST-404", "system.userpost.notfound");
        requireActive(relation);
        // 切换岗位只改 is_current —— 默认岗位是管理员在「分配岗位」里维护的口径
        redundantRefresher.switchCurrentPost(userId, relation.getId());
        return toResponse(baseMapper.selectById(relation.getId()));
    }

    /**
     * 只有在职的任职记录才能当默认 / 当前岗位 —— 离任岗位对应的部门已经不是他的了
     */
    private void requireActive(SysmUserPost relation) {
        SystemErrors.require(relation.getStatus() != null && relation.getStatus() == 1,
                "USER-POST-400", "system.userpost.notactive");
    }

    /**
     * 同一用户 + 同一岗位只能有一条记录
     */
    private boolean exists(Long userId, Long postId) {
        return baseMapper.exists(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .eq(SysmUserPost::getPostId, postId));
    }

    private List<SysmUserPostResponse> toResponses(List<SysmUserPost> relations) {
        if (relations.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> postIds = relations.stream()
                .map(SysmUserPost::getPostId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, SysmPost> postMap = new HashMap<>();
        if (!postIds.isEmpty()) {
            for (SysmPost post : postMapper.selectBatchIds(postIds)) {
                postMap.put(post.getId(), post);
            }
        }
        Map<Long, String> deptNameMap = deptService.getDeptNameMap();
        Map<Long, SysmPosition> positionMap = loadPositionMap(postMap.values().stream().toList());

        List<SysmUserPostResponse> list = new ArrayList<>();
        for (SysmUserPost relation : relations) {
            SysmUserPostResponse response = new SysmUserPostResponse();
            BeanUtils.copyProperties(relation, response);
            SysmPost post = postMap.get(relation.getPostId());
            if (post == null) {
                response.setPostName("-");
                response.setPostCode("-");
                response.setDeptName("-");
                response.setPosName("-");
            } else {
                response.setPostName(post.getPostName());
                response.setPostCode(post.getPostCode());
                response.setDeptId(post.getDeptId());
                response.setDeptName(post.getDeptId() == null
                        ? "-" : deptNameMap.getOrDefault(post.getDeptId(), "-"));
                response.setPositionId(post.getPositionId());
                SysmPosition position = positionMap.get(post.getPositionId());
                response.setPosName(position == null ? "-" : position.getPosName());
            }
            list.add(response);
        }
        return list;
    }

    private SysmUserPostResponse toResponse(SysmUserPost relation) {
        return toResponses(List.of(relation)).get(0);
    }

    private Map<Long, SysmPosition> loadPositionMap(List<SysmPost> posts) {
        List<Long> positionIds = posts.stream()
                .map(SysmPost::getPositionId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (positionIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, SysmPosition> map = new HashMap<>();
        for (SysmPosition position : positionMapper.selectBatchIds(positionIds)) {
            map.put(position.getId(), position);
        }
        return map;
    }
}
