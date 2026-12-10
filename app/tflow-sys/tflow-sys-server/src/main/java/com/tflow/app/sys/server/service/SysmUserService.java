package com.tflow.app.sys.server.service;

import com.tflow.app.sys.api.dto.CandidateSelector;
import com.tflow.app.sys.api.dto.UserCodes;
import com.tflow.app.sys.api.dto.UserInfo;
import com.tflow.app.sys.api.dto.UserSummary;
import com.tflow.app.sys.server.dto.CurrentUserPasswordRequest;
import com.tflow.app.sys.server.dto.CurrentUserUpdateRequest;
import com.tflow.app.sys.server.dto.SysmUserCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserUpdateRequest;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmUserCreateResponse;
import com.tflow.app.sys.server.response.SysmUserPasswordResponse;
import com.tflow.app.sys.server.response.SysmUserResponse;
import com.tflow.app.sys.server.response.SysmUserSimpleResponse;
import com.tflow.function.common.struct.PageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 新版「系统管理」用户服务 —— docs/API.md §16.3。
 */
public interface SysmUserService {

    /**
     * 分页查询用户
     *
     * @param deptId     按部门过滤时含该部门的下级部门
     * @param postId 按岗位过滤，只看在职（status = 1）的任职
     */
    PageResponse<SysmUserResponse> listUsers(String username, String displayName, String email,
                                             Integer status, Long deptId, Long leaderId,
                                             Long postId, int page, int size);

    /**
     * 查询全部用户（原始字段，扁平数组，不分页）
     */
    List<SysmUserSimpleResponse> listAllUsers();

    SysmUserResponse getUser(Long id);

    /**
     * 创建用户，响应里一次性带回服务端生成的初始密码明文。
     */
    SysmUserCreateResponse createUser(SysmUserCreateRequest request);

    SysmUserResponse updateUser(Long id, SysmUserUpdateRequest request);

    SysmUserResponse deleteUser(Long id);

    /**
     * 重置用户密码 —— docs/API.md §16.3.7。
     *
     * <p>服务端生成 16 位随机密码，落库哈希后明文邮件发给用户本人，
     * 同时把新密码放进响应，供前端一次性展示。
     *
     * @throws com.tflow.web.exception.BizException 用户不存在（USER-404）/ 没有邮箱（USER-400）
     */
    SysmUserPasswordResponse resetPassword(Long id);

    /**
     * 按主键取用户实体 —— 内部接口（{@code /internal/user/id/{id}}）用，
     * 需要 {@code password} 等非展示字段。
     *
     * @return 查不到时返回 {@code null}
     */
    UserInfo getUserById(Long id);

    /**
     * 按用户名 / 姓名搜索在职用户 —— 内部接口（{@code /internal/user/search}）用，
     * BPM 的流程授权选人靠它。
     *
     * @param keyword 用户名或姓名片段，为空时按 id 升序取前 {@code limit} 条
     * @param limit   最多返回多少条，超过 50 按 50 处理
     */
    List<UserSummary> searchUsers(String keyword, int limit);

    /**
     * 更新当前用户自己的资料 —— docs/API.md §1.12。
     *
     * <p>「不传表示不修改」的合并在这里做（请求体里没传的字段沿用库里的现值），
     * 合并完再校验 + 落库：
     * <ul>
     *   <li>姓名去掉首尾空格后不能为空 → {@code PROFILE-400}</li>
     *   <li>邮箱要符合邮箱格式 → {@code PROFILE-400}</li>
     *   <li>手机号显式传 {@code null} 表示清空，非空时要是 11 位、以 {@code 1} 开头 → {@code PROFILE-400}</li>
     * </ul>
     *
     * @param userId  当前登录用户 id
     * @param request 请求体（未传的字段表示不修改）
     * @return 更新后的用户实体
     */
    SysmUser updateOwnProfile(Long userId, CurrentUserUpdateRequest request);

    /**
     * 修改当前用户自己的密码 —— docs/API.md §1.13。
     *
     * <p>原密码不正确 → {@code PWD-401}；新密码不足 6 位或与原密码相同 → {@code PWD-400}。
     * 改密成功后新口令立即生效（库里只存哈希，明文不落库）。
     *
     * @param userId  当前登录用户 id
     * @param request 原密码 / 新密码
     */
    void changeOwnPassword(Long userId, CurrentUserPasswordRequest request);

    /**
     * 按登录用户名取用户 —— 老版登录账号（{@code sys_user.username}）到
     * 新版人事表（{@code user.username}）的映射入口，用于计算当前用户的菜单。
     *
     * @return 查不到时返回 {@code null}
     */
    UserInfo getUserByUsername(Long tenantId, String username);

    /**
     * 取用户的职务 / 角色编码 —— 登录时放进 JWT。
     *
     * <p>业务侧（BPM）按这些编码圈候选人：
     * <ul>
     *   <li>在职职务的编码</li>
     *   <li>职务带来的角色编码</li>
     *   <li>直接授予（未过期）的角色编码</li>
     * </ul>
     */
    UserCodes getUserCodes(Long tenantId, Long userId);

    /**
     * 候选条件 → 具体的人（登录名，去重）。
     *
     * <p>流程任务创建时用：候选池解析出来只有一个人就直接指派，一个人都没有就把该节点跳过。
     * 组织范围的判断口径与「待认领」列表一致 —— 候选带的组织 id 命中这个人的
     * 部门 / 顶级部门 / 公司三者之一即算匹配。
     *
     * @return 匹配到的登录名；没有匹配时返回空列表
     */
    List<String> resolveCandidates(List<CandidateSelector> selectors);

    /**
     * 导出全部用户为 xlsx —— docs/API.md §16.3.8。
     *
     * <p>导出列与导入模板完全一致（{@code Sheet: Users}），
     * 所以导出的文件改完可以直接再导回来。
     *
     * @return xlsx 字节流
     */
    byte[] exportUsers();

    /**
     * 用户导入模板（只有 1 行表头、无示例数据）—— docs/API.md §16.3.9。
     *
     * @return xlsx 字节流
     */
    byte[] getUserImportTemplate();

    /**
     * 批量导入用户 —— docs/API.md §16.3.10。
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库。行级错误（表头不符、必填项缺失、
     * 邮箱格式错误、所属部门 / 岗位编码不存在、上级用户不存在、文件内用户名重复等）
     * 不会导致整批回滚，而是累积到结果里的 {@code failed[]}。
     *
     * <p>「岗位编码」列可以填多个岗位编码（逗号分隔）—— 填了就按文件绑定岗位
     * （文件里没有的旧岗位标为离任，保留任职历史），留空表示不修改现有岗位。
     *
     * <p>新建的用户和 {@link #createUser} 一样：服务端生成随机初始密码，
     * 落库只存哈希，明文邮件发给用户本人。
     *
     * @param file              上传的 .xlsx 文件
     * @param overwriteExisting 用户名已存在时是否覆盖更新；{@code false} = 跳过
     */
    SysmImportResult importUsers(MultipartFile file, boolean overwriteExisting);
}
