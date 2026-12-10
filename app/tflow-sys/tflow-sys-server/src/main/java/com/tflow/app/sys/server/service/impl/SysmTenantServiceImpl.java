package com.tflow.app.sys.server.service.impl;

import com.alibaba.excel.exception.ExcelRuntimeException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.api.dto.DataScopeType;
import com.tflow.app.sys.server.dto.SysmDeptCreateRequest;
import com.tflow.app.sys.server.dto.SysmPositionCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmRoleCreateRequest;
import com.tflow.app.sys.server.dto.SysmTenantCreateRequest;
import com.tflow.app.sys.server.dto.SysmTenantUpdateRequest;
import com.tflow.app.sys.server.dto.SysmUserCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserPostCreateRequest;
import com.tflow.app.sys.server.entity.SysOAuthClient;
import com.tflow.app.sys.server.entity.SysmDept;
import com.tflow.app.sys.server.entity.SysmDictItem;
import com.tflow.app.sys.server.entity.SysmDictType;
import com.tflow.app.sys.server.entity.SysmPermission;
import com.tflow.app.sys.server.entity.SysmPosition;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.entity.SysmPostRole;
import com.tflow.app.sys.server.entity.SysmRole;
import com.tflow.app.sys.server.entity.SysmRolePerm;
import com.tflow.app.sys.server.entity.SysmTenant;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.entity.SysmUserExtraRole;
import com.tflow.app.sys.server.entity.SysmUserPost;
import com.tflow.app.sys.server.mapper.SysOAuthClientMapper;
import com.tflow.app.sys.server.mapper.SysmDeptMapper;
import com.tflow.app.sys.server.mapper.SysmDictItemMapper;
import com.tflow.app.sys.server.mapper.SysmDictTypeMapper;
import com.tflow.app.sys.server.mapper.SysmPermissionMapper;
import com.tflow.app.sys.server.mapper.SysmPositionMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.mapper.SysmPostRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRoleMapper;
import com.tflow.app.sys.server.mapper.SysmRolePermMapper;
import com.tflow.app.sys.server.mapper.SysmTenantMapper;
import com.tflow.app.sys.server.mapper.SysmUserExtraRoleMapper;
import com.tflow.app.sys.server.mapper.SysmUserMapper;
import com.tflow.app.sys.server.mapper.SysmUserPostMapper;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmTenantCreateResponse;
import com.tflow.app.sys.server.response.SysmTenantResponse;
import com.tflow.app.sys.server.response.SysmUserCreateResponse;
import com.tflow.app.sys.server.service.SysmDeptService;
import com.tflow.app.sys.server.service.SysmPositionService;
import com.tflow.app.sys.server.service.SysmPostRoleService;
import com.tflow.app.sys.server.service.SysmPostService;
import com.tflow.app.sys.server.service.SysmRoleService;
import com.tflow.app.sys.server.service.SysmTenantService;
import com.tflow.app.sys.server.service.SysmUserPostService;
import com.tflow.app.sys.server.service.SysmUserService;
import com.tflow.app.sys.server.service.SysUserPermissionSnapshotService;
import com.tflow.app.sys.server.support.ExcelSupport;
import com.tflow.app.sys.server.support.ImportCounter;
import com.tflow.app.sys.server.support.SysmTenantStatusCache;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.function.common.support.TenantSupport;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.zone.LocaleZoneContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 商户（租户）管理服务实现 —— docs/API.md §16.10。
 *
 * <p><b>到期时间只到「日」：</b>实体里存的是 {@link Date}（按 UTC 零点落库，
 * 跟连接串的 {@code connectionTimeZone=UTC} 对齐），接口出入参用 {@link LocalDate}，
 * 线上就是 {@code yyyy-MM-dd}，跟导入模板里的「到期时间」列是同一个格式。
 * 用固定的 UTC 做换算，请求头 {@code X-Timezone} 变了也不会把日期挪走。
 *
 * <p><b>删除商户会连带清数据：</b>该商户下的部门 / 职务 / 用户 / 角色 / 权限
 * 以及它们之间的关联表全部删掉，顺序按外键约束排（见 {@link #deleteTenantData}）。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SysmTenantServiceImpl extends ServiceImpl<SysmTenantMapper, SysmTenant> implements SysmTenantService {

    /**
     * 商户编码格式：字母开头，只能含字母、数字、下划线，最长 50 位
     */
    private static final Pattern TENANT_CODE_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,49}$");

    /**
     * 邮箱格式
     */
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");

    /**
     * 到期时间的换算时区 —— 固定 UTC，不跟请求走
     */
    private static final ZoneId EXPIRE_ZONE = ZoneOffset.UTC;

    /**
     * 导入文件里「到期时间」列的宽松格式 —— 月 / 日可以一位也可以两位
     */
    private static final DateTimeFormatter EXPIRE_DATE_FORMATTER = DateTimeFormatter.ofPattern("uuuu-M-d");

    /**
     * 商户管理员的角色编码 —— 租户内唯一，每个商户都有一个
     */
    private static final String ADMIN_ROLE_CODE = "admin";

    /**
     * 商户管理员的角色名称 / 管理员账号的姓名
     */
    private static final String ADMIN_NAME = "管理员";

    /**
     * 商户管理员的登录用户名 —— 租户内唯一
     */
    private static final String ADMIN_USERNAME = "admin";

    /**
     * 商户管理员的职务 / 岗位编码 —— 租户内唯一
     */
    private static final String ADMIN_POSITION_CODE = "admin";

    /**
     * 商户管理员的职务名称 —— 同时用作岗位名称和职务等级名称
     */
    private static final String ADMIN_POSITION_NAME = "系统管理员";

    /**
     * 商户管理员的职务等级 —— 数字越小等级越高，管理员放最高一级
     */
    private static final int ADMIN_POSITION_LEVEL = 0;

    /**
     * 商户管理员默认能用的权限来自这两个 client —— 平台自己那套通用能力。
     *
     * <p>只取「非平台特有」的（{@code is_platform_only = 0}）：平台专有的权限
     * （比如商户管理本身）不给租户。
     */
    private static final List<String> SHARED_PERMISSION_CLIENTS = List.of("sys-server", "bpm-server");

    /**
     * 商户开通时要追加回调地址的 client —— 商户域名登录走的就是这个 client
     */
    private static final String TENANT_LOGIN_CLIENT_ID = "sys-server";

    /**
     * OAuth2 登录回调的固定路径片段。
     *
     * <p>挑模板地址时优先选路径里带这段的：同一个 client 上可能还挂着手工加的自定义回调，
     * 那些不适合当模板。
     */
    private static final String LOGIN_CALLBACK_MARKER = "/login/oauth2/code/";

    /**
     * 合法的商户状态：1 正常 0 禁用 -1 注销
     */
    private static final Set<Integer> VALID_STATUS = Set.of(1, 0, -1);

    private final SysmDeptMapper deptMapper;
    private final SysmPositionMapper positionMapper;
    private final SysmRoleMapper roleMapper;
    private final SysmPermissionMapper permissionMapper;
    private final SysmUserMapper userMapper;
    private final SysmUserPostMapper userPostMapper;
    private final SysmUserExtraRoleMapper userExtraRoleMapper;
    private final SysmPostMapper postMapper;
    private final SysmPostRoleMapper postRoleMapper;
    private final SysmRolePermMapper rolePermMapper;
    private final SysOAuthClientMapper oauthClientMapper;
    private final SysmDictTypeMapper dictTypeMapper;
    private final SysmDictItemMapper dictItemMapper;
    private final SysmRoleService roleService;
    private final SysmUserService userService;
    private final SysmDeptService deptService;
    private final SysmPositionService positionService;
    private final SysmPostService postService;
    private final SysmPostRoleService postRoleService;
    private final SysmUserPostService userPostService;
    private final MessageSource messageSource;
    /**
     * 商户状态缓存 —— 状态改成禁用 / 注销后同步进去，
     * 各个资源服务器的 {@code TenantAwareFilter} 通过内部接口读同一份数据
     */
    private final SysmTenantStatusCache tenantStatusCache;
    /**
     * 用户权限快照 —— 删商户时一并清掉
     */
    private final SysUserPermissionSnapshotService snapshotService;

    @Override
    public SysmTenant getByCode(String tenantCode) {
        return this.getOne(
                new LambdaQueryWrapper<SysmTenant>()
                        .eq(SysmTenant::getTenantCode, tenantCode)
        );
    }

    @Override
    public PageResponse<SysmTenantResponse> listTenants(String tenantName, String tenantCode, Integer status,
                                                         int page, int size) {
        LambdaQueryWrapper<SysmTenant> wrapper = new LambdaQueryWrapper<>();
        if (tenantName != null && !tenantName.isBlank()) {
            wrapper.like(SysmTenant::getTenantName, tenantName.trim());
        }
        if (tenantCode != null && !tenantCode.isBlank()) {
            wrapper.like(SysmTenant::getTenantCode, tenantCode.trim());
        }
        if (status != null) {
            wrapper.eq(SysmTenant::getStatus, status);
        }
        wrapper.orderByAsc(SysmTenant::getId);

        Page<SysmTenant> pageResult = baseMapper.selectPage(new Page<>(page, size), wrapper);
        List<SysmTenantResponse> list = pageResult.getRecords().stream().map(this::toResponse).toList();
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(), pageResult.getTotal());
    }

    @Override
    public List<SysmTenantResponse> listAllTenants() {
        // 顶栏「当前商户」切换下拉用 —— 只有平台用户能调（商户档案本身就是平台侧的东西）
        requirePlatformTenant();
        return baseMapper.selectList(new LambdaQueryWrapper<SysmTenant>()
                        .orderByAsc(SysmTenant::getId))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public SysmTenantCreateResponse createTenant(SysmTenantCreateRequest request) {
        requirePlatformTenant();
        SystemErrors.requireText(request.getTenantName(), "TENANT-400", "system.tenant.name.coderequired");
        SystemErrors.requireText(request.getTenantCode(), "TENANT-400", "system.tenant.name.coderequired");
        requireLengths(request.getTenantName(), request.getTenantCode(), request.getContactName(),
                request.getContactPhone(), request.getEmail(), request.getLogo(), request.getAddress(),
                request.getBusinessLicense(), request.getRemark());

        String tenantCode = request.getTenantCode().trim();
        SystemErrors.require(TENANT_CODE_PATTERN.matcher(tenantCode).matches(),
                "TENANT-400", "system.tenant.code.format");
        SystemErrors.require(isValidEmail(request.getEmail()), "TENANT-400", "system.tenant.email.invalid");

        Integer status = request.getStatus() == null ? 1 : request.getStatus();
        SystemErrors.require(VALID_STATUS.contains(status), "TENANT-400", "system.tenant.status.invalid");

        // 商户管理员的初始密码通过商户邮箱下发 —— 没有邮箱管理员登不进来
        SystemErrors.requireText(request.getEmail(), "TENANT-400", "system.tenant.bootstrap.email.required");

        SystemErrors.require(countByCode(tenantCode, null) == 0, "TENANT-409", "system.tenant.code.exists");

        SysmTenant tenant = new SysmTenant();
        tenant.setTenantName(request.getTenantName().trim());
        tenant.setTenantCode(tenantCode);
        tenant.setContactName(request.getContactName());
        tenant.setContactPhone(request.getContactPhone());
        tenant.setEmail(request.getEmail());
        tenant.setLogo(request.getLogo());
        tenant.setAddress(request.getAddress());
        tenant.setBusinessLicense(request.getBusinessLicense());
        tenant.setStatus(status);
        tenant.setExpireTime(toExpireDate(request.getExpireTime()));
        tenant.setRemark(request.getRemark());
        stampCreate(tenant);
        baseMapper.insert(tenant);
        String adminPassword = bootstrapTenant(tenant);
        // 商户域名（子域名 = 商户编码）要能完成 OAuth2 登录回调，得先在 client 上登记
        appendTenantRedirectUri(tenant.getTenantCode());
        // 新建时直接是禁用 / 注销的（少见，但接口允许），一开通就该被拦住
        syncTenantStatus(tenant.getId(), status);

        SysmTenantCreateResponse response = new SysmTenantCreateResponse();
        BeanUtils.copyProperties(toResponse(tenant), response);
        response.setAdminUsername(ADMIN_USERNAME);
        response.setAdminPassword(adminPassword);
        return response;
    }

    /**
     * 商户开通一套 —— 创建商户时一并把「公司 + 管理员职务 / 岗位 / 角色 / 账号」建好。
     *
     * <ol>
     *   <li>建公司（顶级机构），名称 / 编码直接用商户的名称 / 编码</li>
     *   <li>建「系统管理员」职务（{@code admin}，等级 0）</li>
     *   <li>在公司下建「系统管理员」岗位（{@code admin}），关联上面这个职务</li>
     *   <li>建「管理员」角色（{@code admin}），绑平台公共权限，并挂到该岗位（范围：本公司）</li>
     *   <li>建「管理员」账号（{@code admin}），分配该岗位（默认 + 当前登录岗位）</li>
     * </ol>
     *
     * <p><b>为什么要切租户上下文：</b>新商户的部门 / 职务 / 岗位 / 角色 / 用户 / 绑定都得落在新租户名下。
     * 租户拦截器按 {@code TenantContextHolder} 过滤，MetaObjectHandler 也从那里取
     * tenant_id —— 不切的话这些行会全部落到平台租户下面，租户内还会出现
     * 「admin 角色已存在」之类的假冲突。
     *
     * <p><b>权限要先查再切：</b>平台的公共权限树属于平台租户，切到新租户后就查不到了。
     */
    private String bootstrapTenant(SysmTenant tenant) {
        Long platformTenantId = TenantSupport.PLATFORM_TENANT_ID;
        List<Long> permIds = listSharedPermissionIds(platformTenantId);
        if (permIds.isEmpty()) {
            log.warn("商户 {} 的管理员角色没有绑到任何权限 —— 检查 sys-server / bpm-server 的权限"
                    + "是否属于平台租户、且 is_platform_only = 0", tenant.getTenantCode());
        }

        // 字典整份复制给新商户。读取必须在切租户之前 —— 拦截器按 tenant_id 过滤，
        // 切过去之后就查不到平台这一套了
        List<SysmDictType> platformDictTypes = dictTypeMapper.selectList(null);
        List<SysmDictItem> platformDictItems = dictItemMapper.selectList(null);

        String adminPassword = null;
        try {
            // ── 从这里开始，操作都算发生在这个新商户名下
            TenantContextHolder.setTenantId(tenant.getId());

            // 1. 公司 —— 顶级机构默认就是公司（SysmDeptServiceImpl#resolveDeptType），名称用商户名称
            SysmDeptCreateRequest deptRequest = new SysmDeptCreateRequest();
            deptRequest.setParentId(SysmDeptServiceImpl.ROOT_PARENT_ID);
            deptRequest.setDeptName(tenant.getTenantName());
            // 商户编码和部门编码是同一套格式约束（字母开头 + 字母数字下划线），直接复用
            deptRequest.setDeptCode(tenant.getTenantCode());
            deptRequest.setSort(0);
            Long companyId = deptService.createDept(deptRequest).getId();

            // 2. 管理员职务
            SysmPositionCreateRequest positionRequest = new SysmPositionCreateRequest();
            positionRequest.setPosName(ADMIN_POSITION_NAME);
            positionRequest.setPosCode(ADMIN_POSITION_CODE);
            positionRequest.setPosLevel(ADMIN_POSITION_LEVEL);
            positionRequest.setPosLevelName(ADMIN_POSITION_NAME);
            Long positionId = positionService.createPosition(positionRequest).getId();

            // 3. 管理员岗位 —— 挂在刚建好的公司下，职务指向上一步的职务
            SysmPostCreateRequest postRequest = new SysmPostCreateRequest();
            postRequest.setDeptId(companyId);
            postRequest.setPositionId(positionId);
            postRequest.setPostName(ADMIN_POSITION_NAME);
            postRequest.setPostCode(ADMIN_POSITION_CODE);
            postRequest.setSort(0);
            postRequest.setStatus(1);
            Long postId = postService.createPost(postRequest).getId();

            // 4. 管理员角色
            SysmRoleCreateRequest roleRequest = new SysmRoleCreateRequest();
            roleRequest.setRoleName(ADMIN_NAME);
            roleRequest.setRoleCode(ADMIN_ROLE_CODE);
            roleRequest.setRemark("商户管理员（创建商户时自动创建）");
            Long roleId = roleService.createRole(roleRequest).getId();

            // 4.1 绑权限 —— 直接写 role_perm，不走 SysmRolePermService：
            //     那个服务会先校验权限是否存在，而权限属于平台租户，
            //     在新租户的上下文里查不到，会误报「权限不存在」
            for (Long permId : permIds) {
                SysmRolePerm relation = new SysmRolePerm();
                relation.setRoleId(roleId);
                relation.setPermId(permId);
                rolePermMapper.insert(relation);
            }

            // 4.2 角色挂到岗位上 —— 权限链路是「用户 → 岗位 → 角色 → 权限」，
            //     范围给「本公司」，管理员才能看到自己商户下的数据
            SysmPostRoleCreateRequest postRoleRequest = new SysmPostRoleCreateRequest();
            postRoleRequest.setPostId(postId);
            postRoleRequest.setRoleId(roleId);
            postRoleRequest.setDataScope(DataScopeType.COMPANY.name());
            postRoleService.createPostRole(postRoleRequest);

            // 5. 管理员账号 + 分配岗位（首次分配时服务端会补上默认 / 当前岗位）
            SysmUserCreateRequest userRequest = new SysmUserCreateRequest();
            userRequest.setUsername(ADMIN_USERNAME);
            userRequest.setDisplayName(ADMIN_NAME);
            // 商户邮箱就是管理员的邮箱 —— 初始密码通过它下发
            userRequest.setEmail(tenant.getEmail());
            userRequest.setStatus(1);
            SysmUserCreateResponse admin = userService.createUser(userRequest);
            Long userId = admin.getId();
            adminPassword = admin.getPassword();

            SysmUserPostCreateRequest userPostRequest = new SysmUserPostCreateRequest();
            userPostRequest.setUserId(userId);
            userPostRequest.setPostId(postId);
            userPostRequest.setIsDefault(true);
            userPostService.createUserPost(userPostRequest);

            // 6. 字典 —— 复制平台那一套（流程分类等），新商户开箱即可用
            copyDictionaries(platformDictTypes, platformDictItems);

            log.info("商户 {} 开通完成：公司 id={}，职务 id={}，岗位 id={}，角色 id={}，管理员用户 id={}，"
                            + "已绑定权限 {} 条，已复制字典 {} 个",
                    tenant.getTenantCode(), companyId, positionId, postId, roleId, userId, permIds.size(),
                    platformDictTypes.size());
        } finally {
            // 上下文必须还原 —— 线程池会复用线程，串了就是别的租户看到别的数据
            TenantContextHolder.setTenantId(platformTenantId);
        }
        return adminPassword;
    }

    /**
     * 把平台租户的字典复制到当前租户上下文下。
     *
     * <p>只复制字典，不复制租户自定义的其它数据 —— 字典是「系统默认值」，
     * 新商户开箱就该有一套能用的下拉。id 不能带过来，tenant_id / create_time
     * 由 MetaObjectHandler 按当前上下文重新填。
     *
     * @param types 平台租户的字典类型（切租户之前读出来的）
     * @param items 平台租户的字典项（切租户之前读出来的）
     */
    private void copyDictionaries(List<SysmDictType> types, List<SysmDictItem> items) {
        for (SysmDictType source : types) {
            SysmDictType copy = new SysmDictType();
            copy.setDictCode(source.getDictCode());
            copy.setDictName(source.getDictName());
            copy.setRemark(source.getRemark());
            copy.setStatus(source.getStatus());
            dictTypeMapper.insert(copy);
        }
        for (SysmDictItem source : items) {
            SysmDictItem copy = new SysmDictItem();
            copy.setDictCode(source.getDictCode());
            copy.setItemLabel(source.getItemLabel());
            copy.setItemValue(source.getItemValue());
            copy.setSort(source.getSort());
            copy.setStatus(source.getStatus());
            copy.setRemark(source.getRemark());
            dictItemMapper.insert(copy);
        }
    }

    /**
     * 商户管理员默认能用的权限：sys-server / bpm-server 两个 client 下，
     * 属于平台租户、且「非平台特有」（{@code is_platform_only = 0}）的那些。
     *
     * <p>限定平台租户是有意的：别的租户自建的私有权限不该被新商户继承。
     *
     * @param platformTenantId 平台租户 id（当前操作方所属的租户）
     */
    private List<Long> listSharedPermissionIds(Long platformTenantId) {
        List<Long> clientIds = new ArrayList<>();
        for (String clientId : SHARED_PERMISSION_CLIENTS) {
            // 限定平台租户 —— 各租户都可能有自己的一套 client，不限定会查出多行
            SysOAuthClient client = oauthClientMapper.selectOne(new LambdaQueryWrapper<SysOAuthClient>()
                    .eq(SysOAuthClient::getClientId, clientId)
                    .eq(SysOAuthClient::getTenantId, platformTenantId));
            if (client != null) {
                clientIds.add(client.getId());
            } else {
                log.warn("平台租户下没有 client {}，跳过它的权限", clientId);
            }
        }
        if (clientIds.isEmpty()) {
            return List.of();
        }
        return permissionMapper.selectList(new LambdaQueryWrapper<SysmPermission>()
                        .in(SysmPermission::getClientId, clientIds)
                        .eq(SysmPermission::getIsPlatformOnly, 0)
                        .eq(SysmPermission::getTenantId, platformTenantId))
                .stream()
                .map(SysmPermission::getId)
                .toList();
    }

    /**
     * 把新商户的回调地址追加到平台 {@code sys-server} client 的回调列表里。
     *
     * <p><b>地址怎么来的：</b>模板取该 client 已有的回调地址，只把子域名换成商户编码，
     * scheme / 域名后缀 / 端口 / 路径一律照抄。比如模板
     * {@code https://admin.myservice.xin/api/sys-server/login/oauth2/code/sys-server}
     * 对应商户 {@code process1} 就是
     * {@code https://process1.myservice.xin/api/sys-server/login/oauth2/code/sys-server}。
     * 挑模板时优先选路径里带 {@code /login/oauth2/code/} 的，避免拿到手工加的自定义回调。
     *
     * <p>失败只记日志、不阻断开通：client 没配或者模板都没有时，商户照样建出来，
     * 后续在「客户端管理」里手工补回调地址即可。
     */
    private void appendTenantRedirectUri(String tenantCode) {
        SysOAuthClient client = oauthClientMapper.selectOne(new LambdaQueryWrapper<SysOAuthClient>()
                .eq(SysOAuthClient::getClientId, TENANT_LOGIN_CLIENT_ID)
                .eq(SysOAuthClient::getTenantId, TenantSupport.PLATFORM_TENANT_ID));
        if (client == null) {
            log.warn("平台租户下没有 client {}，跳过为商户 {} 追加回调地址", TENANT_LOGIN_CLIENT_ID, tenantCode);
            return;
        }

        List<String> redirectUris = new ArrayList<>();
        if (client.getRedirectUri() != null && !client.getRedirectUri().isBlank()) {
            for (String uri : client.getRedirectUri().split(",")) {
                if (!uri.isBlank()) {
                    redirectUris.add(uri.trim());
                }
            }
        }

        String tenantUri = buildTenantRedirectUri(redirectUris, tenantCode);
        if (tenantUri == null) {
            log.warn("client {} 的回调地址里没有带子域名的模板，跳过为商户 {} 追加",
                    TENANT_LOGIN_CLIENT_ID, tenantCode);
            return;
        }
        if (redirectUris.contains(tenantUri)) {
            return;
        }

        redirectUris.add(tenantUri);
        client.setRedirectUri(String.join(",", redirectUris));
        oauthClientMapper.updateById(client);
        log.info("商户 {} 的回调地址已追加到 client {}：{}", tenantCode, TENANT_LOGIN_CLIENT_ID, tenantUri);
    }

    /**
     * 按已有回调地址推出商户自己的回调地址。
     *
     * @return 推不出来（没有带子域名的模板、或者模板不是合法 URI）时返回 {@code null}
     */
    private String buildTenantRedirectUri(List<String> existing, String tenantCode) {
        String template = existing.stream()
                .filter(uri -> uri.contains(LOGIN_CALLBACK_MARKER) && hostOf(uri) != null && hasSubdomain(hostOf(uri)))
                .findFirst()
                .orElseGet(() -> existing.stream()
                        .filter(uri -> hostOf(uri) != null && hasSubdomain(hostOf(uri)))
                        .findFirst()
                        .orElse(null));
        if (template == null) {
            return null;
        }

        URI parsed;
        try {
            parsed = URI.create(template);
        } catch (IllegalArgumentException e) {
            log.warn("client {} 的回调地址不是合法 URI，无法作模板：{}", TENANT_LOGIN_CLIENT_ID, template);
            return null;
        }
        String host = parsed.getHost();
        // admin.myservice.xin → myservice.xin
        String baseDomain = host.substring(host.indexOf('.') + 1);

        StringBuilder sb = new StringBuilder();
        sb.append(parsed.getScheme() == null ? "https" : parsed.getScheme())
                .append("://")
                .append(tenantCode)
                .append('.')
                .append(baseDomain);
        if (parsed.getPort() > 0) {
            sb.append(':').append(parsed.getPort());
        }
        if (parsed.getRawPath() != null) {
            sb.append(parsed.getRawPath());
        }
        if (parsed.getRawQuery() != null) {
            sb.append('?').append(parsed.getRawQuery());
        }
        return sb.toString();
    }

    /**
     * 取 URI 的 host，解析不了就返回 {@code null}
     */
    private String hostOf(String uri) {
        try {
            return URI.create(uri).getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * host 是否带子域名：至少三段（如 {@code admin.myservice.xin}），
     * 且末段不是纯数字（排除 IP）
     */
    private boolean hasSubdomain(String host) {
        if (host == null) {
            return false;
        }
        String[] labels = host.split("\\.");
        return labels.length >= 3 && !labels[labels.length - 1].chars().allMatch(Character::isDigit);
    }

    @Override
    @Transactional
    public SysmTenantResponse updateTenant(Long id, SysmTenantUpdateRequest request) {
        requirePlatformTenant();
        SysmTenant tenant = baseMapper.selectById(id);
        SystemErrors.require(tenant != null, "TENANT-404", "system.tenant.notfound");
        requireLengths(request.getTenantName(), request.getTenantCode(), request.getContactName(),
                request.getContactPhone(), request.getEmail(), request.getLogo(), request.getAddress(),
                request.getBusinessLicense(), request.getRemark());

        if (request.getTenantCode() != null) {
            String tenantCode = request.getTenantCode().trim();
            SystemErrors.require(TENANT_CODE_PATTERN.matcher(tenantCode).matches(),
                    "TENANT-400", "system.tenant.code.format");
            SystemErrors.require(countByCode(tenantCode, id) == 0, "TENANT-409", "system.tenant.code.exists");
            tenant.setTenantCode(tenantCode);
        }
        if (request.getTenantName() != null) {
            tenant.setTenantName(request.getTenantName().trim());
        }
        if (request.getContactName() != null) {
            tenant.setContactName(request.getContactName());
        }
        if (request.getContactPhone() != null) {
            tenant.setContactPhone(request.getContactPhone());
        }
        if (request.getEmail() != null) {
            SystemErrors.require(isValidEmail(request.getEmail()), "TENANT-400", "system.tenant.email.invalid");
            tenant.setEmail(request.getEmail());
        }
        if (request.getLogo() != null) {
            tenant.setLogo(request.getLogo());
        }
        if (request.getAddress() != null) {
            tenant.setAddress(request.getAddress());
        }
        if (request.getBusinessLicense() != null) {
            tenant.setBusinessLicense(request.getBusinessLicense());
        }
        if (request.getStatus() != null) {
            SystemErrors.require(VALID_STATUS.contains(request.getStatus()), "TENANT-400", "system.tenant.status.invalid");
            tenant.setStatus(request.getStatus());
        }
        if (request.hasExpireTime()) {
            // 传 null 表示改成长期有效
            tenant.setExpireTime(toExpireDate(request.getExpireTime()));
        }
        if (request.getRemark() != null) {
            tenant.setRemark(request.getRemark());
        }
        stampUpdate(tenant);
        baseMapper.updateById(tenant);
        // 状态可能刚被改成禁用 / 注销（或改回正常）—— 同步黑名单，令牌没过期也进不来
        syncTenantStatus(tenant.getId(), tenant.getStatus());
        return toResponse(tenant);
    }

    @Override
    @Transactional
    public SysmTenantResponse deleteTenant(Long id) {
        requirePlatformTenant();
        SysmTenant tenant = baseMapper.selectById(id);
        SystemErrors.require(tenant != null, "TENANT-404", "system.tenant.notfound");
        // 平台商户（默认商户）删了整张平台就没了 —— 不让删，只能禁用
        SystemErrors.require(!TenantSupport.PLATFORM_TENANT_ID.equals(id), "TENANT-400", "system.tenant.platform.cannotdelete");

        deleteTenantData(id);
        baseMapper.deleteById(id);
        // 商户没了，把它按「注销」拉黑：还在有效期内的令牌不该继续访问业务接口
        syncTenantStatus(id, -1);
        return toResponse(tenant);
    }

    /**
     * 商户状态 → {@link SysmTenantStatusCache}。
     *
     * <p>{@code 1 正常} 放行，{@code 0 禁用} / {@code -1 注销} 拦住；
     * 各资源服务器的 {@code TenantAwareFilter} 通过 sys-server 内部接口读这份缓存，
     * 命中直接 403，不用等令牌过期。
     *
     * <p><b>提交后再写：</b>状态更新和缓存写入在同一个事务里，事务回滚时不能出现
     * 「库还是正常的、缓存已经拉黑」。没有事务（比如单元测试直接调）就立即写。
     */
    private void syncTenantStatus(Long tenantId, Integer status) {
        if (tenantId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    tenantStatusCache.sync(tenantId, status);
                }
            });
            return;
        }
        tenantStatusCache.sync(tenantId, status);
    }

    // ─────────────────────────── 导出 / 导入（docs/API.md §16.10.5 ~ §16.10.7） ───────────────────────────

    @Override
    public byte[] exportTenants() {
        List<SysmTenant> tenants = baseMapper.selectList(new LambdaQueryWrapper<SysmTenant>()
                .orderByAsc(SysmTenant::getId));

        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(ExcelSupport.TENANTS.templateHeaders()));
        for (SysmTenant tenant : tenants) {
            rows.add(List.of(
                    nullToEmpty(tenant.getTenantName()),
                    nullToEmpty(tenant.getTenantCode()),
                    nullToEmpty(tenant.getContactName()),
                    nullToEmpty(tenant.getContactPhone()),
                    nullToEmpty(tenant.getEmail()),
                    nullToEmpty(tenant.getLogo()),
                    nullToEmpty(tenant.getAddress()),
                    nullToEmpty(tenant.getBusinessLicense()),
                    ExcelSupport.tenantStatusLabel(tenant.getStatus()),
                    expireDateText(tenant.getExpireTime()),
                    nullToEmpty(tenant.getRemark())));
        }
        return ExcelSupport.TENANTS.write(rows);
    }

    @Override
    public byte[] getTenantImportTemplate() {
        // 模板是 classpath 下的静态文件，直接读出来返回
        return ExcelSupport.TENANTS.templateContent();
    }

    @Override
    @Transactional
    public SysmImportResult importTenants(MultipartFile file, boolean overwriteExisting) {
        SystemErrors.require(file != null && !file.isEmpty(), "TENANT-400", "system.tenant.import.file.required");
        String filename = file.getOriginalFilename();
        SystemErrors.require(filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"),
                "TENANT-400", "system.tenant.import.file.required");

        List<ExcelSupport.SheetRow> sheetRows;
        try (InputStream in = file.getInputStream()) {
            sheetRows = ExcelSupport.TENANTS.read(in);
        } catch (IOException | ExcelRuntimeException e) {
            // EasyExcel 的异常都在 ExcelRuntimeException 下面（ExcelAnalysisException /
            // ExcelCommonException / ExcelDataConvertException 是它的兄弟类），这里统一收口
            log.warn("解析商户导入文件失败: {}", filename, e);
            throw SystemErrors.of("TENANT-400", "system.tenant.import.file.invalid");
        }
        SystemErrors.require(!sheetRows.isEmpty(), "TENANT-400", "system.tenant.import.file.invalid");
        // 表头不对就没法继续解析（列对不上），整份拒绝
        if (!ExcelSupport.TENANTS.isTemplateHeader(sheetRows.get(0))) {
            throw SystemErrors.of("TENANT-400", headerErrorMessage());
        }

        ImportCounter counter = new ImportCounter();
        List<ImportRow> rows = parseRows(sheetRows, counter);

        // 库里已有的商户：编码 → 商户
        List<SysmTenant> existingTenants = baseMapper.selectList(null);
        Map<String, SysmTenant> existingByCode = new LinkedHashMap<>();
        for (SysmTenant tenant : existingTenants) {
            existingByCode.putIfAbsent(tenant.getTenantCode(), tenant);
        }

        // 先按「编码是否已存在」分流：已存在且不覆盖的整条跳过（不该再报行级错误，
        // 否则同一条既算 skipped 又出现在 failed 里）
        List<ImportRow> newRows = new ArrayList<>();
        List<ImportRow> overwriteRows = new ArrayList<>();
        for (ImportRow row : rows) {
            if (existingByCode.containsKey(row.tenantCode())) {
                overwriteRows.add(row);
            } else {
                newRows.add(row);
            }
        }

        // ── 新建
        for (ImportRow row : newRows) {
            SysmTenant tenant = new SysmTenant();
            applyImportRow(tenant, row);
            stampCreate(tenant);
            baseMapper.insert(tenant);
            syncTenantStatus(tenant.getId(), row.status());
            counter.imported();
        }

        // ── 覆盖已存在的商户
        if (!overwriteExisting) {
            // 不覆盖：已存在的商户编码整条跳过
            for (int i = 0; i < overwriteRows.size(); i++) {
                counter.skipped();
            }
        } else {
            for (ImportRow row : overwriteRows) {
                SysmTenant tenant = existingByCode.get(row.tenantCode());
                // 用 LambdaUpdateWrapper 显式 set：空单元格要能把旧值清掉（updateById 会跳过 null）
                baseMapper.update(null, new LambdaUpdateWrapper<SysmTenant>()
                        .eq(SysmTenant::getId, tenant.getId())
                        .set(SysmTenant::getTenantName, row.tenantName())
                        .set(SysmTenant::getContactName, emptyToNull(row.contactName()))
                        .set(SysmTenant::getContactPhone, emptyToNull(row.contactPhone()))
                        .set(SysmTenant::getEmail, emptyToNull(row.email()))
                        .set(SysmTenant::getLogo, emptyToNull(row.logo()))
                        .set(SysmTenant::getAddress, emptyToNull(row.address()))
                        .set(SysmTenant::getBusinessLicense, emptyToNull(row.businessLicense()))
                        .set(SysmTenant::getStatus, row.status())
                        .set(SysmTenant::getExpireTime, toExpireDate(row.expireTime()))
                        .set(SysmTenant::getRemark, emptyToNull(row.remark()))
                        .set(SysmTenant::getUpdateTime, new Date())
                        .set(SysmTenant::getUpdateBy, UserUtils.currentUserId()));
                // 导入的状态列同样可能是禁用 / 注销
                syncTenantStatus(tenant.getId(), row.status());
                counter.overwritten();
            }
        }

        return counter.toResult();
    }

    /**
     * 逐行解析 + 字段级校验；整行空白跳过，字段有问题的行记进 {@code counter}。
     *
     * <p>文件内商户编码重复也算行级错误，保留第一次出现的行。
     */
    private List<ImportRow> parseRows(List<ExcelSupport.SheetRow> sheetRows, ImportCounter counter) {
        List<ImportRow> rows = new ArrayList<>();
        Map<String, Integer> firstRowByCode = new LinkedHashMap<>();
        for (ExcelSupport.SheetRow sheetRow : sheetRows) {
            if (sheetRow.rowNumber() <= 1 || sheetRow.isBlank()) {
                continue;
            }
            ImportRow row = parseImportRow(sheetRow);
            if (!row.reasons().isEmpty()) {
                counter.fail(sheetRow.rowNumber(), row.tenantCode(), row.reasons());
                continue;
            }
            Integer firstRow = firstRowByCode.putIfAbsent(row.tenantCode(), sheetRow.rowNumber());
            if (firstRow != null) {
                counter.fail(sheetRow.rowNumber(), row.tenantCode(),
                        // 行号传 String：传 Integer 会被 MessageFormat 加千分位（1000 -> 1,000）
                        msg("system.tenant.import.err.duplicate", String.valueOf(firstRow)));
                continue;
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * 解析并校验一行 —— 字段级错误收集到 {@code reasons}，不抛异常。
     */
    private ImportRow parseImportRow(ExcelSupport.SheetRow sheetRow) {
        List<String> reasons = new ArrayList<>();
        String tenantName = sheetRow.cell(0);
        String tenantCode = sheetRow.cell(1);
        String contactName = sheetRow.cell(2);
        String contactPhone = sheetRow.cell(3);
        String email = sheetRow.cell(4);
        String logo = sheetRow.cell(5);
        String address = sheetRow.cell(6);
        String businessLicense = sheetRow.cell(7);
        String statusRaw = sheetRow.cell(8);
        String expireTimeRaw = sheetRow.cell(9);
        String remark = sheetRow.cell(10);

        if (tenantName.isEmpty()) {
            reasons.add(msg("system.tenant.import.err.name.required"));
        }
        if (tenantCode.isEmpty()) {
            reasons.add(msg("system.tenant.import.err.code.required"));
        } else if (!TENANT_CODE_PATTERN.matcher(tenantCode).matches()) {
            reasons.add(msg("system.tenant.import.err.code.format"));
        }
        if (!email.isEmpty() && !EMAIL_PATTERN.matcher(email).matches()) {
            reasons.add(msg("system.tenant.import.err.email.invalid"));
        }
        // 状态留空默认「正常」
        Integer status = 1;
        if (!statusRaw.isEmpty()) {
            status = ExcelSupport.normalizeTenantStatus(statusRaw);
            if (status == null) {
                reasons.add(msg("system.tenant.import.err.status.invalid"));
            }
        }
        // 到期时间留空表示长期有效
        LocalDate expireTime = parseExpireTime(expireTimeRaw);
        if (expireTime == null && !expireTimeRaw.isEmpty()) {
            reasons.add(msg("system.tenant.import.err.expiretime.invalid"));
        }
        return new ImportRow(sheetRow.rowNumber(), tenantName, tenantCode, contactName, contactPhone,
                email, logo, address, businessLicense, status, expireTime, remark, reasons);
    }

    /**
     * 把导入行写进商户实体（新建时用）。
     */
    private void applyImportRow(SysmTenant tenant, ImportRow row) {
        tenant.setTenantName(row.tenantName());
        tenant.setTenantCode(row.tenantCode());
        tenant.setContactName(emptyToNull(row.contactName()));
        tenant.setContactPhone(emptyToNull(row.contactPhone()));
        tenant.setEmail(emptyToNull(row.email()));
        tenant.setLogo(emptyToNull(row.logo()));
        tenant.setAddress(emptyToNull(row.address()));
        tenant.setBusinessLicense(emptyToNull(row.businessLicense()));
        tenant.setStatus(row.status());
        tenant.setExpireTime(toExpireDate(row.expireTime()));
        tenant.setRemark(emptyToNull(row.remark()));
    }

    /**
     * 清理该商户下的所有数据。
     *
     * <p>顺序是按外键约束排的：
     * <ol>
     *   <li>关联表先删 —— 否则外键会拦下来</li>
     *   <li>自引用外键先置空 —— {@code user.leader_id} 指向自己表里的行，不置空删不掉</li>
     *   <li>{@code post} 外键指向 {@code dept} / {@code position}，{@code user} 外键指向
     *       {@code dept} —— 都必须先于 dept / position 删</li>
     * </ol>
     *
     * <p>这些表在实体里没有 {@code tenantId} 字段（只有 user 有），所以条件用原始列名写。
     */
    private void deleteTenantData(Long tenantId) {
        // 鉴权快照 —— 不是外键关系，单独清
        snapshotService.deleteByTenant(tenantId);
        // 关联表
        userPostMapper.delete(new QueryWrapper<SysmUserPost>().eq("tenant_id", tenantId));
        postRoleMapper.delete(new QueryWrapper<SysmPostRole>().eq("tenant_id", tenantId));
        userExtraRoleMapper.delete(new QueryWrapper<SysmUserExtraRole>().eq("tenant_id", tenantId));
        rolePermMapper.delete(new QueryWrapper<SysmRolePerm>().eq("tenant_id", tenantId));
        // 自引用外键先置空
        userMapper.update(null, new UpdateWrapper<SysmUser>()
                .eq("tenant_id", tenantId)
                .set("leader_id", null));
        // 主表
        userMapper.delete(new QueryWrapper<SysmUser>().eq("tenant_id", tenantId));
        postMapper.delete(new QueryWrapper<SysmPost>().eq("tenant_id", tenantId));
        positionMapper.delete(new QueryWrapper<SysmPosition>().eq("tenant_id", tenantId));
        roleMapper.delete(new QueryWrapper<SysmRole>().eq("tenant_id", tenantId));
        permissionMapper.delete(new QueryWrapper<SysmPermission>().eq("tenant_id", tenantId));
        deptMapper.delete(new QueryWrapper<SysmDept>().eq("tenant_id", tenantId));
        oauthClientMapper.delete(new QueryWrapper<SysOAuthClient>().eq("tenant_id", tenantId));
    }

    /**
     * 解析「到期时间」列。
     *
     * <p>文档约定的格式是 {@code yyyy-MM-dd}，但用户在 Excel 里填的可能是
     * {@code 2027/12/31}，也可能这格被 Excel 存成了日期类型、读出来带个时间部分
     * （{@code 2027-12-31 00:00:00}）。这里都归一化成同一个日期，
     * 只有完全认不出来才算行级错误。
     *
     * @return 认不出来时返回 {@code null}
     */
    private LocalDate parseExpireTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim().replace('/', '-');
        // 去掉时间部分
        int cut = text.indexOf(' ');
        if (cut < 0) {
            cut = text.indexOf('T');
        }
        if (cut > 0) {
            text = text.substring(0, cut);
        }
        try {
            return LocalDate.parse(text, EXPIRE_DATE_FORMATTER);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * 商户档案是平台侧的东西 —— 只有平台租户能增删改。
     *
     * <p>{@code tenant} 表本身没有 {@code tenant_id} 列，租户拦截器管不到它：
     * 不手工挡一下的话，租户 B 的管理员只要拿着 {@code tenant:api:update} 就能改
     * 租户 A 的商户档案；删除更糟 —— 商户行会被删掉，它下面的数据却因为
     * 拦截器按 {@code tenant_id} 过滤而一行没删，留下半截状态。
     *
     * <p>查询（列表）不受此限制，仍然只由 {@code @PreAuthorize} 把关。
     */
    private void requirePlatformTenant() {
        Long currentTenantId = UserUtils.currentTenantId();
        SystemErrors.require(TenantSupport.PLATFORM_TENANT_ID.equals(currentTenantId),
                "TENANT-403", "system.tenant.manage.forbidden");
    }

    /**
     * 表头不对时的提示 —— 文案里带上「应该是什么样」的列名。
     */
    private String headerErrorMessage() {
        String expected = ExcelSupport.TENANTS.headerHint();
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage("system.tenant.import.header.invalid",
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

    /**
     * 字段长度上限校验 —— 列宽超限时 MySQL 严格模式会直接报错（500），
     * 这里提前拦下来，让调用方拿到和文档一致的业务错误码。
     */
    private void requireLengths(String tenantName, String tenantCode, String contactName, String contactPhone,
                                String email, String logo, String address, String businessLicense, String remark) {
        SystemErrors.requireMaxLength(tenantName, 100, "TENANT-400", "validation.tenantname.size");
        SystemErrors.requireMaxLength(tenantCode, 50, "TENANT-400", "validation.tenantcode.size");
        SystemErrors.requireMaxLength(contactName, 50, "TENANT-400", "validation.tenantcontactname.size");
        SystemErrors.requireMaxLength(contactPhone, 50, "TENANT-400", "validation.tenantcontactphone.size");
        SystemErrors.requireMaxLength(email, 100, "TENANT-400", "validation.tenantemail.size");
        SystemErrors.requireMaxLength(logo, 255, "TENANT-400", "validation.tenantlogo.size");
        SystemErrors.requireMaxLength(address, 255, "TENANT-400", "validation.tenantaddress.size");
        SystemErrors.requireMaxLength(businessLicense, 255, "TENANT-400", "validation.tenantbusinesslicense.size");
        SystemErrors.requireMaxLength(remark, 500, "TENANT-400", "validation.remark.size");
    }

    /**
     * 统计同编码的商户数，{@code excludeId} 非空时排除自身（更新场景）
     */
    private long countByCode(String tenantCode, Long excludeId) {
        LambdaQueryWrapper<SysmTenant> wrapper = new LambdaQueryWrapper<SysmTenant>()
                .eq(SysmTenant::getTenantCode, tenantCode);
        if (excludeId != null) {
            wrapper.ne(SysmTenant::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    /**
     * 打创建时间 / 操作人
     */
    private void stampCreate(SysmTenant tenant) {
        Date now = new Date();
        Long operator = UserUtils.currentUserId();
        tenant.setCreateTime(now);
        tenant.setUpdateTime(now);
        tenant.setCreateBy(operator);
        tenant.setUpdateBy(operator);
    }

    /**
     * 打更新时间 / 操作人
     */
    private void stampUpdate(SysmTenant tenant) {
        tenant.setUpdateTime(new Date());
        tenant.setUpdateBy(UserUtils.currentUserId());
    }

    private SysmTenantResponse toResponse(SysmTenant tenant) {
        SysmTenantResponse response = new SysmTenantResponse();
        BeanUtils.copyProperties(tenant, response);
        // 实体里是 Date，响应里是 LocalDate —— copyProperties 类型对不上会跳过，这里补上
        response.setExpireTime(toExpireLocalDate(tenant.getExpireTime()));
        return response;
    }

    /**
     * {@code yyyy-MM-dd} → 落库用的 {@link Date}（UTC 零点）
     */
    private Date toExpireDate(LocalDate date) {
        return date == null ? null : Date.from(date.atStartOfDay(EXPIRE_ZONE).toInstant());
    }

    /**
     * 落库用的 {@link Date} → {@code yyyy-MM-dd}
     */
    private LocalDate toExpireLocalDate(Date date) {
        return date == null ? null : date.toInstant().atZone(EXPIRE_ZONE).toLocalDate();
    }

    /**
     * 到期时间的导出文案 —— 长期有效留空
     */
    private String expireDateText(Date expireTime) {
        LocalDate date = toExpireLocalDate(expireTime);
        return date == null ? "" : date.format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    /**
     * 邮箱格式校验 —— 空值放行（邮箱是可选的）
     */
    private boolean isValidEmail(String email) {
        return email == null || email.isBlank() || EMAIL_PATTERN.matcher(email.trim()).matches();
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    /**
     * 导入文件里的一行。
     *
     * @param reasons 字段级错误；非空表示这一行不合格
     */
    private record ImportRow(int rowNumber, String tenantName, String tenantCode, String contactName,
                             String contactPhone, String email, String logo, String address,
                             String businessLicense, Integer status, LocalDate expireTime, String remark,
                             List<String> reasons) {
    }
}
