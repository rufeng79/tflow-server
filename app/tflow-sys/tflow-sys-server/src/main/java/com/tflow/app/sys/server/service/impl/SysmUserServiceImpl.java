package com.tflow.app.sys.server.service.impl;

import com.alibaba.excel.exception.ExcelRuntimeException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.api.dto.CandidateSelector;
import com.tflow.app.sys.api.dto.DataScopeType;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.server.dto.CurrentUserPasswordRequest;
import com.tflow.app.sys.server.dto.CurrentUserUpdateRequest;
import com.tflow.app.sys.server.dto.SysmUserCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPosition;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.entity.SysmPostRole;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.entity.SysmUserExtraRole;
import com.tflow.app.sys.server.entity.SysmUserPost;
import com.tflow.app.sys.server.mapper.SysmPositionMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.mapper.SysmPostRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.mapper.SysmUserExtraRoleMapper;
import com.tflow.app.sys.server.mapper.SysmUserMapper;
import com.tflow.app.sys.server.mapper.SysmUserPostMapper;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmUserCreateResponse;
import com.tflow.app.sys.server.response.SysmUserPasswordResponse;
import com.tflow.app.sys.server.response.SysmUserResponse;
import com.tflow.app.sys.server.response.SysmUserSimpleResponse;
import com.tflow.app.sys.server.service.SysmDeptService;
import com.tflow.app.sys.server.service.SysmPositionService;
import com.tflow.app.sys.server.service.SysmUserService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.support.DataScopeFields;
import com.tflow.app.sys.server.support.ExcelSupport;
import com.tflow.app.sys.server.support.ImportCounter;
import com.tflow.app.sys.server.support.RandomPasswordGenerator;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.app.sys.server.support.UserRedundantRefresher;
import com.tflow.function.common.security.RoleScope;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.zone.LocaleZoneContext;
import com.tflow.function.message.email.api.IEmailSendService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.context.MessageSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 新版「系统管理」用户服务实现 —— docs/API.md §16.3。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SysmUserServiceImpl extends ServiceImpl<SysmUserMapper, SysmUser> implements SysmUserService {

    /**
     * 冗余展示字段里多个名字之间的分隔符
     */
    private static final String NAME_SEPARATOR = "、";

    /**
     * 职务等级历史数据为空时的默认值 —— 与 SysmPositionServiceImpl 保持一致
     */
    private static final int DEFAULT_POS_LEVEL = 100;

    /**
     * 邮箱格式 —— 导入时校验
     */
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /**
     * 手机号格式 —— 个人设置（docs/API.md §1.12）校验：11 位、以 1 开头
     */
    private static final Pattern PHONE_PATTERN = Pattern.compile("^1\\d{10}$");

    /**
     * 新密码长度下限 —— docs/API.md §1.13
     */
    private static final int MIN_PASSWORD_LENGTH = 6;

    /**
     * 候选编码里的组织范围类型 —— 与 BPM 的 {@code candidate_org_type} 取值一致，
     * 各自对应 {@code post} 表上的一列冗余字段
     */
    private static final String ORG_TYPE_COMPANY = "company";
    private static final String ORG_TYPE_SUBSIDIARY = "subsidiary";
    private static final String ORG_TYPE_TOP_DEPT = "topDept";
    private static final String ORG_TYPE_DEPT = "dept";

    private final SysmDeptService deptService;
    private final SysmPositionService positionService;
    private final SysmUserPostMapper userPostMapper;
    private final SysmUserExtraRoleMapper userExtraRoleMapper;
    private final SysmPositionMapper positionMapper;
    private final SysmPostMapper postMapper;
    private final SysmPostRoleMapper postRoleMapper;
    private final SysmRoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final IEmailSendService emailSendService;
    private final MessageSource messageSource;
    private final UserRedundantRefresher redundantRefresher;
    private final SysUserPermissionSnapshotService snapshotService;
    private final SysmUserMapper sysmUserMapper;

    @Override
    public PageResponse<SysmUserResponse> listUsers(String username, String displayName, String email,
                                                    Integer status, Long deptId, Long leaderId,
                                                    Long postId, int page, int size) {
        LambdaQueryWrapper<SysmUser> wrapper = new LambdaQueryWrapper<>();
        if (username != null && !username.isBlank()) {
            wrapper.like(SysmUser::getUsername, username.trim());
        }
        if (displayName != null && !displayName.isBlank()) {
            wrapper.like(SysmUser::getDisplayName, displayName.trim());
        }
        if (email != null && !email.isBlank()) {
            wrapper.like(SysmUser::getEmail, email.trim());
        }
        if (status != null) {
            wrapper.eq(SysmUser::getStatus, status);
        }
        if (leaderId != null) {
            wrapper.eq(SysmUser::getLeaderId, leaderId);
        }
        if (deptId != null) {
            // 部门不再是用户属性：按「默认岗位落在该部门（含子树）」筛人，与列表展示的部门同一口径。
            // 先由部门找到岗位，再由岗位找到在职用户 —— 两步都能走索引。
            Set<Long> deptIds = deptService.getDeptAndDescendantIds(deptId);
            Set<Long> scopeDeptIds = deptIds.isEmpty() ? Set.of(deptId) : deptIds;
            List<Long> postIds = postMapper.selectList(new LambdaQueryWrapper<SysmPost>()
                            .in(SysmPost::getDeptId, scopeDeptIds))
                    .stream()
                    .map(SysmPost::getId)
                    .toList();
            List<Long> deptUserIds = postIds.isEmpty() ? List.of()
                    : userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                            .in(SysmUserPost::getPostId, postIds)
                            .eq(SysmUserPost::getIsDefault, 1)
                            .eq(SysmUserPost::getStatus, 1))
                    .stream()
                    .map(SysmUserPost::getUserId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (deptUserIds.isEmpty()) {
                // 该部门子树下一个人都没有 —— 必须显式给个恒假条件，空 in 会被 MyBatis-Plus 忽略成「不过滤」
                wrapper.apply("1 = 0");
            } else {
                wrapper.in(SysmUser::getId, deptUserIds);
            }
        }
        if (postId != null) {
            // 在职岗位才会写进冗余列，所以按岗位筛人天然只筛在职的
            wrapper.apply("JSON_CONTAINS(post_ids, {0})", postId + "");
        }
        wrapper.orderByAsc(SysmUser::getId);

        Page<SysmUser> pageResult = baseMapper.selectPage(new Page<>(page, size), wrapper);
        List<SysmUserResponse> list = toResponses(pageResult.getRecords());
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(), pageResult.getTotal());
    }

    @Override
    public List<SysmUserSimpleResponse> listAllUsers() {
        List<SysmUser> users = baseMapper.selectList(new LambdaQueryWrapper<SysmUser>()
                .orderByAsc(SysmUser::getId));
        // 部门取当前登录岗位的部门 —— 批量一次查完
        Map<Long, Long> currentDeptIdByUser = redundantRefresher.currentDeptIdByUser(
                users.stream().map(SysmUser::getId).toList());
        List<SysmUserSimpleResponse> list = new ArrayList<>(users.size());
        for (SysmUser user : users) {
            SysmUserSimpleResponse response = toSimpleResponse(user);
            response.setDeptId(currentDeptIdByUser.get(user.getId()));
            list.add(response);
        }
        return list;
    }

    @Override
    public SysmUserResponse getUser(Long id) {
        SysmUser user = baseMapper.selectById(id);
        SystemErrors.require(user != null, "USER-404", "system.user.notfound");
        return toResponse(user);
    }

    @Override
    @Transactional
    public SysmUserCreateResponse createUser(SysmUserCreateRequest request) {
        SystemErrors.requireText(request.getUsername(), "USER-400", "system.user.name.required");
        SystemErrors.requireText(request.getDisplayName(), "USER-400", "system.user.name.required");
        // 邮箱必填：初始密码要通过邮件下发给用户
        SystemErrors.requireText(request.getEmail(), "USER-400", "system.user.email.required");
        SystemErrors.requireMaxLength(request.getUsername(), 50, "USER-400", "validation.systemusername.size");
        SystemErrors.requireMaxLength(request.getDisplayName(), 100, "USER-400", "validation.displayname.size");
        SystemErrors.requireMaxLength(request.getEmail(), 100, "USER-400", "validation.email.size");

        SystemErrors.require(countByUsername(request.getUsername(), null) == 0, "USER-409", "system.user.username.exists");
        // 部门不再是用户属性：建用户时不落部门，分配岗位时用「默认岗位」决定所属部门
        if (request.getLeaderId() != null) {
            SystemErrors.require(baseMapper.selectById(request.getLeaderId()) != null,
                    "USER-400", "system.user.leader.notfound");
        }

        // 初始密码：服务端生成随机密码，落库存哈希，明文只走邮件
        String rawPassword = RandomPasswordGenerator.generate();

        SysmUser user = new SysmUser();
        user.setUsername(request.getUsername().trim());
        user.setDisplayName(request.getDisplayName().trim());
        user.setEmail(request.getEmail().trim());
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setLeaderId(request.getLeaderId());
        user.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        baseMapper.insert(user);
        // 冗余列：岗位 / 额外角色 / 公司 / 子公司
        redundantRefresher.refreshUser(user.getId());
        // 发信失败会抛异常，事务回滚，用户不会被建出来
        sendPasswordMail(user.getEmail(), user.getUsername(), rawPassword);
        SysmUserCreateResponse response = new SysmUserCreateResponse();
        BeanUtils.copyProperties(toResponse(user), response);
        response.setPassword(rawPassword);
        return response;
    }

    @Override
    @Transactional
    public SysmUserResponse updateUser(Long id, SysmUserUpdateRequest request) {
        SysmUser user = baseMapper.selectById(id);
        SystemErrors.require(user != null, "USER-404", "system.user.notfound");

        if (request.getUsername() != null) {
            SystemErrors.requireMaxLength(request.getUsername(), 50, "USER-400", "validation.systemusername.size");
            SystemErrors.require(countByUsername(request.getUsername(), id) == 0,
                    "USER-409", "system.user.username.exists");
        }
        SystemErrors.requireMaxLength(request.getDisplayName(), 100, "USER-400", "validation.displayname.size");
        SystemErrors.requireMaxLength(request.getEmail(), 100, "USER-400", "validation.email.size");

        if (request.hasDeptId()) {
            // 部门已改由「默认岗位」决定：请求里带 deptId 一律忽略（老页面仍会传 null），
            // 需要换部门请走岗位分配 / 切换默认岗位
            log.debug("忽略 updateUser 中的 deptId={}，部门由默认岗位决定", request.getDeptId());
        }
        if (request.hasLeaderId()) {
            Long leaderId = request.getLeaderId();
            if (leaderId != null) {
                SystemErrors.require(baseMapper.selectById(leaderId) != null,
                        "USER-400", "system.user.leader.notfound");
                SystemErrors.require(!leaderId.equals(id), "USER-400", "system.user.leader.self");
            }
            user.setLeaderId(leaderId);
        }
        if (request.getUsername() != null) {
            user.setUsername(request.getUsername().trim());
        }
        if (request.getDisplayName() != null) {
            user.setDisplayName(request.getDisplayName().trim());
        }
        if (request.getEmail() != null) {
            user.setEmail(request.getEmail());
        }
        if (request.getStatus() != null) {
            user.setStatus(request.getStatus());
        }

        baseMapper.updateById(user);
        return toResponse(user);
    }

    @Override
    @Transactional
    public SysmUserResponse deleteUser(Long id) {
        SysmUser user = baseMapper.selectById(id);
        SystemErrors.require(user != null, "USER-404", "system.user.notfound");

        boolean hasLeader = baseMapper.exists(new LambdaQueryWrapper<SysmUser>()
                .eq(SysmUser::getLeaderId, id));
        SystemErrors.require(!hasLeader, "USER-409", "system.user.has.leader");

        // 级联清理该用户的岗位绑定与额外角色绑定
        userPostMapper.delete(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, id));
        userExtraRoleMapper.delete(new LambdaQueryWrapper<SysmUserExtraRole>()
                .eq(SysmUserExtraRole::getUserId, id));
        // 授权关系一起没了 —— 快照也清掉，避免残留行让已删用户还能通过校验
        snapshotService.deleteByUser(id);

        baseMapper.deleteById(id);
        return toResponse(user);
    }

    @Override
    @Transactional
    public SysmUserPasswordResponse resetPassword(Long id) {
        SysmUser user = baseMapper.selectById(id);
        SystemErrors.require(user != null, "USER-404", "system.user.notfound");
        // 没有邮箱就无处下发密码
        SystemErrors.requireText(user.getEmail(), "USER-400", "system.user.email.required");

        String rawPassword = RandomPasswordGenerator.generate();
        // 只改密码列，不动其他字段
        baseMapper.update(null, new LambdaUpdateWrapper<SysmUser>()
                .set(SysmUser::getPassword, passwordEncoder.encode(rawPassword))
                .eq(SysmUser::getId, id));
        // 发信失败会抛异常，事务回滚，密码保持原样
        sendPasswordMail(user.getEmail(), user.getUsername(), rawPassword);

        SysmUserPasswordResponse response = new SysmUserPasswordResponse();
        response.setId(user.getId());
        response.setUsername(user.getUsername());
        response.setPassword(rawPassword);
        return response;
    }

    /**
     * 把登录密码邮件发给用户本人 —— 密码同时随创建 / 重置响应一次性返回给操作人。
     */
    private void sendPasswordMail(String to, String username, String rawPassword) {
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        String subject = messageSource.getMessage("system.mail.password.subject", null, locale);
        String content = messageSource.getMessage("system.mail.password.body",
                new Object[]{username, rawPassword}, locale);
        emailSendService.sendEmail(to, subject, content);
    }

    @Override
    public UserInfo getUserById(Long id) {
        if (id == null) {
            return null;
        }
        return toUserInfo(getById(id));
    }

    /**
     * 按用户名 / 姓名搜索在职用户 —— 流程授权选人用
     *
     * <p>只返回 {@code status = 1} 的人；{@code limit} 上限 50，
     * 避免一次搜索把整个租户的用户捞回来。
     */
    @Override
    public List<UserSummary> searchUsers(String keyword, int limit) {
        int size = limit <= 0 ? 20 : Math.min(limit, 50);
        LambdaQueryWrapper<SysmUser> wrapper = new LambdaQueryWrapper<SysmUser>()
                .select(SysmUser::getId, SysmUser::getUsername, SysmUser::getDisplayName, SysmUser::getEmail)
                .eq(SysmUser::getStatus, 1);
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(inner -> inner.like(SysmUser::getUsername, kw)
                    .or()
                    .like(SysmUser::getDisplayName, kw));
        }
        wrapper.orderByAsc(SysmUser::getId).last("LIMIT " + size);

        return sysmUserMapper.selectList(wrapper).stream()
                .map(user -> new UserSummary(user.getId(), user.getUsername(), user.getDisplayName(), user.getEmail()))
                .toList();
    }

    @Override
    public UserInfo getUserByUsername(Long tenantId, String username) {
        try {
            TenantContextHolder.setTenantId(tenantId);

            if (username == null || username.isBlank()) {
                return null;
            }
            LambdaQueryWrapper<SysmUser> wrapper = new LambdaQueryWrapper<>();
            wrapper.eq(SysmUser::getUsername, username);
            return toUserInfo(sysmUserMapper.selectOne(wrapper));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Override
    public UserCodes getUserCodes(Long tenantId, Long userId) {
        UserCodes codes = new UserCodes();
        if (userId == null) {
            return codes;
        }

        TenantContextHolder.setTenantId(tenantId);

        try {
            // token 只描述「当前登录的那一个岗位」：职务 / 职级是单值，
            // 岗位部门由 dept_id / top_dept_id / company_id / subsidiary_id 表达，不再拼进编码。
            // 存 id 而不是编码：编码是业务可改的字段，改了历史候选池就对不上了。
            List<SysmUserPost> userPosts = userPostMapper.selectList(
                    new LambdaQueryWrapper<SysmUserPost>()
                            .eq(SysmUserPost::getUserId, userId)
                            .eq(SysmUserPost::getStatus, 1)
                            .orderByAsc(SysmUserPost::getId));
            // 当前岗位缺失（脏数据 / 迁移未完成）时退回默认岗位，再退回全部在岗岗位，
            // 避免整个人从候选池里消失。
            SysmUserPost currentPost = effectivePosts(userPosts).stream().findFirst().orElse(null);
            Long currentPostId = currentPost == null ? null : currentPost.getPostId();
            // 当前登录岗位 —— 签进 token 的 current_post_id，前端用来判断 token 是否过期岗位上下文
            codes.setCurrentPostId(currentPostId);

            SysmPost post = currentPostId == null ? null : postMapper.selectById(currentPostId);
            if (post != null) {
                // 职务 + 职级（单值）—— 当前岗位对应职务的 id 与等级
                SysmPosition position = post.getPositionId() == null
                        ? null : positionMapper.selectById(post.getPositionId());
                if (position != null) {
                    codes.setPositionId(position.getId());
                    codes.setPositionLevel(position.getPosLevel() == null
                            ? DEFAULT_POS_LEVEL : position.getPosLevel());
                }

                // 岗位角色 + 数据范围：{角色id:范围:部门id,部门id}
                for (SysmPostRole postRole : postRoleMapper.selectList(
                        new LambdaQueryWrapper<SysmPostRole>().eq(SysmPostRole::getPostId, currentPostId))) {
                    if (postRole.getRoleId() == null) {
                        continue;
                    }
                    codes.getPostRoleCodes().add(RoleScope.format(
                            postRole.getRoleId(),
                            scopeOrDefault(postRole.getDataScope()),
                            DataScopeFields.fromDeptsColumn(postRole.getDataScopeDepts())));
                }

                // 额外角色 + 数据范围：只算当前岗位上的；
                // post_id 为空的历史数据按「不限岗位」一并算上，过期的跳过。
                Date now = new Date();
                for (SysmUserExtraRole relation : userExtraRoleMapper.selectList(
                        new LambdaQueryWrapper<SysmUserExtraRole>()
                                .eq(SysmUserExtraRole::getUserId, userId)
                                .and(wrapper -> wrapper.eq(SysmUserExtraRole::getPostId, currentPostId)
                                        .or().isNull(SysmUserExtraRole::getPostId))
                                .and(wrapper -> wrapper.isNull(SysmUserExtraRole::getExpireAt)
                                        .or().gt(SysmUserExtraRole::getExpireAt, now)))) {
                    if (relation.getRoleId() == null) {
                        continue;
                    }
                    // 没配范围的额外角色把范围留空 —— 解析时不算候选，交给岗位角色决定
                    codes.getUserRoleCodes().add(RoleScope.format(
                            relation.getRoleId(),
                            normalizeScope(relation.getDataScope()),
                            DataScopeFields.fromDeptsColumn(relation.getDataScopeDepts())));
                }

                // 岗位部门 / 顶级部门：岗位部门就是 token 里的 dept_id
                codes.setDeptId(post.getDeptId());
                codes.setTopDeptId(deptService.getTopDeptId(post.getDeptId()));
            }

            // 公司 / 子公司直接取 user 表的冗余列 —— 由 UserRedundantRefresher 按当前岗位维护。
            // 冗余列为空（从未刷新过）时按部门当场补算一次，避免签发出没有公司的 token。
            SysmUser user = baseMapper.selectById(userId);
            if (user != null) {
                if (user.getCompanyId() != null || user.getSubsidiaryId() != null) {
                    codes.setCompanyId(user.getCompanyId());
                    codes.setSubsidiaryId(user.getSubsidiaryId());
                } else {
                    redundantRefresher.refreshUser(userId);
                    SysmUser refreshed = baseMapper.selectById(userId);
                    if (refreshed != null) {
                        codes.setCompanyId(refreshed.getCompanyId());
                        codes.setSubsidiaryId(refreshed.getSubsidiaryId());
                    }
                }
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            TenantContextHolder.clear();
        }


        return codes;
    }

    /**
     * 范围归一化；不合法 / 为空时按默认范围（SELF）处理 —— 与列默认值一致
     */
    private static String scopeOrDefault(String raw) {
        DataScopeType scope = DataScopeType.parse(raw);
        return (scope == null ? DataScopeType.DEFAULT : scope).name();
    }

    /**
     * 范围归一化；不合法 / 为空时返回 {@code null}（表示「这条没配范围」）
     */
    private static String normalizeScope(String raw) {
        DataScopeType scope = DataScopeType.parse(raw);
        return scope == null ? null : scope.name();
    }

    /**
     * 取「生效中」的任职记录：当前登录岗位优先，没有时退回默认岗位，
     * 再退回全部在岗岗位（历史脏数据的兜底，宁可多算也不要让人从候选池里消失）。
     */
    private List<SysmUserPost> effectivePosts(List<SysmUserPost> userPosts) {
        List<SysmUserPost> currents = userPosts.stream()
                .filter(relation -> Integer.valueOf(1).equals(relation.getIsCurrent()))
                .toList();
        if (!currents.isEmpty()) {
            return currents;
        }
        List<SysmUserPost> defaults = userPosts.stream()
                .filter(relation -> Integer.valueOf(1).equals(relation.getIsDefault()))
                .toList();
        return defaults.isEmpty() ? userPosts : defaults;
    }

    /**
     * 候选条件 → 具体的人（登录名，去重）—— 流程任务创建时用。
     *
     * <p>职务 / 职级候选都带组织范围（{@code orgType} + {@code orgId}：发起人所在的公司 / 子公司 /
     * 顶级部门 / 当前部门），判定方式统一是<strong>「组织范围内有这个职务的岗位，岗位上在岗的人就是候选人」</strong>：
     * <pre>
     * orgId + 职务 → 岗位（post）→ 在岗人员（user_post）→ 用户
     * </pre>
     * 组织范围按 {@code orgType} 直接查 {@code post} 上对应的冗余列（{@code company_id} /
     * {@code subsidiary_id} / {@code top_dept_id} / {@code dept_id}），不用每次沿部门树上溯。
     * 职级只是先按等级把职务找出来（同一等级可能有多个职务），再逐个套上面这套逻辑。
     *
     * <p>候选类型只认 {@code 1} 用户 / {@code 3} 职务 / {@code 4} 职级；其它类型（历史「候选角色」残留）
     * 直接忽略 —— 这类候选的任务不会走到这里，BPM 侧发现未知类型就不做自动指派。
     */
    @Override
    public List<String> resolveCandidates(List<CandidateSelector> selectors) {
        if (selectors == null || selectors.isEmpty()) {
            return List.of();
        }

        Set<Long> userIds = new LinkedHashSet<>();
        for (CandidateSelector selector : selectors) {
            if (selector == null || selector.getType() == null) {
                continue;
            }
            switch (selector.getType()) {
                case CandidateSelector.TYPE_USER -> {
                    // 候选用户：登录名直接命中，不涉及组织范围
                    userIds.addAll(userIdsByUsername(selector.getValue()));
                }
                case CandidateSelector.TYPE_POSITION -> {
                    Long positionId = parseLong(selector.getValue());
                    if (positionId != null) {
                        userIds.addAll(userIdsOfOrgPositions(
                                selector.getOrgId(), selector.getOrgType(), Set.of(positionId)));
                    }
                }
                case CandidateSelector.TYPE_LEVEL -> userIds.addAll(userIdsOfOrgPositions(selector.getOrgId(),
                        selector.getOrgType(), positionIdsOfLevel(selector.getValue())));
                default -> log.warn("未知的候选类型，忽略: type={}", selector.getType());
            }
        }
        if (userIds.isEmpty()) {
            return List.of();
        }

        return baseMapper.selectList(new LambdaQueryWrapper<SysmUser>()
                        .in(SysmUser::getId, userIds)
                        .eq(SysmUser::getStatus, 1))
                .stream()
                .map(SysmUser::getUsername)
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .toList();
    }

    /**
     * 候选用户：登录名直接命中（只认在职）
     */
    private Set<Long> userIdsByUsername(String username) {
        if (username == null || username.isBlank()) {
            return Set.of();
        }
        return baseMapper.selectList(new LambdaQueryWrapper<SysmUser>()
                        .eq(SysmUser::getUsername, username)
                        .eq(SysmUser::getStatus, 1))
                .stream()
                .map(SysmUser::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 职级候选 → 该等级下的全部职务
     *
     * <p>等级不唯一对应职务（同等级可能有好几个职务），所以要逐个套「职务 → 岗位 → 人」。
     */
    private Set<Long> positionIdsOfLevel(String value) {
        Integer level = parseInt(value);
        if (level == null) {
            return Set.of();
        }
        return positionMapper.selectList(new LambdaQueryWrapper<SysmPosition>()
                        .eq(SysmPosition::getPosLevel, level))
                .stream()
                .map(SysmPosition::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 组织范围内的这些职务 → 岗位 → 在岗的人
     *
     * <p>组织范围<b>直接用岗位表上的冗余列判定</b>，不再沿部门树上溯：
     * <pre>
     * orgType = dept        → post.dept_id       = orgId（当前部门，只看本部门）
     * orgType = topDept     → post.top_dept_id   = orgId（顶级部门，含整棵部门子树）
     * orgType = company     → post.company_id    = orgId（公司，含子公司及其部门）
     * orgType = subsidiary  → post.subsidiary_id = orgId（子公司，含下级部门）
     * </pre>
     * 冗余列的维护见 {@link com.tflow.app.sys.server.support.PostRedundantRefresher}。
     */
    private Set<Long> userIdsOfOrgPositions(Long orgId, String orgType, Set<Long> positionIds) {
        if (orgId == null || positionIds.isEmpty()) {
            return Set.of();
        }
        LambdaQueryWrapper<SysmPost> wrapper = new LambdaQueryWrapper<SysmPost>()
                .in(SysmPost::getPositionId, positionIds)
                .eq(SysmPost::getStatus, 1);
        String type = orgType == null ? "" : orgType.trim();
        switch (type) {
            case ORG_TYPE_DEPT -> wrapper.eq(SysmPost::getDeptId, orgId);
            case ORG_TYPE_TOP_DEPT -> wrapper.eq(SysmPost::getTopDeptId, orgId);
            case ORG_TYPE_SUBSIDIARY -> wrapper.eq(SysmPost::getSubsidiaryId, orgId);
            case ORG_TYPE_COMPANY -> wrapper.eq(SysmPost::getCompanyId, orgId).isNull(SysmPost::getSubsidiaryId);
            // 老流程节点没写 orgType：退化成「部门子树」，和加冗余列之前的口径一致
            default -> wrapper.in(SysmPost::getDeptId, deptService.getDeptAndDescendantIds(orgId));
        }
        Set<Long> postIds = postMapper.selectList(wrapper)
                .stream()
                .map(SysmPost::getId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return userIdsOfPosts(postIds);
    }

    /**
     * 岗位 → 在岗的人
     */
    private Set<Long> userIdsOfPosts(Set<Long> postIds) {
        if (postIds.isEmpty()) {
            return Set.of();
        }
        return userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                        .in(SysmUserPost::getPostId, postIds)
                        .eq(SysmUserPost::getStatus, 1))
                .stream()
                .map(SysmUserPost::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            // 老流程的候选还是编码（如 dev_supervisor），解析不出来就当没有候选
            log.warn("候选值不是 id，按无效处理: {}", value);
            return null;
        }
    }

    private Integer parseInt(String value) {
        Long parsed = parseLong(value);
        return parsed == null ? null : parsed.intValue();
    }

    // ─────────────────────────── 个人设置（docs/API.md §1.12 / §1.13） ───────────────────────────

    @Override
    @Transactional
    public SysmUser updateOwnProfile(Long userId, CurrentUserUpdateRequest request) {
        SysmUser user = baseMapper.selectById(userId);
        SystemErrors.require(user != null, "USER-404", "system.user.notfound");

        // 「不传表示不修改」的合并：请求体里没传的字段沿用库里的现值
        String displayName = request.getDisplayName() == null
                ? user.getDisplayName()
                : request.getDisplayName().trim();
        SystemErrors.require(displayName != null && !displayName.isEmpty(),
                "PROFILE-400", "system.profile.displayname.required");

        String email = request.getEmail() == null
                ? user.getEmail()
                : request.getEmail().trim();
        // 邮箱为 null 表示「这个用户压根没有邮箱」，不参与格式校验；
        // 非 null 就必须是合法邮箱（空串同样不合法）。
        if (email != null) {
            SystemErrors.require(EMAIL_PATTERN.matcher(email).matches(),
                    "PROFILE-400", "system.profile.email.invalid");
        }

        // 手机号三态：没传 = 不修改；显式传 null = 清空；传字符串 = 设为该值（空串按清空处理）
        String phone = request.hasPhone()
                ? request.getPhone()
                : user.getPhone();
        if (phone != null) {
            phone = phone.trim();
            if (phone.isEmpty()) {
                phone = null;
            } else {
                SystemErrors.require(PHONE_PATTERN.matcher(phone).matches(),
                        "PROFILE-400", "system.profile.phone.invalid");
            }
        }

        // 只改这三个字段，其它列（密码、部门、上级…）不动。
        // 用 LambdaUpdateWrapper 显式 set：MyBatis-Plus 的 updateById 默认不写 null，
        // 手机号清空（null）就写不进去了。
        baseMapper.update(null, new LambdaUpdateWrapper<SysmUser>()
                .set(SysmUser::getDisplayName, displayName)
                .set(SysmUser::getEmail, email)
                .set(SysmUser::getPhone, phone)
                .eq(SysmUser::getId, userId));

        user.setDisplayName(displayName);
        user.setEmail(email);
        user.setPhone(phone);
        return user;
    }

    @Override
    @Transactional
    public void changeOwnPassword(Long userId, CurrentUserPasswordRequest request) {
        SysmUser user = baseMapper.selectById(userId);
        SystemErrors.require(user != null, "USER-404", "system.user.notfound");

        String oldPassword = request.getOldPassword();
        String newPassword = request.getNewPassword();

        // 原密码：库里存的是哈希，逐个比对；没设过密码的账号一律当作「原密码不正确」
        String encoded = user.getPassword();
        boolean oldMatched = oldPassword != null && !oldPassword.isEmpty()
                && encoded != null && !encoded.isEmpty()
                && passwordEncoder.matches(oldPassword, encoded);
        SystemErrors.require(oldMatched, "PWD-401", "system.pwd.old.incorrect");

        SystemErrors.require(newPassword != null && newPassword.length() >= MIN_PASSWORD_LENGTH,
                "PWD-400", "system.pwd.new.tooshort");
        SystemErrors.require(!newPassword.equals(oldPassword),
                "PWD-400", "system.pwd.new.same");

        // 哈希落库，明文不落库
        baseMapper.update(null, new LambdaUpdateWrapper<SysmUser>()
                .set(SysmUser::getPassword, passwordEncoder.encode(newPassword))
                .eq(SysmUser::getId, userId));
    }

    // ─────────────────────────── 导出 / 导入（docs/API.md §16.3.8 ~ §16.3.10） ───────────────────────────

    @Override
    public byte[] exportUsers() {
        List<SysmUser> users = baseMapper.selectList(new LambdaQueryWrapper<SysmUser>()
                .orderByAsc(SysmUser::getId));

        Map<Long, String> deptCodeById = deptService.getDeptCodeMap();
        Map<Long, String> usernameById = new HashMap<>();
        for (SysmUser user : users) {
            usernameById.put(user.getId(), user.getUsername());
        }
        // 在职岗位编码（多个以逗号分隔），与导入模板的「岗位编码」列对应
        Map<Long, String> postCodesByUser = loadPostCodesByUser(users);
        // 部门编码列取「默认岗位」的部门，与列表的所属部门同口径
        List<Long> userIds = users.stream().map(SysmUser::getId).filter(Objects::nonNull).toList();
        Map<Long, Long> defaultDeptIdByUser = redundantRefresher.defaultDeptIdByUser(userIds);

        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(ExcelSupport.USERS.templateHeaders()));
        for (SysmUser user : users) {
            Long deptId = defaultDeptIdByUser.get(user.getId());
            rows.add(Arrays.asList(
                    nullToEmpty(user.getUsername()),
                    nullToEmpty(user.getDisplayName()),
                    nullToEmpty(user.getEmail()),
                    deptId == null ? "" : deptCodeById.getOrDefault(deptId, ""),
                    nullToEmpty(postCodesByUser.get(user.getId())),
                    user.getLeaderId() == null ? "" : usernameById.getOrDefault(user.getLeaderId(), ""),
                    ExcelSupport.userStatusLabel(user.getStatus())));
        }
        return ExcelSupport.USERS.write(rows);
    }

    /**
     * 在职（status = 1）岗位的编码 —— 用户 id → 「A,B」这样的逗号分隔串（没有岗位时不出现在结果里）。
     */
    private Map<Long, String> loadPostCodesByUser(List<SysmUser> users) {
        List<Long> userIds = users.stream().map(SysmUser::getId).filter(Objects::nonNull).toList();
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<SysmUserPost> relations = userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .in(SysmUserPost::getUserId, userIds)
                .eq(SysmUserPost::getStatus, 1)
                .orderByAsc(SysmUserPost::getId));
        if (relations.isEmpty()) {
            return Map.of();
        }
        List<Long> postIds = relations.stream()
                .map(SysmUserPost::getPostId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> codeById = new HashMap<>();
        if (!postIds.isEmpty()) {
            for (SysmPost post : postMapper.selectBatchIds(postIds)) {
                if (post.getPostCode() != null) {
                    codeById.put(post.getId(), post.getPostCode());
                }
            }
        }
        Map<Long, List<String>> codesByUser = new LinkedHashMap<>();
        for (SysmUserPost relation : relations) {
            String code = codeById.get(relation.getPostId());
            if (code != null) {
                codesByUser.computeIfAbsent(relation.getUserId(), k -> new ArrayList<>()).add(code);
            }
        }
        Map<Long, String> result = new HashMap<>();
        codesByUser.forEach((userId, codes) -> result.put(userId, String.join(ExcelSupport.CODE_SEPARATOR, codes)));
        return result;
    }

    @Override
    public byte[] getUserImportTemplate() {
        // 模板是 classpath 下的静态文件，直接读出来返回
        return ExcelSupport.USERS.templateContent();
    }

    @Override
    @Transactional
    public SysmImportResult importUsers(MultipartFile file, boolean overwriteExisting) {
        SystemErrors.require(file != null && !file.isEmpty(),
                "USER-400", "system.user.import.file.required");
        String filename = file.getOriginalFilename();
        SystemErrors.require(filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"),
                "USER-400", "system.user.import.file.required");

        List<ExcelSupport.SheetRow> sheetRows;
        try (InputStream in = file.getInputStream()) {
            sheetRows = ExcelSupport.USERS.read(in);
        } catch (IOException | ExcelRuntimeException e) {
            // EasyExcel 的异常都在 ExcelRuntimeException 下面，这里统一收口
            log.warn("解析用户导入文件失败: {}", filename, e);
            throw SystemErrors.of("USER-400", "system.user.import.file.invalid");
        }
        SystemErrors.require(!sheetRows.isEmpty(), "USER-400", "system.user.import.file.invalid");
        // 表头不对就没法继续解析（列对不上），整份拒绝
        if (!ExcelSupport.USERS.isTemplateHeader(sheetRows.get(0))) {
            throw SystemErrors.of("USER-400", headerErrorMessage());
        }

        ImportCounter counter = new ImportCounter();
        // 部门编码 → 部门 id；岗位编码 → 岗位
        Map<String, Long> deptIdByCode = deptService.getDeptIdByCodeMap();
        Map<String, SysmPost> postByCode = new HashMap<>();
        for (SysmPost post : postMapper.selectList(null)) {
            postByCode.putIfAbsent(post.getPostCode(), post);
        }

        // ── 1. 字段级校验（用户名 / 姓名 / 邮箱 / 状态）+ 文件内用户名重复
        List<ImportRow> rows = new ArrayList<>();
        Map<String, Integer> firstRowByUsername = new LinkedHashMap<>();
        for (ExcelSupport.SheetRow sheetRow : sheetRows) {
            if (sheetRow.rowNumber() <= 1 || sheetRow.isBlank()) {
                continue;
            }
            ImportRow row = parseImportRow(sheetRow);
            if (!row.reasons().isEmpty()) {
                counter.fail(sheetRow.rowNumber(), row.username(), row.reasons());
                continue;
            }
            // 文件内用户名重复：保留第一次出现的那行，后面的报「与第 N 行重复」
            Integer firstRow = firstRowByUsername.putIfAbsent(row.username(), sheetRow.rowNumber());
            if (firstRow != null) {
                counter.fail(sheetRow.rowNumber(), row.username(),
                        // 行号传 String：传 Integer 会被 MessageFormat 加千分位（1000 -> 1,000）
                        msg("system.user.import.err.duplicate", String.valueOf(firstRow)));
                continue;
            }
            rows.add(row);
        }

        // ── 2. 库里的用户：用户名 → 用户
        List<SysmUser> existingUsers = baseMapper.selectList(null);
        Map<String, SysmUser> existingByUsername = new LinkedHashMap<>();
        for (SysmUser user : existingUsers) {
            existingByUsername.putIfAbsent(user.getUsername(), user);
        }

        // ── 3. 所属部门必须已存在（部门编码留空表示不挂部门）；岗位编码必须已存在
        List<ImportRow> validRows = new ArrayList<>();
        for (ImportRow row : rows) {
            if (!row.deptCode().isEmpty() && !deptIdByCode.containsKey(row.deptCode())) {
                counter.fail(row.rowNumber(), row.username(),
                        msg("system.user.import.err.dept.notfound", row.deptCode()));
                continue;
            }
            // 岗位列可以填多个编码，任何一个不认识就整行失败（不允许「部分绑定」）
            List<Long> postIds = new ArrayList<>();
            String unknownPostCode = null;
            for (String postCode : row.postCodes()) {
                SysmPost post = postByCode.get(postCode);
                if (post == null) {
                    unknownPostCode = postCode;
                    break;
                }
                postIds.add(post.getId());
            }
            if (unknownPostCode != null) {
                counter.fail(row.rowNumber(), row.username(),
                        msg("system.user.import.err.post.notfound", unknownPostCode));
                continue;
            }
            validRows.add(row.withPostIds(postIds));
        }

        // ── 4. 直属上级：不能是自己；而且得存在
        //    上级可以指本批里新导入的用户，所以行序不限（上级写在下级后面也行）
        Set<String> aliveUsernames = new LinkedHashSet<>();
        for (ImportRow row : validRows) {
            aliveUsernames.add(row.username());
        }
        Map<String, String> leaderErrorByUsername = new LinkedHashMap<>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ImportRow row : validRows) {
                if (!aliveUsernames.contains(row.username())) {
                    continue;
                }
                String leader = row.leaderUsername();
                if (leader.isEmpty() || existingByUsername.containsKey(leader)) {
                    continue;
                }
                String reason;
                if (leader.equals(row.username())) {
                    reason = msg("system.user.import.err.leader.self");
                } else if (aliveUsernames.contains(leader)) {
                    // 上级在本批里 —— 它自己也得导得进来，等下一轮迭代再判
                    continue;
                } else {
                    reason = msg("system.user.import.err.leader.notfound", leader);
                }
                leaderErrorByUsername.put(row.username(), reason);
                aliveUsernames.remove(row.username());
                changed = true;
            }
        }

        // ── 5. 分流：库里已有的走覆盖 / 跳过，新的走新建
        List<ImportRow> newRows = new ArrayList<>();
        List<ImportRow> overwriteRows = new ArrayList<>();
        for (ImportRow row : validRows) {
            if (!aliveUsernames.contains(row.username())) {
                // 上级不合法 —— 原因在第 4 步已经定好了
                counter.fail(row.rowNumber(), row.username(), leaderErrorByUsername.get(row.username()));
                continue;
            }
            if (existingByUsername.containsKey(row.username())) {
                overwriteRows.add(row);
            } else {
                newRows.add(row);
            }
        }

        // ── 6. 新建用户
        Map<String, Long> newIdByUsername = new LinkedHashMap<>();
        List<NewUserCredential> credentials = new ArrayList<>();
        // 本批碰过的用户 —— 最后统一重算冗余列（职务 / 额外角色 / 公司 / 子公司）
        List<Long> affectedUserIds = new ArrayList<>();
        for (ImportRow row : newRows) {
            SysmUser user = new SysmUser();
            user.setUsername(row.username());
            user.setDisplayName(row.displayName());
            user.setEmail(row.email());
            // 部门列只做校验（编码必须存在），实际归属由下面的岗位列 + 默认岗位决定
            user.setStatus(row.status());
            // 初始密码：服务端生成随机密码，落库只存哈希，明文邮件发给用户本人
            String rawPassword = RandomPasswordGenerator.generate();
            user.setPassword(passwordEncoder.encode(rawPassword));
            baseMapper.insert(user);
            newIdByUsername.put(row.username(), user.getId());
            affectedUserIds.add(user.getId());
            // 岗位列填了才绑定 —— 留空表示这批数据不涉及岗位
            if (!row.postIds().isEmpty()) {
                syncUserPosts(user.getId(), row.postIds());
            }
            credentials.add(new NewUserCredential(user.getEmail(), user.getUsername(), rawPassword));
            counter.imported();
        }

        // ── 7. 回填直属上级：上级可能是本批里刚建出来的用户，所以放在插入之后回填
        for (ImportRow row : newRows) {
            Long leaderId = resolveLeaderId(row, existingByUsername, newIdByUsername);
            if (leaderId == null) {
                continue;
            }
            baseMapper.update(null, new LambdaUpdateWrapper<SysmUser>()
                    .eq(SysmUser::getId, newIdByUsername.get(row.username()))
                    .set(SysmUser::getLeaderId, leaderId));
        }

        // ── 8. 覆盖已存在的用户（不动密码）
        if (!overwriteExisting) {
            for (int i = 0; i < overwriteRows.size(); i++) {
                counter.skipped();
            }
        } else {
            for (ImportRow row : overwriteRows) {
                SysmUser user = existingByUsername.get(row.username());
                baseMapper.update(null, new LambdaUpdateWrapper<SysmUser>()
                        .eq(SysmUser::getId, user.getId())
                        .set(SysmUser::getDisplayName, row.displayName())
                        .set(SysmUser::getEmail, row.email())
                        .set(SysmUser::getLeaderId,
                                resolveLeaderId(row, existingByUsername, newIdByUsername))
                        .set(SysmUser::getStatus, row.status()));
                // 岗位以文件为准（不填则保留原有任职记录，避免误把人的岗位全下掉）
                if (!row.postIds().isEmpty()) {
                    syncUserPosts(user.getId(), row.postIds());
                }
                affectedUserIds.add(user.getId());
                counter.overwritten();
            }
        }

        // ── 8.1 重算冗余列（覆盖时部门可能变了）
        redundantRefresher.refreshUsers(affectedUserIds);

        // ── 9. 初始密码邮件：等事务提交之后再发
        sendPasswordMailsAfterCommit(credentials);

        return counter.toResult();
    }

    /**
     * 解析并校验一行 —— 字段级错误收集到 {@code reasons}，不抛异常。
     */
    private ImportRow parseImportRow(ExcelSupport.SheetRow sheetRow) {
        List<String> reasons = new ArrayList<>();
        String username = sheetRow.cell(0);
        String displayName = sheetRow.cell(1);
        String email = sheetRow.cell(2);
        String deptCode = sheetRow.cell(3);
        // 岗位编码可以是多个，逗号分隔；是否存在等查表时再判
        List<String> postCodes = ExcelSupport.splitCodes(sheetRow.cell(4));
        String leaderUsername = sheetRow.cell(5);
        String statusRaw = sheetRow.cell(6);

        if (username.isEmpty()) {
            reasons.add(msg("system.user.import.err.username.required"));
        }
        if (displayName.isEmpty()) {
            reasons.add(msg("system.user.import.err.displayname.required"));
        }
        if (email.isEmpty()) {
            reasons.add(msg("system.user.import.err.email.required"));
        } else if (!EMAIL_PATTERN.matcher(email).matches()) {
            reasons.add(msg("system.user.import.err.email.invalid"));
        }
        // 用户只能挂在部门下 —— 导入时部门编码必填
        if (deptCode.isEmpty()) {
            reasons.add(msg("system.user.import.err.dept.required"));
        }
        Integer status = ExcelSupport.normalizeUserStatus(statusRaw);
        if (status == null) {
            reasons.add(msg("system.user.import.err.status.invalid"));
        }
        return new ImportRow(sheetRow.rowNumber(), username, displayName, email, deptCode, postCodes,
                leaderUsername, status == null ? 1 : status, List.of(), reasons);
    }

    /**
     * 解析直属上级 id。
     *
     * @return 上级留空时返回 {@code null}
     */
    private Long resolveLeaderId(ImportRow row, Map<String, SysmUser> existingByUsername,
                                 Map<String, Long> newIdByUsername) {
        String leader = row.leaderUsername();
        if (leader.isEmpty()) {
            return null;
        }
        SysmUser existing = existingByUsername.get(leader);
        if (existing != null) {
            return existing.getId();
        }
        return newIdByUsername.get(leader);
    }

    /**
     * 按导入文件里的岗位集合，把用户的任职记录同步成目标状态。
     *
     * <p>不做「全删重建」—— 任职记录是人事历史：被移出的岗位只标「离任」
     * （{@code status = 0} + {@code endAt}），重新分配回来的岗位复用原记录恢复在职。
     */
    private void syncUserPosts(Long userId, List<Long> postIds) {
        List<SysmUserPost> relations = userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId));
        Map<Long, SysmUserPost> relationByPostId = new HashMap<>();
        for (SysmUserPost relation : relations) {
            relationByPostId.putIfAbsent(relation.getPostId(), relation);
        }
        Date now = new Date();
        for (SysmUserPost relation : relations) {
            boolean keep = postIds.contains(relation.getPostId());
            boolean active = relation.getStatus() != null && relation.getStatus() == 1;
            if (keep || !active) {
                continue;
            }
            userPostMapper.update(null, new LambdaUpdateWrapper<SysmUserPost>()
                    .eq(SysmUserPost::getId, relation.getId())
                    .set(SysmUserPost::getEndAt, now)
                    .set(SysmUserPost::getStatus, 0));
        }
        for (Long postId : postIds) {
            SysmUserPost relation = relationByPostId.get(postId);
            if (relation == null) {
                SysmUserPost created = new SysmUserPost();
                created.setUserId(userId);
                created.setPostId(postId);
                created.setStartAt(now);
                created.setStatus(1);
                userPostMapper.insert(created);
            } else if (relation.getStatus() == null || relation.getStatus() != 1) {
                // 之前离任过 —— 恢复在职（endAt 显式置空）
                userPostMapper.update(null, new LambdaUpdateWrapper<SysmUserPost>()
                        .eq(SysmUserPost::getId, relation.getId())
                        .set(SysmUserPost::getEndAt, null)
                        .set(SysmUserPost::getStatus, 1));
            }
        }
        // 岗位变动后保证「有且只有一个默认岗位 / 当前岗位」
        redundantRefresher.ensurePosts(userId);
        // 导入改的是任职记录，没走 SysmUserPostService —— 快照在这里补一次
        snapshotService.refreshUser(userId);
    }

    /**
     * 初始密码邮件等事务提交之后再发。
     *
     * <p>放在事务里发的话，一封发不出去整批用户都会回滚；
     * 提交之后再发，邮件失败只记日志，管理员可以单独重置密码。
     */
    private void sendPasswordMailsAfterCommit(List<NewUserCredential> credentials) {
        if (credentials.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            sendPasswordMails(credentials);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sendPasswordMails(credentials);
            }
        });
    }

    private void sendPasswordMails(List<NewUserCredential> credentials) {
        for (NewUserCredential credential : credentials) {
            try {
                sendPasswordMail(credential.email(), credential.username(), credential.rawPassword());
            } catch (RuntimeException e) {
                // 邮件发不出去不该把已经建好的用户删掉 —— 记日志，管理员可以单独重置密码
                log.warn("导入用户 {} 的初始密码邮件发送失败", credential.username(), e);
            }
        }
    }

    /**
     * 表头不对时的提示 —— 文案里带上「应该是什么样」的列名。
     */
    private String headerErrorMessage() {
        String expected = ExcelSupport.USERS.headerHint();
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage("system.user.import.header.invalid",
                new Object[]{expected}, "表头不正确，应为：" + expected, locale);
    }

    /**
     * 取 i18n 文案 —— 行级错误原因直接进响应体，不走 errorMessage。
     */
    private String msg(String key, Object... args) {
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage(key, args, key, locale);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /**
     * 导入文件里的一行。
     *
     * @param postIds 岗位编码解析出来的岗位 id；查表之后才填上
     * @param reasons 字段级错误；非空表示这一行不合格
     */
    private record ImportRow(int rowNumber, String username, String displayName, String email,
                             String deptCode, List<String> postCodes, String leaderUsername,
                             Integer status, List<Long> postIds, List<String> reasons) {

        ImportRow withPostIds(List<Long> postIds) {
            return new ImportRow(rowNumber, username, displayName, email, deptCode, postCodes,
                    leaderUsername, status, postIds, reasons);
        }
    }

    /**
     * 新建用户的初始密码 —— 落库存哈希，明文只走邮件。
     */
    private record NewUserCredential(String email, String username, String rawPassword) {
    }

    private long countByUsername(String username, Long excludeId) {
        LambdaQueryWrapper<SysmUser> wrapper = new LambdaQueryWrapper<SysmUser>()
                .eq(SysmUser::getUsername, username);
        if (excludeId != null) {
            wrapper.ne(SysmUser::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    private SysmUserSimpleResponse toSimpleResponse(SysmUser user) {
        SysmUserSimpleResponse response = new SysmUserSimpleResponse();
        BeanUtils.copyProperties(user, response);
        return response;
    }

    private SysmUserResponse toResponse(SysmUser user) {
        SysmUserResponse response = new SysmUserResponse();
        BeanUtils.copyProperties(user, response);
        fillDisplayFields(List.of(response), List.of(user));
        return response;
    }

    private List<SysmUserResponse> toResponses(List<SysmUser> users) {
        if (users.isEmpty()) {
            return new ArrayList<>();
        }
        List<SysmUserResponse> list = new ArrayList<>(users.size());
        for (SysmUser user : users) {
            SysmUserResponse response = new SysmUserResponse();
            BeanUtils.copyProperties(user, response);
            list.add(response);
        }
        fillDisplayFields(list, users);
        return list;
    }

    /**
     * 补齐冗余展示字段：部门名称 / 上级姓名 / 在职职务 / 额外角色
     */
    private void fillDisplayFields(List<SysmUserResponse> responses, List<SysmUser> users) {
        Map<Long, String> deptNameMap = deptService.getDeptNameMap();
        Map<Long, String> postNameMap = getPostNameMap();
        Map<Long, String> roleNameMap = getRoleNameMap();
        // 上级可能不在当前页里，按 leaderId 单独查一次
        Map<Long, String> leaderNameMap = getUserNameMap(users.stream()
                .map(SysmUser::getLeaderId)
                .filter(Objects::nonNull)
                .distinct()
                .toList());

        List<Long> userIds = users.stream().map(SysmUser::getId).toList();
        Map<Long, List<Long>> postIdsByUser = getActivePostIdsByUser(userIds);
        Map<Long, List<Long>> roleIdsByUser = getExtraRoleIdsByUser(userIds);
        // 部门名称取「默认岗位」的部门 —— 用户管理列表的所属部门列，与登录岗位无关
        Map<Long, Long> defaultDeptIdByUser = redundantRefresher.defaultDeptIdByUser(userIds);

        for (int i = 0; i < responses.size(); i++) {
            SysmUserResponse response = responses.get(i);
            SysmUser user = users.get(i);
            Long deptId = defaultDeptIdByUser.get(user.getId());
            response.setDeptId(deptId);
            response.setDeptName(deptId == null
                    ? "-" : deptNameMap.getOrDefault(deptId, "-"));
            response.setLeaderName(user.getLeaderId() == null
                    ? "-" : leaderNameMap.getOrDefault(user.getLeaderId(), "-"));

            List<Long> postIds = postIdsByUser.getOrDefault(user.getId(), List.of());
            response.setPostIds(postIds);
            response.setPostNames(postIds.stream()
                    .map(postNameMap::get)
                    .filter(name -> name != null && !name.isEmpty())
                    .collect(Collectors.joining(NAME_SEPARATOR)));

            List<Long> roleIds = roleIdsByUser.getOrDefault(user.getId(), List.of());
            response.setExtraRoleNames(roleIds.stream()
                    .map(roleNameMap::get)
                    .filter(name -> name != null && !name.isEmpty())
                    .collect(Collectors.joining(NAME_SEPARATOR)));
        }
    }

    /**
     * 按 id 批量取用户姓名
     */
    private Map<Long, String> getUserNameMap(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (SysmUser user : baseMapper.selectBatchIds(userIds)) {
            nameMap.put(user.getId(), user.getDisplayName());
        }
        return nameMap;
    }

    /**
     * 在职（status = 1）的任职记录：用户 id → 岗位 id 列表
     */
    private Map<Long, List<Long>> getActivePostIdsByUser(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<SysmUserPost> relations = userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .in(SysmUserPost::getUserId, userIds)
                .eq(SysmUserPost::getStatus, 1)
                .orderByAsc(SysmUserPost::getId));
        Map<Long, List<Long>> result = new LinkedHashMap<>();
        for (SysmUserPost relation : relations) {
            result.computeIfAbsent(relation.getUserId(), k -> new ArrayList<>()).add(relation.getPostId());
        }
        return result;
    }

    /**
     * 岗位 id → 岗位名称
     */
    private Map<Long, String> getPostNameMap() {
        Map<Long, String> nameMap = new HashMap<>();
        for (SysmPost post : postMapper.selectList(null)) {
            nameMap.put(post.getId(), post.getPostName());
        }
        return nameMap;
    }

    /**
     * 额外角色绑定：用户 id → 角色 id 列表
     */
    private Map<Long, List<Long>> getExtraRoleIdsByUser(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<SysmUserExtraRole> relations = userExtraRoleMapper.selectList(new LambdaQueryWrapper<SysmUserExtraRole>()
                .in(SysmUserExtraRole::getUserId, userIds)
                .orderByAsc(SysmUserExtraRole::getId));
        Map<Long, List<Long>> result = new LinkedHashMap<>();
        for (SysmUserExtraRole relation : relations) {
            result.computeIfAbsent(relation.getUserId(), k -> new ArrayList<>()).add(relation.getRoleId());
        }
        return result;
    }

    private Map<Long, String> getRoleNameMap() {
        Map<Long, String> nameMap = new HashMap<>();
        for (SysmRole role : roleMapper.selectList(null)) {
            nameMap.put(role.getId(), role.getRoleName());
        }
        return nameMap;
    }

    /**
     * {@code leaderId} → {@code leaderUserId} 字段名不一致，BeanUtils 拷不过去，手工补。
     * {@code displayName} / {@code phone} 同名字段，BeanUtils 会拷过去。
     *
     * <p>{@code deptId} 在 {@code user} 表上已经删掉了，这里取「当前登录岗位」的部门 ——
     * 对下游（BPM 圈候选人、条件求值）语义不变。用户管理列表的所属部门则取默认岗位。
     */
    private UserInfo toUserInfo(SysmUser sysUser) {
        if (sysUser == null) {
            return null;
        }

        UserInfo userInfo = new UserInfo();
        BeanUtils.copyProperties(sysUser, userInfo);
        userInfo.setLeaderUserId(sysUser.getLeaderId());
        userInfo.setDeptId(redundantRefresher.currentDeptId(sysUser.getId()));

        return userInfo;
    }
}
