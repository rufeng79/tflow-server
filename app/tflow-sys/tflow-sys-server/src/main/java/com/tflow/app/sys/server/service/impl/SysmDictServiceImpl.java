package com.tflow.app.sys.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.dto.SysmDictItemCreateRequest;
import com.tflow.app.sys.server.dto.SysmDictItemUpdateRequest;
import com.tflow.app.sys.server.dto.SysmDictTypeCreateRequest;
import com.tflow.app.sys.server.dto.SysmDictTypeUpdateRequest;
import com.tflow.app.sys.server.entity.SysmDictItem;
import com.tflow.app.sys.server.entity.SysmDictType;
import com.tflow.app.sys.server.mapper.SysmDictItemMapper;
import com.tflow.app.sys.server.mapper.SysmDictTypeMapper;
import com.tflow.app.sys.server.response.SysmDictItemResponse;
import com.tflow.app.sys.server.response.SysmDictOptionResponse;
import com.tflow.app.sys.server.response.SysmDictTypeResponse;
import com.tflow.app.sys.server.service.SysmDictService;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.function.common.struct.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 数据字典服务实现。
 *
 * <p>字典按租户隔离，租户过滤与 tenant_id 填充都由拦截器 / MetaObjectHandler 完成，
 * 这里只做业务校验。
 */
