package com.tflow.app.sys.server.service;

import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.sys.server.dto.SysmTenantCreateRequest;
import com.tflow.app.sys.server.dto.SysmTenantUpdateRequest;
import com.tflow.app.sys.server.entity.SysmTenant;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmTenantCreateResponse;
import com.tflow.app.sys.server.response.SysmTenantResponse;
import com.tflow.function.common.struct.PageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 商户（租户）管理 —— docs/API.md §16.10。
 *
 * <p>商户是多租户体系里最外层的隔离单位，本服务只管商户档案本身；
 * 租户内的部门 / 职务 / 用户 / 角色等数据由各业务接口按 {@code tenantId} 自行过滤。
 */
public interface SysmTenantService extends IService<SysmTenant> {

    /**
     * 根据租户编码查询租户
     * @param tenantCode 租户编码
     * @return 租户
     */
    SysmTenant getByCode(String tenantCode);

    /**
     * 分页查询商户
     */
    PageResponse<SysmTenantResponse> listTenants(String tenantName, String tenantCode, Integer status,
                                                  int page, int size);

    /**
     * 查询全部商户（扁平数组、不分页）—— docs/API.md §16.10.2。
     *
     * <p>顶栏「当前商户」切换下拉用。<b>只有平台租户（tenant_id = 1）能调</b> ——
     * 商户档案本身就是平台侧的东西，普通租户没有切换的余地。
     */
    List<SysmTenantResponse> listAllTenants();

    /**
     * 创建商户，响应里一次性带回自动创建的管理员账号与初始密码。
     */
    SysmTenantCreateResponse createTenant(SysmTenantCreateRequest request);

    /**
     * 更新商户（只更新传了的字段）
     */
    SysmTenantResponse updateTenant(Long id, SysmTenantUpdateRequest request);

    /**
     * 删除商户，并连带清理该商户下的部门 / 职务 / 用户 / 角色等数据
     */
    SysmTenantResponse deleteTenant(Long id);

    /**
     * 导出商户为 xlsx（导出列与导入模板一致）
     */
    byte[] exportTenants();

    /**
     * 导入模板的字节内容（1 行表头、无示例数据）
     */
    byte[] getTenantImportTemplate();

    /**
     * 批量导入商户
     */
    SysmImportResult importTenants(MultipartFile file, boolean overwriteExisting);
}
