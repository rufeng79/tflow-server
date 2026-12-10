package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmPositionCreateRequest;
import com.tflow.app.sys.server.dto.SysmPositionUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPosition;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPositionLevelResponse;
import com.tflow.app.sys.server.response.SysmPositionResponse;
import com.tflow.function.common.struct.PageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 新版「系统管理」职务服务 —— docs/API.md §16.2。
 */
public interface SysmPositionService {

    /**
     * 分页查询职务（扁平字典，按 id 升序）
     */
    PageResponse<SysmPositionResponse> listPositions(String posName, String posCode, int page, int size);

    /**
     * 查询全部职务（扁平数组，不分页）
     */
    List<SysmPositionResponse> listAllPositions();

    /**
     * 查询所有职务等级 —— docs/API.md §16.2.9。
     *
     * <p>按 {@code posLevel} 分组，名称取同级最大值（等价于 {@code MAX(pos_level_name)}），
     * 按等级升序返回；设计器的「候选职级」用它做下拉。
     */
    List<SysmPositionLevelResponse> listPositionLevels();

    SysmPositionResponse createPosition(SysmPositionCreateRequest request);

    SysmPositionResponse updatePosition(Long id, SysmPositionUpdateRequest request);

    SysmPositionResponse deletePosition(Long id);

    /**
     * 按 id 取职务，不存在返回 {@code null}
     */
    SysmPosition getPositionById(Long id);

    /**
     * 职务 id → 职务名称
     */
    Map<Long, String> getPositionNameMap();

    /**
     * 导出全部职务为 xlsx —— docs/API.md §16.2.6。
     *
     * <p>导出列与导入模板完全一致（{@code Sheet: Positions}），
     * 所以导出的文件改完可以直接再导回来。
     *
     * @return xlsx 字节流
     */
    byte[] exportPositions();

    /**
     * 职务导入模板（只有 1 行表头、无示例数据）—— docs/API.md §16.2.7。
     *
     * @return xlsx 字节流
     */
    byte[] getPositionImportTemplate();

    /**
     * 批量导入职务 —— docs/API.md §16.2.8。
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库。行级错误（表头不符、必填项缺失、
     * 文件内职务编码重复等）不会导致整批回滚，而是累积到结果里的 {@code failed[]}。
     *
     * @param file              上传的 .xlsx 文件
     * @param overwriteExisting 职务编码已存在时是否覆盖更新；{@code false} = 跳过
     */
    SysmImportResult importPositions(MultipartFile file, boolean overwriteExisting);
}
