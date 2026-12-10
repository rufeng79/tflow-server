package com.tflow.app.sys.server.service.impl;

import com.alibaba.excel.exception.ExcelRuntimeException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.server.dto.SysmPositionCreateRequest;
import com.tflow.app.sys.server.dto.SysmPositionUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPosition;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.mapper.SysmPositionMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPositionLevelResponse;
import com.tflow.app.sys.server.response.SysmPositionResponse;
import com.tflow.app.sys.server.service.SysmPositionService;
import com.tflow.app.sys.server.support.ExcelSupport;
import com.tflow.app.sys.server.support.ImportCounter;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.zone.LocaleZoneContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 新版「系统管理」职务服务实现 —— docs/API.md §16.2。
 *
 * <p><b>职务是扁平字典</b>：只有名称 / 编码 / 描述，不挂部门、不分层级。
 * 「部门 + 职务」的组合落在岗位上（{@code post}），用户挂岗位。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SysmPositionServiceImpl extends ServiceImpl<SysmPositionMapper, SysmPosition> implements SysmPositionService {

    private final SysmPostMapper postMapper;
    private final MessageSource messageSource;

    /** 职务等级默认值 —— 不填时落在中间，与既有数据一致 */
    private static final int DEFAULT_POS_LEVEL = 100;

    /** 职务等级上限 —— 只做兜底，防止随手填个极大值把排序搞乱 */
    private static final int MAX_POS_LEVEL = 9999;

    @Override
    public PageResponse<SysmPositionResponse> listPositions(String posName, String posCode, int page, int size) {
        LambdaQueryWrapper<SysmPosition> wrapper = new LambdaQueryWrapper<>();
        if (posName != null && !posName.isBlank()) {
            wrapper.like(SysmPosition::getPosName, posName.trim());
        }
        if (posCode != null && !posCode.isBlank()) {
            wrapper.like(SysmPosition::getPosCode, posCode.trim());
        }
        // 展示按职务等级升序（数字越小等级越高），同级按 id 保证分页顺序稳定
        wrapper.orderByAsc(SysmPosition::getPosLevel).orderByAsc(SysmPosition::getId);

        Page<SysmPosition> pageResult = baseMapper.selectPage(new Page<>(page, size), wrapper);
        List<SysmPositionResponse> list = pageResult.getRecords().stream().map(this::toResponse).toList();
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(), pageResult.getTotal());
    }

    @Override
    public List<SysmPositionResponse> listAllPositions() {
        return baseMapper.selectList(new LambdaQueryWrapper<SysmPosition>()
                        .orderByAsc(SysmPosition::getPosLevel)
                        .orderByAsc(SysmPosition::getId))
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public List<SysmPositionLevelResponse> listPositionLevels() {
        // 按 pos_level 分组，名称取同级最大值 —— 与 SQL 的 MAX(pos_level_name) 等价，
        // 但职务是字典（量级很小），在内存里算能顺便处理「有等级但没名称」的情况
        Map<Integer, String> maxNameByLevel = new TreeMap<>();
        for (SysmPosition position : baseMapper.selectList(null)) {
            String name = position.getPosLevelName() == null ? "" : position.getPosLevelName().trim();
            maxNameByLevel.merge(levelOf(position), name,
                    (left, right) -> left.compareTo(right) >= 0 ? left : right);
        }
        List<SysmPositionLevelResponse> levels = new ArrayList<>(maxNameByLevel.size());
        maxNameByLevel.forEach((level, name) -> {
            SysmPositionLevelResponse item = new SysmPositionLevelResponse();
            item.setPosLevel(level);
            item.setPosLevelName(name.isEmpty() ? null : name);
            levels.add(item);
        });
        return levels;
    }

    @Override
    @Transactional
    public SysmPositionResponse createPosition(SysmPositionCreateRequest request) {
        SystemErrors.requireText(request.getPosName(), "POSITION-400", "system.position.name.coderequired");
        SystemErrors.requireText(request.getPosCode(), "POSITION-400", "system.position.name.coderequired");
        SystemErrors.requireMaxLength(request.getPosName(), 100, "POSITION-400", "validation.posname.size");
        SystemErrors.requireMaxLength(request.getPosCode(), 50, "POSITION-400", "validation.poscode.size");
        SystemErrors.requireMaxLength(request.getDescription(), 500, "POSITION-400", "validation.description500.size");
        SystemErrors.requireMaxLength(request.getPosLevelName(), 50, "POSITION-400", "validation.poslevelname.size");
        int posLevel = request.getPosLevel() == null ? DEFAULT_POS_LEVEL : request.getPosLevel();
        requireValidLevel(posLevel);
        SystemErrors.require(countByCode(request.getPosCode(), null) == 0, "POSITION-409", "system.position.code.exists");

        SysmPosition position = new SysmPosition();
        position.setPosName(request.getPosName().trim());
        position.setPosCode(request.getPosCode().trim());
        position.setPosLevel(posLevel);
        position.setPosLevelName(trimToNull(request.getPosLevelName()));
        position.setDescription(request.getDescription());
        baseMapper.insert(position);
        return toResponse(position);
    }

    @Override
    @Transactional
    public SysmPositionResponse updatePosition(Long id, SysmPositionUpdateRequest request) {
        SysmPosition position = baseMapper.selectById(id);
        SystemErrors.require(position != null, "POSITION-404", "system.position.notfound");

        if (request.getPosCode() != null) {
            SystemErrors.requireMaxLength(request.getPosCode(), 50, "POSITION-400", "validation.poscode.size");
            SystemErrors.require(countByCode(request.getPosCode(), id) == 0, "POSITION-409", "system.position.code.exists");
            position.setPosCode(request.getPosCode().trim());
        }
        SystemErrors.requireMaxLength(request.getPosName(), 100, "POSITION-400", "validation.posname.size");
        SystemErrors.requireMaxLength(request.getDescription(), 500, "POSITION-400", "validation.description500.size");
        SystemErrors.requireMaxLength(request.getPosLevelName(), 50, "POSITION-400", "validation.poslevelname.size");
        if (request.getPosName() != null) {
            position.setPosName(request.getPosName().trim());
        }
        if (request.getPosLevel() != null) {
            requireValidLevel(request.getPosLevel());
            position.setPosLevel(request.getPosLevel());
        }
        if (request.getPosLevelName() != null) {
            position.setPosLevelName(trimToNull(request.getPosLevelName()));
        }
        if (request.getDescription() != null) {
            position.setDescription(request.getDescription());
        }

        baseMapper.updateById(position);
        return toResponse(position);
    }

    @Override
    @Transactional
    public SysmPositionResponse deletePosition(Long id) {
        SysmPosition position = baseMapper.selectById(id);
        SystemErrors.require(position != null, "POSITION-404", "system.position.notfound");

        // 职务是字典，但已经有岗位引用它时不能删 —— 否则岗位就没有职务了
        boolean hasPost = postMapper.exists(new LambdaQueryWrapper<SysmPost>()
                .eq(SysmPost::getPositionId, id));
        SystemErrors.require(!hasPost, "POSITION-409", "system.position.has.post");

        baseMapper.deleteById(id);
        return toResponse(position);
    }

    @Override
    public SysmPosition getPositionById(Long id) {
        return id == null ? null : baseMapper.selectById(id);
    }

    @Override
    public Map<Long, String> getPositionNameMap() {
        Map<Long, String> nameMap = new HashMap<>();
        for (SysmPosition position : baseMapper.selectList(null)) {
            nameMap.put(position.getId(), position.getPosName());
        }
        return nameMap;
    }

    private long countByCode(String posCode, Long excludeId) {
        LambdaQueryWrapper<SysmPosition> wrapper = new LambdaQueryWrapper<SysmPosition>()
                .eq(SysmPosition::getPosCode, posCode.trim());
        if (excludeId != null) {
            wrapper.ne(SysmPosition::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    /**
     * 职务等级范围校验 —— 数字越小等级越高，0 ~ 9999 足够表达
     */
    private void requireValidLevel(int posLevel) {
        SystemErrors.require(posLevel >= 0 && posLevel <= MAX_POS_LEVEL,
                "POSITION-400", "system.position.level.range");
    }

    private SysmPositionResponse toResponse(SysmPosition position) {
        SysmPositionResponse response = new SysmPositionResponse();
        BeanUtils.copyProperties(position, response);
        return response;
    }

    // ─────────────────────────── 导出 / 导入（docs/API.md §16.2.6 ~ §16.2.8） ───────────────────────────

    @Override
    public byte[] exportPositions() {
        // 导出顺序与列表一致：按等级升序
        List<SysmPosition> positions = baseMapper.selectList(new LambdaQueryWrapper<SysmPosition>()
                .orderByAsc(SysmPosition::getPosLevel)
                .orderByAsc(SysmPosition::getId));

        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(ExcelSupport.POSITIONS.templateHeaders()));
        for (SysmPosition position : positions) {
            rows.add(List.of(
                    nullToEmpty(position.getPosName()),
                    nullToEmpty(position.getPosCode()),
                    Integer.valueOf(levelOf(position)),
                    nullToEmpty(position.getPosLevelName()),
                    nullToEmpty(position.getDescription())));
        }
        return ExcelSupport.POSITIONS.write(rows);
    }

    @Override
    public byte[] getPositionImportTemplate() {
        // 模板是 classpath 下的静态文件，直接读出来返回
        return ExcelSupport.POSITIONS.templateContent();
    }

    @Override
    @Transactional
    public SysmImportResult importPositions(MultipartFile file, boolean overwriteExisting) {
        SystemErrors.require(file != null && !file.isEmpty(),
                "POSITION-400", "system.position.import.file.required");
        String filename = file.getOriginalFilename();
        SystemErrors.require(filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"),
                "POSITION-400", "system.position.import.file.required");

        List<ExcelSupport.SheetRow> sheetRows;
        try (InputStream in = file.getInputStream()) {
            sheetRows = ExcelSupport.POSITIONS.read(in);
        } catch (IOException | ExcelRuntimeException e) {
            // EasyExcel 的异常都在 ExcelRuntimeException 下面，这里统一收口
            log.warn("解析职务导入文件失败: {}", filename, e);
            throw SystemErrors.of("POSITION-400", "system.position.import.file.invalid");
        }
        SystemErrors.require(!sheetRows.isEmpty(), "POSITION-400", "system.position.import.file.invalid");
        // 表头不对就没法继续解析（列对不上），整份拒绝
        if (!ExcelSupport.POSITIONS.isTemplateHeader(sheetRows.get(0))) {
            throw SystemErrors.of("POSITION-400", headerErrorMessage());
        }

        ImportCounter counter = new ImportCounter();
        List<ImportRow> rows = parseRows(sheetRows, counter);

        // 库里已有的职务：编码 → 职务
        List<SysmPosition> existingPositions = baseMapper.selectList(null);
        Map<String, SysmPosition> existingByCode = new LinkedHashMap<>();
        for (SysmPosition position : existingPositions) {
            existingByCode.putIfAbsent(position.getPosCode(), position);
        }

        for (ImportRow row : rows) {
            SysmPosition existing = existingByCode.get(row.posCode());
            if (existing == null) {
                SysmPosition position = new SysmPosition();
                position.setPosName(row.posName());
                position.setPosCode(row.posCode());
                position.setPosLevel(row.posLevel());
                position.setPosLevelName(emptyToNull(row.posLevelName()));
                position.setDescription(emptyToNull(row.description()));
                baseMapper.insert(position);
                existingByCode.put(row.posCode(), position);
                counter.imported();
                continue;
            }
            if (!overwriteExisting) {
                counter.skipped();
                continue;
            }
            baseMapper.update(null, new LambdaUpdateWrapper<SysmPosition>()
                    .eq(SysmPosition::getId, existing.getId())
                    .set(SysmPosition::getPosName, row.posName())
                    .set(SysmPosition::getPosLevel, row.posLevel())
                    .set(SysmPosition::getPosLevelName, emptyToNull(row.posLevelName()))
                    .set(SysmPosition::getDescription, emptyToNull(row.description())));
            counter.overwritten();
        }

        return counter.toResult();
    }

    /**
     * 逐行解析 + 字段级校验；整行空白跳过，字段有问题的行记进 {@code counter}。
     *
     * <p>文件内职务编码重复也算行级错误。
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
                counter.fail(sheetRow.rowNumber(), row.posCode(), row.reasons());
                continue;
            }
            Integer firstRow = firstRowByCode.putIfAbsent(row.posCode(), sheetRow.rowNumber());
            if (firstRow != null) {
                counter.fail(sheetRow.rowNumber(), row.posCode(),
                        // 行号传 String：传 Integer 会被 MessageFormat 加千分位（1000 -> 1,000）
                        msg("system.position.import.err.duplicate", String.valueOf(firstRow)));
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
        String posName = sheetRow.cell(0);
        String posCode = sheetRow.cell(1);
        Integer posLevel = parseLevel(sheetRow.cell(2));
        String posLevelName = sheetRow.cell(3);
        String description = sheetRow.cell(4);

        if (posName.isEmpty()) {
            reasons.add(msg("system.position.import.err.name.required"));
        }
        if (posCode.isEmpty()) {
            reasons.add(msg("system.position.import.err.code.required"));
        }
        if (posLevel == null) {
            reasons.add(msg("system.position.import.err.level.invalid"));
            // 这一行已经判为失败，占位默认值即可
            posLevel = DEFAULT_POS_LEVEL;
        }
        if (posLevelName.length() > 50) {
            reasons.add(msg("validation.poslevelname.size"));
        }
        return new ImportRow(sheetRow.rowNumber(), posName, posCode, posLevel, posLevelName,
                description, reasons);
    }

    /**
     * 解析「职务等级」列 —— 空值取默认等级；非整数或超范围返回 {@code null}（调用方记为行级错误）。
     *
     * <p>Excel 里的数字读出来可能是 {@code 3} 也可能是 {@code 3.0}，统一用 BigDecimal 判断。
     */
    private Integer parseLevel(String text) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            return DEFAULT_POS_LEVEL;
        }
        try {
            int level = new BigDecimal(value).intValueExact();
            return level >= 0 && level <= MAX_POS_LEVEL ? level : null;
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }

    /**
     * 表头不对时的提示 —— 文案里带上「应该是什么样」的列名。
     */
    private String headerErrorMessage() {
        String expected = ExcelSupport.POSITIONS.headerHint();
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage("system.position.import.header.invalid",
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
     * 取职务等级，历史数据为空时按默认等级算
     */
    private int levelOf(SysmPosition position) {
        return position.getPosLevel() == null ? DEFAULT_POS_LEVEL : position.getPosLevel();
    }

    private String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    /**
     * 去掉首尾空白，空串落库为 {@code null} —— 等级名称留空就是「没填」
     */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 导入文件里的一行。
     *
     * @param reasons 字段级错误；非空表示这一行不合格
     */
    private record ImportRow(int rowNumber, String posName, String posCode, int posLevel,
                             String posLevelName, String description, List<String> reasons) {
    }
}