@Service
@RequiredArgsConstructor
public class SysmDictServiceImpl extends ServiceImpl<SysmDictTypeMapper, SysmDictType>
        implements SysmDictService {

    /** 合法的启用状态：1 启用 / 0 停用 */
    private static final Set<Integer> VALID_STATUS = Set.of(0, 1);

    /** 字典编码：小写字母开头，只允许小写字母 / 数字 / 下划线 */
    private static final Pattern DICT_CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{0,63}$");

    private final SysmDictItemMapper itemMapper;

    @Override
    public PageResponse<SysmDictTypeResponse> listTypes(String dictCode, String dictName, Integer status,
                                                        int page, int size) {
        LambdaQueryWrapper<SysmDictType> wrapper = new LambdaQueryWrapper<>();
        if (dictCode != null && !dictCode.isBlank()) {
            wrapper.like(SysmDictType::getDictCode, dictCode.trim());
        }
        if (dictName != null && !dictName.isBlank()) {
            wrapper.like(SysmDictType::getDictName, dictName.trim());
        }
        if (status != null) {
            wrapper.eq(SysmDictType::getStatus, status);
        }
        wrapper.orderByAsc(SysmDictType::getId);

        Page<SysmDictType> pageResult = baseMapper.selectPage(new Page<>(page, size), wrapper);
        List<SysmDictTypeResponse> list = pageResult.getRecords().stream().map(this::toTypeResponse).toList();
        fillItemCount(list);
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(),
                pageResult.getTotal());
    }

    @Override
    @Transactional
    public SysmDictTypeResponse createType(SysmDictTypeCreateRequest request) {
        String dictCode = request.getDictCode() == null ? null : request.getDictCode().trim();
        SystemErrors.requireText(dictCode, "DICT-400", "system.dict.code.required");
        SystemErrors.require(DICT_CODE_PATTERN.matcher(dictCode).matches(), "DICT-400", "system.dict.code.invalid");
        SystemErrors.requireText(request.getDictName(), "DICT-400", "system.dict.name.required");
        SystemErrors.requireMaxLength(request.getDictName(), 100, "DICT-400", "validation.dictname.size");
        SystemErrors.requireMaxLength(request.getRemark(), 500, "DICT-400", "validation.dictremark.size");
        SystemErrors.require(countByCode(dictCode, null) == 0, "DICT-409", "system.dict.code.exists");

        Integer status = normalizeStatus(request.getStatus());

        SysmDictType type = new SysmDictType();
        type.setDictCode(dictCode);
        type.setDictName(request.getDictName().trim());
        type.setRemark(request.getRemark());
        type.setStatus(status);
        baseMapper.insert(type);
        return toTypeResponse(type);
    }

    @Override
    @Transactional
    public SysmDictTypeResponse updateType(Long id, SysmDictTypeUpdateRequest request) {
        SysmDictType type = getType(id);
        if (request.getDictName() != null) {
            SystemErrors.requireText(request.getDictName(), "DICT-400", "system.dict.name.required");
            SystemErrors.requireMaxLength(request.getDictName(), 100, "DICT-400", "validation.dictname.size");
            type.setDictName(request.getDictName().trim());
        }
        if (request.getRemark() != null) {
            SystemErrors.requireMaxLength(request.getRemark(), 500, "DICT-400", "validation.dictremark.size");
            type.setRemark(request.getRemark());
        }
        if (request.getStatus() != null) {
            type.setStatus(normalizeStatus(request.getStatus()));
        }
        baseMapper.updateById(type);
        SysmDictTypeResponse response = toTypeResponse(type);
        response.setItemCount((long) listItems(type.getDictCode()).size());
        return response;
    }

    @Override
    @Transactional
    public SysmDictTypeResponse deleteType(Long id) {
        SysmDictType type = getType(id);
        // 字典项跟着类型一起删 —— 留着也没人读得到，只会挡住同名编码重建
        itemMapper.delete(new LambdaQueryWrapper<SysmDictItem>().eq(SysmDictItem::getDictCode, type.getDictCode()));
        baseMapper.deleteById(id);
        return toTypeResponse(type);
    }

    @Override
    public List<SysmDictItemResponse> listItems(String dictCode) {
        return itemMapper.selectList(new LambdaQueryWrapper<SysmDictItem>()
                        .eq(SysmDictItem::getDictCode, dictCode)
                        .orderByAsc(SysmDictItem::getSort)
                        .orderByAsc(SysmDictItem::getId))
                .stream()
                .map(this::toItemResponse)
                .toList();
    }

    @Override
    @Transactional
    public SysmDictItemResponse createItem(SysmDictItemCreateRequest request) {
        SystemErrors.requireText(request.getDictCode(), "DICT-400", "system.dict.code.required");
        String dictCode = request.getDictCode().trim();
        requireTypeExists(dictCode);
        SystemErrors.requireText(request.getItemLabel(), "DICT-400", "system.dict.item.label.required");
        SystemErrors.requireText(request.getItemValue(), "DICT-400", "system.dict.item.value.required");
        SystemErrors.requireMaxLength(request.getItemLabel(), 100, "DICT-400", "validation.dictitemlabel.size");
        SystemErrors.requireMaxLength(request.getItemValue(), 100, "DICT-400", "validation.dictitemvalue.size");
        SystemErrors.requireMaxLength(request.getRemark(), 500, "DICT-400", "validation.dictremark.size");
        String itemValue = request.getItemValue().trim();
        SystemErrors.require(countByValue(dictCode, itemValue, null) == 0, "DICT-409", "system.dict.item.value.exists");

        SysmDictItem item = new SysmDictItem();
        item.setDictCode(dictCode);
        item.setItemLabel(request.getItemLabel().trim());
        item.setItemValue(itemValue);
        item.setSort(request.getSort() == null ? 0 : request.getSort());
        item.setStatus(normalizeStatus(request.getStatus()));
        item.setRemark(request.getRemark());
        itemMapper.insert(item);
        return toItemResponse(item);
    }

    @Override
    @Transactional
    public SysmDictItemResponse updateItem(Long id, SysmDictItemUpdateRequest request) {
        SysmDictItem item = getItem(id);
        if (request.getItemLabel() != null) {
            SystemErrors.requireText(request.getItemLabel(), "DICT-400", "system.dict.item.label.required");
            SystemErrors.requireMaxLength(request.getItemLabel(), 100, "DICT-400", "validation.dictitemlabel.size");
            item.setItemLabel(request.getItemLabel().trim());
        }
        if (request.getItemValue() != null) {
            SystemErrors.requireText(request.getItemValue(), "DICT-400", "system.dict.item.value.required");
            SystemErrors.requireMaxLength(request.getItemValue(), 100, "DICT-400", "validation.dictitemvalue.size");
            String itemValue = request.getItemValue().trim();
            SystemErrors.require(countByValue(item.getDictCode(), itemValue, id) == 0,
                    "DICT-409", "system.dict.item.value.exists");
            item.setItemValue(itemValue);
        }
        if (request.getSort() != null) {
            item.setSort(request.getSort());
        }
        if (request.getStatus() != null) {
            item.setStatus(normalizeStatus(request.getStatus()));
        }
        if (request.getRemark() != null) {
            SystemErrors.requireMaxLength(request.getRemark(), 500, "DICT-400", "validation.dictremark.size");
            item.setRemark(request.getRemark());
        }
        itemMapper.updateById(item);
        return toItemResponse(item);
    }

    @Override
    @Transactional
    public SysmDictItemResponse deleteItem(Long id) {
        SysmDictItem item = getItem(id);
        itemMapper.deleteById(id);
        return toItemResponse(item);
    }

    @Override
    public List<SysmDictOptionResponse> listOptions(String dictCode) {
        if (dictCode == null || dictCode.isBlank()) {
            return List.of();
        }
        // 字典本身停用 → 整组选项都不给，避免「类型停用了但下拉还有值」
        LambdaQueryWrapper<SysmDictType> typeQuery = new LambdaQueryWrapper<SysmDictType>()
                .eq(SysmDictType::getDictCode, dictCode.trim())
                .eq(SysmDictType::getStatus, 1);
        if (baseMapper.selectCount(typeQuery) == 0) {
            return List.of();
        }
        List<SysmDictItem> items = itemMapper.selectList(new LambdaQueryWrapper<SysmDictItem>()
                .eq(SysmDictItem::getDictCode, dictCode.trim())
                .eq(SysmDictItem::getStatus, 1)
                .orderByAsc(SysmDictItem::getSort)
                .orderByAsc(SysmDictItem::getId));
        List<SysmDictOptionResponse> options = new ArrayList<>(items.size());
        for (SysmDictItem item : items) {
            options.add(new SysmDictOptionResponse(item.getItemLabel(), item.getItemValue()));
        }
        return options;
    }

    // ==================== 私有方法 ====================

    private SysmDictType getType(Long id) {
        SysmDictType type = baseMapper.selectById(id);
        SystemErrors.require(type != null, "DICT-404", "system.dict.notfound");
        return type;
    }

    private SysmDictItem getItem(Long id) {
        SysmDictItem item = itemMapper.selectById(id);
        SystemErrors.require(item != null, "DICT-404", "system.dict.item.notfound");
        return item;
    }

    private void requireTypeExists(String dictCode) {
        SystemErrors.require(countByCode(dictCode, null) > 0, "DICT-404", "system.dict.notfound");
    }

    private long countByCode(String dictCode, Long excludeId) {
        LambdaQueryWrapper<SysmDictType> wrapper = new LambdaQueryWrapper<SysmDictType>()
                .eq(SysmDictType::getDictCode, dictCode);
        if (excludeId != null) {
            wrapper.ne(SysmDictType::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    private long countByValue(String dictCode, String itemValue, Long excludeId) {
        LambdaQueryWrapper<SysmDictItem> wrapper = new LambdaQueryWrapper<SysmDictItem>()
                .eq(SysmDictItem::getDictCode, dictCode)
                .eq(SysmDictItem::getItemValue, itemValue);
        if (excludeId != null) {
            wrapper.ne(SysmDictItem::getId, excludeId);
        }
        return itemMapper.selectCount(wrapper);
    }

    private Integer normalizeStatus(Integer status) {
        if (status == null) {
            return 1;
        }
        SystemErrors.require(VALID_STATUS.contains(status), "DICT-400", "system.dict.status.invalid");
        return status;
    }

    /**
     * 字典项数量：一次查出这一页所有字典的项，内存里分组 —— 避免逐行 count
     */
    private void fillItemCount(List<SysmDictTypeResponse> list) {
        if (list.isEmpty()) {
            return;
        }
        List<String> codes = list.stream().map(SysmDictTypeResponse::getDictCode).toList();
        List<SysmDictItem> items = itemMapper.selectList(new LambdaQueryWrapper<SysmDictItem>()
                .select(SysmDictItem::getDictCode)
                .in(SysmDictItem::getDictCode, codes));
        Map<String, Long> counts = new HashMap<>();
        for (SysmDictItem item : items) {
            counts.merge(item.getDictCode(), 1L, Long::sum);
        }
        for (SysmDictTypeResponse response : list) {
            response.setItemCount(counts.getOrDefault(response.getDictCode(), 0L));
        }
    }

    private SysmDictTypeResponse toTypeResponse(SysmDictType type) {
        SysmDictTypeResponse response = new SysmDictTypeResponse();
        response.setId(type.getId());
        response.setDictCode(type.getDictCode());
        response.setDictName(type.getDictName());
        response.setRemark(type.getRemark());
        response.setStatus(type.getStatus());
        response.setCreateTime(type.getCreateTime());
        response.setUpdateTime(type.getUpdateTime());
        return response;
    }

    private SysmDictItemResponse toItemResponse(SysmDictItem item) {
        SysmDictItemResponse response = new SysmDictItemResponse();
        response.setId(item.getId());
        response.setDictCode(item.getDictCode());
        response.setItemLabel(item.getItemLabel());
        response.setItemValue(item.getItemValue());
        response.setSort(item.getSort());
        response.setStatus(item.getStatus());
        response.setRemark(item.getRemark());
        response.setCreateTime(item.getCreateTime());
        response.setUpdateTime(item.getUpdateTime());
        return response;
    }
}
