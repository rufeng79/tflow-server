package com.tflow.app.sys.server.service.impl;

import com.alibaba.excel.exception.ExcelRuntimeException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.sys.api.dto.DeptOrgPath;
import com.tflow.app.sys.api.dto.DeptTreeItem;
import com.tflow.app.sys.server.support.ExcelSupport;
import com.tflow.app.sys.server.support.ImportCounter;
import com.tflow.app.sys.server.support.PostRedundantRefresher;
import com.tflow.app.sys.server.support.SysmDeptCache;
import com.tflow.app.sys.server.support.SystemErrors;
import com.tflow.app.sys.server.dto.SysmDeptCreateRequest;
import com.tflow.app.sys.server.dto.SysmDeptUpdateRequest;
import com.tflow.app.sys.server.entity.SysmDept;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.mapper.SysmDeptMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.response.SysmDeptNode;
import com.tflow.app.sys.server.response.SysmDeptResponse;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.service.SysmDeptService;
import com.tflow.app.sys.server.support.UserRedundantRefresher;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 新版「系统管理」部门服务实现 —— docs/API.md §16.1。
 *
 * <p><b>parentId 归一化：</b>表结构里 {@code dept.parent_id} 允许为 NULL（历史遗留），
 * 而接口约定「0 表示顶级」。这里统一在写入时存 0、读出时把 NULL 也映射成 0，
 * 避免调用方拿到 null 还要自己判空。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class SysmDeptServiceImpl extends ServiceImpl<SysmDeptMapper, SysmDept> implements SysmDeptService {

    /**
     * 顶级部门在 {@code parent_id} 上的取值
     */
    public static final Long ROOT_PARENT_ID = 0L;

    /**
     * 部门编码格式：字母开头，只能含字母、数字、下划线，最长 50 位
     */
    private static final Pattern DEPT_CODE_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,49}$");

    /**
     * 机构类型：company 公司
     */
    private static final String DEPT_TYPE_COMPANY = "company";

    /**
     * 机构类型：subsidiary 子公司
     */
    private static final String DEPT_TYPE_SUBSIDIARY = "subsidiary";

    /**
     * 机构类型：dept 部门
     */
    private static final String DEPT_TYPE_DEPT = "dept";

    private final SysmPostMapper postMapper;
    private final MessageSource messageSource;
    private final UserRedundantRefresher redundantRefresher;
    private final PostRedundantRefresher postRedundantRefresher;
    private final SysmDeptCache deptCache;

    @Override
    public List<SysmDeptNode> getDeptTree() {
        List<SysmDept> depts = baseMapper.selectList(new LambdaQueryWrapper<SysmDept>()
                .orderByAsc(SysmDept::getSort)
                .orderByAsc(SysmDept::getId));

        Map<Long, SysmDeptNode> nodeMap = new LinkedHashMap<>();
        for (SysmDept dept : depts) {
            SysmDeptNode node = new SysmDeptNode();
            BeanUtils.copyProperties(dept, node);
            node.setParentId(normalizeParentId(dept.getParentId()));
            nodeMap.put(dept.getId(), node);
        }

        List<SysmDeptNode> roots = new ArrayList<>();
        for (SysmDeptNode node : nodeMap.values()) {
            SysmDeptNode parent = nodeMap.get(node.getParentId());
            if (parent == null) {
                // 顶级部门，或父部门已被删除（脏数据）—— 一并当顶级返回
                roots.add(node);
            } else {
                parent.getChildren().add(node);
            }
        }
        return roots;
    }

    @Override
    public List<DeptTreeItem> getDeptTreeItems() {
        return deptCache.list();
    }

    @Override
    @Transactional
    public SysmDeptResponse createDept(SysmDeptCreateRequest request) {
        SystemErrors.requireText(request.getDeptName(), "DEPT-400", "system.dept.name.coderequired");
        SystemErrors.requireText(request.getDeptCode(), "DEPT-400", "system.dept.name.coderequired");
        SystemErrors.requireMaxLength(request.getDeptName(), 100, "DEPT-400", "validation.deptname.size");
        SystemErrors.requireMaxLength(request.getDeptCode(), 50, "DEPT-400", "validation.deptcode.size");
        SystemErrors.requireMaxLength(request.getShortName(), 100, "DEPT-400", "validation.shortname.size");
        SystemErrors.requireMaxLength(request.getDeptType(), 20, "DEPT-400", "validation.depttype.size");
        SystemErrors.requireMaxLength(request.getPhone(), 50, "DEPT-400", "validation.deptphone.size");
        SystemErrors.requireMaxLength(request.getFax(), 50, "DEPT-400", "validation.deptphone.size");
        SystemErrors.requireMaxLength(request.getAddress(), 255, "DEPT-400", "validation.deptaddress.size");
        SystemErrors.requireMaxLength(request.getRemark(), 500, "DEPT-400", "validation.remark.size");

        SystemErrors.require(countByCode(request.getDeptCode(), null) == 0, "DEPT-409", "system.dept.code.exists");

        Long parentId = request.getParentId() == null ? ROOT_PARENT_ID : request.getParentId();
        // 层级规则：顶级只能是公司，子公司只能建在公司下面
        String deptType = resolveDeptType(parentId, request.getDeptType());

        SysmDept dept = new SysmDept();
        dept.setParentId(parentId);
        dept.setDeptName(request.getDeptName().trim());
        dept.setDeptCode(request.getDeptCode().trim());
        dept.setShortName(request.getShortName());
        dept.setDeptType(deptType);
        dept.setPhone(request.getPhone());
        dept.setFax(request.getFax());
        dept.setAddress(request.getAddress());
        dept.setRemark(request.getRemark());
        dept.setSort(request.getSort() == null ? 0 : request.getSort());
        baseMapper.insert(dept);
        deptCache.evictAfterCommit();
        return toResponse(dept);
    }

    @Override
    @Transactional
    public SysmDeptResponse updateDept(Long id, SysmDeptUpdateRequest request) {
        SysmDept dept = baseMapper.selectById(id);
        SystemErrors.require(dept != null, "DEPT-404", "system.dept.notfound");
        Long oldParentId = dept.getParentId();
        String oldDeptType = dept.getDeptType();

        if (request.getDeptCode() != null) {
            SystemErrors.requireMaxLength(request.getDeptCode(), 50, "DEPT-400", "validation.deptcode.size");
            SystemErrors.require(countByCode(request.getDeptCode(), id) == 0, "DEPT-409", "system.dept.code.exists");
        }
        SystemErrors.requireMaxLength(request.getDeptName(), 100, "DEPT-400", "validation.deptname.size");
        SystemErrors.requireMaxLength(request.getShortName(), 100, "DEPT-400", "validation.shortname.size");
        SystemErrors.requireMaxLength(request.getDeptType(), 20, "DEPT-400", "validation.depttype.size");
        SystemErrors.requireMaxLength(request.getPhone(), 50, "DEPT-400", "validation.deptphone.size");
        SystemErrors.requireMaxLength(request.getFax(), 50, "DEPT-400", "validation.deptphone.size");
        SystemErrors.requireMaxLength(request.getAddress(), 255, "DEPT-400", "validation.deptaddress.size");
        SystemErrors.requireMaxLength(request.getRemark(), 500, "DEPT-400", "validation.remark.size");

        if (request.getDeptName() != null) {
            dept.setDeptName(request.getDeptName().trim());
        }
        if (request.getDeptCode() != null) {
            dept.setDeptCode(request.getDeptCode().trim());
        }
        if (request.getShortName() != null) {
            dept.setShortName(request.getShortName());
        }
        if (request.getDeptType() != null) {
            dept.setDeptType(request.getDeptType());
        }
        if (request.getPhone() != null) {
            dept.setPhone(request.getPhone());
        }
        if (request.getFax() != null) {
            dept.setFax(request.getFax());
        }
        if (request.getAddress() != null) {
            dept.setAddress(request.getAddress());
        }
        if (request.getRemark() != null) {
            dept.setRemark(request.getRemark());
        }
        if (request.getSort() != null) {
            dept.setSort(request.getSort());
        }

        if (request.hasParentId()) {
            Long parentId = request.getParentId() == null ? ROOT_PARENT_ID : request.getParentId();
            if (!ROOT_PARENT_ID.equals(parentId)) {
                SystemErrors.require(baseMapper.selectById(parentId) != null, "DEPT-400", "system.dept.parent.notfound");
                // 挂到自己的子孙节点下会形成环
                SystemErrors.require(!getDeptAndDescendantIds(id).contains(parentId),
                        "DEPT-400", "system.dept.parent.invalid");
            }
            dept.setParentId(parentId);
        }

        // 改了上级或机构类型才校验层级规则 —— 其它字段的修改不受历史数据的层级问题影响
        if (request.hasParentId() || request.getDeptType() != null) {
            Long parentId = dept.getParentId() == null ? ROOT_PARENT_ID : dept.getParentId();
            String deptType = resolveDeptType(parentId, request.getDeptType() == null
                    ? dept.getDeptType() : request.getDeptType());
            dept.setDeptType(deptType);
            // 改成非公司的话，它下面的子公司就不合规了
            if (request.getDeptType() != null && !DEPT_TYPE_COMPANY.equals(deptType)) {
                requireNoSubsidiaryChild(id);
            }
        }

        baseMapper.updateById(dept);
        // 改了上级或机构类型 —— 子树里每个人的公司 / 子公司、每个岗位的公司 / 子公司 / 顶级部门都可能跟着变
        if (!Objects.equals(oldParentId, dept.getParentId())
                || !Objects.equals(oldDeptType, dept.getDeptType())) {
            redundantRefresher.refreshUsersUnderDept(id);
            postRedundantRefresher.refreshPostsUnderDept(id);
        }
        deptCache.evictAfterCommit();
        return toResponse(dept);
    }

    @Override
    @Transactional
    public SysmDeptResponse deleteDept(Long id) {
        SysmDept dept = baseMapper.selectById(id);
        SystemErrors.require(dept != null, "DEPT-404", "system.dept.notfound");

        boolean hasChild = baseMapper.exists(new LambdaQueryWrapper<SysmDept>()
                .eq(SysmDept::getParentId, id));
        SystemErrors.require(!hasChild, "DEPT-409", "system.dept.has.children");

        // 岗位挂在部门下，部门删了岗位就成了孤儿，所以先拦住。
        // 用户不再直接挂部门（部门由默认岗位决定），因此无需再单独校验用户。
        boolean hasPost = postMapper.exists(new LambdaQueryWrapper<SysmPost>()
                .eq(SysmPost::getDeptId, id));
        SystemErrors.require(!hasPost, "DEPT-409", "system.dept.has.post");

        baseMapper.deleteById(id);
        deptCache.evictAfterCommit();
        return toResponse(dept);
    }

    /**
     * 校验机构的层级规则，并返回归一化后的机构类型。
     *
     * <p>规则：
     * <ul>
     *   <li>机构类型只能是 company / subsidiary / dept</li>
     *   <li>顶级机构（没有上级）只能是公司</li>
     *   <li>子公司只能建在公司下面</li>
     * </ul>
     *
     * @param parentId 上级部门 id（{@code null} / 0 表示顶级）
     * @param deptType 请求里的机构类型；空的按「顶级=公司 / 其余=部门」补
     * @return 归一化后的机构类型
     */
    private String resolveDeptType(Long parentId, String deptType) {
        boolean top = parentId == null || ROOT_PARENT_ID.equals(parentId);
        SysmDept parent = null;
        if (!top) {
            parent = baseMapper.selectById(parentId);
            SystemErrors.require(parent != null, "DEPT-400", "system.dept.parent.notfound");
        }
        String type;
        if (deptType == null || deptType.isBlank()) {
            type = top ? DEPT_TYPE_COMPANY : DEPT_TYPE_DEPT;
        } else {
            type = deptType.trim();
        }
        SystemErrors.require(DEPT_TYPE_COMPANY.equals(type)
                        || DEPT_TYPE_SUBSIDIARY.equals(type)
                        || DEPT_TYPE_DEPT.equals(type),
                "DEPT-400", "system.dept.type.invalid");
        if (top) {
            // 顶级机构只能是公司
            SystemErrors.require(DEPT_TYPE_COMPANY.equals(type),
                    "DEPT-400", "system.dept.type.topmustbecompany");
        } else if (DEPT_TYPE_SUBSIDIARY.equals(type)) {
            // 子公司只能建在公司下面
            SystemErrors.require(DEPT_TYPE_COMPANY.equals(parent.getDeptType()),
                    "DEPT-400", "system.dept.type.subsidiaryparent");
        }
        return type;
    }

    /**
     * 机构改成非公司时，它下面的子公司就不合规了 —— 拒绝
     */
    private void requireNoSubsidiaryChild(Long deptId) {
        boolean hasSubsidiaryChild = baseMapper.exists(new LambdaQueryWrapper<SysmDept>()
                .eq(SysmDept::getParentId, deptId)
                .eq(SysmDept::getDeptType, DEPT_TYPE_SUBSIDIARY));
        SystemErrors.require(!hasSubsidiaryChild, "DEPT-409", "system.dept.type.hasSubsidiaryChild");
    }

    // ─────────────────────────── 导出 / 导入（docs/API.md §16.1.5 ~ §16.1.7） ───────────────────────────
    @Override
    public byte[] exportDepts() {
        List<SysmDept> depts = baseMapper.selectList(new LambdaQueryWrapper<SysmDept>()
                .orderByAsc(SysmDept::getSort)
                .orderByAsc(SysmDept::getId));

        Map<Long, String> codeById = new HashMap<>();
        for (SysmDept dept : depts) {
            codeById.put(dept.getId(), dept.getDeptCode());
        }

        List<List<Object>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(ExcelSupport.DEPTS.templateHeaders()));
        for (SysmDept dept : flattenByTree(depts)) {
            Long parentId = normalizeParentId(dept.getParentId());
            String parentCode = ROOT_PARENT_ID.equals(parentId) ? "" : codeById.getOrDefault(parentId, "");
            rows.add(List.of(
                    parentCode,
                    nullToEmpty(dept.getDeptName()),
                    nullToEmpty(dept.getDeptCode()),
                    nullToEmpty(dept.getShortName()),
                    ExcelSupport.deptTypeLabel(dept.getDeptType()),
                    nullToEmpty(dept.getPhone()),
                    nullToEmpty(dept.getFax()),
                    nullToEmpty(dept.getAddress()),
                    nullToEmpty(dept.getRemark()),
                    dept.getSort() == null ? 0 : dept.getSort()));
        }
        return ExcelSupport.DEPTS.write(rows);
    }

    @Override
    public byte[] getDeptImportTemplate() {
        // 模板是 classpath 下的静态文件，直接读出来返回
        return ExcelSupport.DEPTS.templateContent();
    }

    @Override
    @Transactional
    public SysmImportResult importDepts(MultipartFile file, boolean overwriteExisting) {
        SystemErrors.require(file != null && !file.isEmpty(), "DEPT-400", "system.dept.import.file.required");
        String filename = file.getOriginalFilename();
        SystemErrors.require(filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".xlsx"),
                "DEPT-400", "system.dept.import.file.required");

        List<ExcelSupport.SheetRow> sheetRows;
        try (InputStream in = file.getInputStream()) {
            sheetRows = ExcelSupport.DEPTS.read(in);
        } catch (IOException | ExcelRuntimeException e) {
            // EasyExcel 的异常都在 ExcelRuntimeException 下面（ExcelAnalysisException /
            // ExcelCommonException / ExcelDataConvertException 是它的兄弟类），这里统一收口
            log.warn("解析部门导入文件失败: {}", filename, e);
            throw SystemErrors.of("DEPT-400", "system.dept.import.file.invalid");
        }
        SystemErrors.require(!sheetRows.isEmpty(), "DEPT-400", "system.dept.import.file.invalid");
        // 表头不对就没法继续解析（列对不上），整份拒绝
        if (!ExcelSupport.DEPTS.isTemplateHeader(sheetRows.get(0))) {
            throw SystemErrors.of("DEPT-400", headerErrorMessage());
        }

        ImportCounter counter = new ImportCounter();
        // 字段级不合格的行（别人的上级可能指向它）
        Set<String> droppedCodes = new HashSet<>();
        List<ImportRow> rows = parseRows(sheetRows, counter, droppedCodes);

        // 库里已有的部门：编码 → 部门
        List<SysmDept> existingDepts = baseMapper.selectList(null);
        Map<String, SysmDept> existingByCode = new LinkedHashMap<>();
        for (SysmDept dept : existingDepts) {
            existingByCode.putIfAbsent(dept.getDeptCode(), dept);
        }

        // 先按「编码是否已存在」分流：已存在且不覆盖的整条跳过（不该再报行级错误，
        // 否则同一条既算 skipped 又出现在 failed 里）
        List<ImportRow> newRows = new ArrayList<>();
        List<ImportRow> overwriteRows = new ArrayList<>();
        for (ImportRow row : rows) {
            if (existingByCode.containsKey(row.deptCode())) {
                overwriteRows.add(row);
            } else {
                newRows.add(row);
            }
        }

        // 本批出现过的编码 —— 别人把它当上级时，要能说清楚「它为什么不行」
        Map<String, ImportRow> rowByCode = new LinkedHashMap<>();
        for (ImportRow row : rows) {
            rowByCode.putIfAbsent(row.deptCode(), row);
        }
        // 父链走得通的编码：上级为空 / 上级在库里 / 上级在本批且它也走得通
        Set<String> resolvable = resolvableCodes(rows, existingByCode);

        List<ImportRow> validNewRows = new ArrayList<>();
        for (ImportRow row : newRows) {
            if (!resolvable.contains(row.deptCode())) {
                counter.fail(row.rowNumber(), row.deptCode(),
                        unresolvedReason(row, rowByCode, existingByCode, droppedCodes));
                continue;
            }
            // 子公司只能建在公司下面
            if (!checkSubsidiaryParent(row, rowByCode, existingByCode)) {
                counter.fail(row.rowNumber(), row.deptCode(), msg("system.dept.type.subsidiaryparent"));
                continue;
            }
            validNewRows.add(row);
        }
        // 覆盖的行只在「真的要改上级」时才需要校验上级
        List<ImportRow> validOverwriteRows = new ArrayList<>();
        if (overwriteExisting) {
            for (ImportRow row : overwriteRows) {
                if (!resolvable.contains(row.deptCode())) {
                    counter.fail(row.rowNumber(), row.deptCode(),
                            unresolvedReason(row, rowByCode, existingByCode, droppedCodes));
                    continue;
                }
                if (!checkSubsidiaryParent(row, rowByCode, existingByCode)) {
                    counter.fail(row.rowNumber(), row.deptCode(), msg("system.dept.type.subsidiaryparent"));
                    continue;
                }
                validOverwriteRows.add(row);
            }
        }


        // ── 新建：先插父部门再插子部门（父部门可能写在子部门后面，甚至也在本批里）
        Map<String, Long> newIdByCode = new LinkedHashMap<>();
        // 当前的组织结构：部门 id → 上级部门 id，用来判「上级部门是自己的下级」
        Map<Long, Long> parentById = new HashMap<>();
        for (SysmDept dept : existingDepts) {
            parentById.put(dept.getId(), normalizeParentId(dept.getParentId()));
        }
        List<ImportRow> pending = new ArrayList<>(validNewRows);
        while (!pending.isEmpty()) {
            boolean progressed = false;
            Iterator<ImportRow> iterator = pending.iterator();
            while (iterator.hasNext()) {
                ImportRow row = iterator.next();
                Long parentId = resolveParentId(row, existingByCode, newIdByCode);
                if (parentId == null) {
                    // 上级部门是本批里还没插进去的另一行 —— 等它插完再回来处理本行
                    continue;
                }
                SysmDept dept = new SysmDept();
                dept.setParentId(parentId);
                applyImportRow(dept, row);
                baseMapper.insert(dept);
                newIdByCode.put(row.deptCode(), dept.getId());
                // 新建的部门也进组织结构图，否则覆盖时判不出「新部门 -> 老部门 -> 新部门」的环
                parentById.put(dept.getId(), parentId);
                counter.imported();
                iterator.remove();
                progressed = true;
            }
            if (!progressed) {
                break;
            }
        }
        // 剩下的都是上级部门成环（A 的上级是 B、B 的上级是 A）
        for (ImportRow row : pending) {
            counter.fail(row.rowNumber(), row.deptCode(),
                    msg("system.dept.import.err.parent.cycle"));
        }

        // ── 覆盖已存在的部门
        if (!overwriteExisting) {
            // 不覆盖：已存在的部门编码整条跳过
            for (int i = 0; i < overwriteRows.size(); i++) {
                counter.skipped();
            }
        } else if (!validOverwriteRows.isEmpty()) {
            // 先算出每条打算挂到哪，再一起判环 —— 否则顺序会影响结果
            // （先改 A 再改 B 和先改 B 再改 A，结论必须一样）
            Map<ImportRow, Long> newParentByRow = new LinkedHashMap<>();
            for (ImportRow row : validOverwriteRows) {
                Long parentId = resolveParentId(row, existingByCode, newIdByCode);
                if (parentId == null) {
                    // 上级部门是本批里没能建出来的部门
                    counter.fail(row.rowNumber(), row.deptCode(),
                            msg("system.dept.import.err.parent.cycle"));
                    continue;
                }
                newParentByRow.put(row, parentId);
            }
            // 试算后的组织结构：本批要改的都按新上级算
            Map<Long, Long> tentative = new HashMap<>(parentById);
            for (Map.Entry<ImportRow, Long> entry : newParentByRow.entrySet()) {
                tentative.put(existingByCode.get(entry.getKey().deptCode()).getId(), entry.getValue());
            }
            for (Map.Entry<ImportRow, Long> entry : newParentByRow.entrySet()) {
                ImportRow row = entry.getKey();
                Long parentId = entry.getValue();
                SysmDept dept = existingByCode.get(row.deptCode());
                if (createsCycle(tentative, dept.getId(), parentId)) {
                    counter.fail(row.rowNumber(), row.deptCode(),
                            msg("system.dept.import.err.parent.cycle"));
                    continue;
                }
                baseMapper.update(null, new LambdaUpdateWrapper<SysmDept>()
                        .eq(SysmDept::getId, dept.getId())
                        .set(SysmDept::getParentId, parentId)
                        .set(SysmDept::getDeptName, row.deptName())
                        .set(SysmDept::getShortName, emptyToNull(row.shortName()))
                        .set(SysmDept::getDeptType, row.deptType())
                        .set(SysmDept::getPhone, emptyToNull(row.phone()))
                        .set(SysmDept::getFax, emptyToNull(row.fax()))
                        .set(SysmDept::getAddress, emptyToNull(row.address()))
                        .set(SysmDept::getRemark, emptyToNull(row.remark()))
                        .set(SysmDept::getSort, row.sort()));
                parentById.put(dept.getId(), parentId);
                // 上级 / 机构类型可能变了 —— 冗余列里的公司 / 子公司 / 顶级部门要重算
                redundantRefresher.refreshUsersUnderDept(dept.getId());
                postRedundantRefresher.refreshPostsUnderDept(dept.getId());
                counter.overwritten();
            }
        }

        deptCache.evictAfterCommit();
        return counter.toResult();
    }

    /**
     * 逐行解析 + 字段级校验；整行空白跳过，字段有问题的行记进 {@code counter}。
     *
     * <p>文件内部门编码重复也算行级错误，保留第一次出现的行。
     */
    private List<ImportRow> parseRows(List<ExcelSupport.SheetRow> sheetRows,
                                      ImportCounter counter,
                                      Set<String> droppedCodes) {
        List<ImportRow> rows = new ArrayList<>();
        Map<String, Integer> firstRowByCode = new LinkedHashMap<>();
        for (ExcelSupport.SheetRow sheetRow : sheetRows) {
            if (sheetRow.rowNumber() <= 1 || sheetRow.isBlank()) {
                continue;
            }
            ImportRow row = parseImportRow(sheetRow);
            if (!row.reasons().isEmpty()) {
                counter.fail(sheetRow.rowNumber(), row.deptCode(), row.reasons());
                // 这一行没进来，但别的行可能拿它的编码当上级 —— 记下来好说清楚
                if (!row.deptCode().isEmpty()) {
                    droppedCodes.add(row.deptCode());
                }
                continue;
            }
            Integer firstRow = firstRowByCode.putIfAbsent(row.deptCode(), sheetRow.rowNumber());
            if (firstRow != null) {
                counter.fail(sheetRow.rowNumber(), row.deptCode(),
                        // 行号传 String：传 Integer 会被 MessageFormat 加千分位（1000 -> 1,000）
                        msg("system.dept.import.err.duplicate", String.valueOf(firstRow)));
                droppedCodes.add(row.deptCode());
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
        String parentCode = sheetRow.cell(0);
        String deptName = sheetRow.cell(1);
        String deptCode = sheetRow.cell(2);
        String shortName = sheetRow.cell(3);
        String deptTypeRaw = sheetRow.cell(4);
        String phone = sheetRow.cell(5);
        String fax = sheetRow.cell(6);
        String address = sheetRow.cell(7);
        String remark = sheetRow.cell(8);
        String sortRaw = sheetRow.cell(9);

        if (deptName.isEmpty()) {
            reasons.add(msg("system.dept.import.err.name.required"));
        }
        if (deptCode.isEmpty()) {
            reasons.add(msg("system.dept.import.err.code.required"));
        } else if (!DEPT_CODE_PATTERN.matcher(deptCode).matches()) {
            reasons.add(msg("system.dept.import.err.code.format"));
        }
        String deptType = ExcelSupport.normalizeDeptType(deptTypeRaw);
        if (deptType == null) {
            reasons.add(msg("system.dept.import.err.type.invalid"));
        } else if (parentCode.isEmpty()) {
            // 顶级机构只能是公司
            if (deptTypeRaw.isEmpty()) {
                // 没写机构类型 —— 顶级默认就是公司
                deptType = DEPT_TYPE_COMPANY;
            } else if (!DEPT_TYPE_COMPANY.equals(deptType)) {
                reasons.add(msg("system.dept.type.topmustbecompany"));
            }
        }
        int sort = 0;
        if (!sortRaw.isEmpty()) {
            try {
                sort = new BigDecimal(sortRaw).intValue();
            } catch (NumberFormatException e) {
                reasons.add(msg("system.dept.import.err.sort.invalid"));
            }
        }
        return new ImportRow(sheetRow.rowNumber(), parentCode, deptName, deptCode, shortName,
                deptType, phone, fax, address, remark, sort, reasons);
    }

    /**
     * 子公司只能建在公司下面 —— 校验这一行的上级是不是公司。
     *
     * <p>上级的机构类型先看本批文件里的行，再看库里的。
     */
    private boolean checkSubsidiaryParent(ImportRow row, Map<String, ImportRow> rowByCode,
                                          Map<String, SysmDept> existingByCode) {
        if (!DEPT_TYPE_SUBSIDIARY.equals(row.deptType())) {
            return true;
        }
        ImportRow parentRow = rowByCode.get(row.parentCode());
        String parentType = parentRow != null
                ? parentRow.deptType()
                : Optional.ofNullable(existingByCode.get(row.parentCode()))
                        .map(SysmDept::getDeptType)
                        .orElse(null);
        return DEPT_TYPE_COMPANY.equals(parentType);
    }

    /**
     * 算出本批里「父链走得通」的部门编码。
     *
     * <p>走得通 = 上级为空（顶级）/ 上级是库里已有的部门 / 上级在本批里且它也走得通。
     * 用不动点迭代求解，所以父部门写在子部门后面、甚至多层嵌套都能正确判定。
     */
    private Set<String> resolvableCodes(List<ImportRow> rows, Map<String, SysmDept> existingByCode) {
        Set<String> resolvable = new HashSet<>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ImportRow row : rows) {
                if (resolvable.contains(row.deptCode())) {
                    continue;
                }
                String parentCode = row.parentCode();
                if (parentCode.isEmpty()
                        || existingByCode.containsKey(parentCode)
                        || resolvable.contains(parentCode)) {
                    resolvable.add(row.deptCode());
                    changed = true;
                }
            }
        }
        return resolvable;
    }

    /**
     * 给「父链走不通」的行一个准确的原因。
     *
     * <p>区分三种情况：
     * <ul>
     *   <li>上级编码哪都没有 → 上级部门编码不存在</li>
     *   <li>上级在本批里，但它自己走不通（那一行先失败了）→ 上级部门导入失败</li>
     *   <li>父链成环 → 上级部门不能是自己或自己的下级</li>
     * </ul>
     */
    private String unresolvedReason(ImportRow row, Map<String, ImportRow> rowByCode,
                                    Map<String, SysmDept> existingByCode, Set<String> droppedCodes) {
        // 沿着父链往上走，看是哪一环断了
        Set<String> visited = new HashSet<>();
        ImportRow current = row;
        while (current != null && visited.add(current.deptCode())) {
            String parentCode = current.parentCode();
            if (parentCode.isEmpty() || existingByCode.containsKey(parentCode)) {
                // 这一行的父链其实是通的（不该走到这里，兜底）
                return msg("system.dept.import.err.parent.cycle");
            }
            if (parentCode.equals(current.deptCode())) {
                return msg("system.dept.import.err.parent.self");
            }
            if (!rowByCode.containsKey(parentCode)) {
                if (droppedCodes.contains(parentCode)) {
                    // 上级编码在文件里有，但它自己那一行先失败了
                    return msg("system.dept.import.err.parent.failed", parentCode);
                }
                // 上级编码哪都没有
                return msg("system.dept.import.err.parent.notfound", parentCode);
            }
            current = rowByCode.get(parentCode);
        }
        // 绕回来了 —— 父链成环
        return msg("system.dept.import.err.parent.cycle");
    }

    /**
     * 解析上级部门 id。
     *
     * @return {@code null} 表示上级部门是本批里还没插入的行，需要延后处理
     */
    private Long resolveParentId(ImportRow row, Map<String, SysmDept> existingByCode,
                                 Map<String, Long> newIdByCode) {
        if (row.parentCode().isEmpty()) {
            return ROOT_PARENT_ID;
        }
        SysmDept existing = existingByCode.get(row.parentCode());
        if (existing != null) {
            return existing.getId();
        }
        return newIdByCode.get(row.parentCode());
    }

    /**
     * 上级部门是否会把部门挂到自己的子孙节点下（成环）。
     */
    private boolean createsCycle(Map<Long, Long> parentById, Long deptId, Long parentId) {
        if (parentId == null || ROOT_PARENT_ID.equals(parentId)) {
            return false;
        }
        Long current = parentId;
        int guard = 0;
        while (current != null && !ROOT_PARENT_ID.equals(current) && guard++ < 64) {
            if (current.equals(deptId)) {
                return true;
            }
            current = parentById.get(current);
        }
        return false;
    }

    /**
     * 把导入行写进部门实体（新建时用）。
     */
    private void applyImportRow(SysmDept dept, ImportRow row) {
        dept.setDeptName(row.deptName());
        dept.setDeptCode(row.deptCode());
        dept.setShortName(emptyToNull(row.shortName()));
        dept.setDeptType(row.deptType());
        dept.setPhone(emptyToNull(row.phone()));
        dept.setFax(emptyToNull(row.fax()));
        dept.setAddress(emptyToNull(row.address()));
        dept.setRemark(emptyToNull(row.remark()));
        dept.setSort(row.sort());
    }

    /**
     * 表头不对时的提示 —— 文案里带上「应该是什么样」的列名。
     */
    private String headerErrorMessage() {
        String expected = ExcelSupport.DEPTS.headerHint();
        Locale locale = LocaleZoneContext.getLocale();
        if (locale == null) {
            locale = Locale.getDefault();
        }
        return messageSource.getMessage("system.dept.import.header.invalid",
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
     * 把部门列表拍成「父在前、子在后」的树序（导出用）。
     *
     * <p>父部门不存在的脏数据当作顶级；成环的部门排在最后，避免导出时丢数据。
     */
    private List<SysmDept> flattenByTree(List<SysmDept> depts) {
        Map<Long, SysmDept> byId = new LinkedHashMap<>();
        for (SysmDept dept : depts) {
            byId.put(dept.getId(), dept);
        }
        Map<Long, List<SysmDept>> childrenMap = new HashMap<>();
        List<SysmDept> roots = new ArrayList<>();
        for (SysmDept dept : depts) {
            Long parentId = normalizeParentId(dept.getParentId());
            if (ROOT_PARENT_ID.equals(parentId) || !byId.containsKey(parentId)) {
                roots.add(dept);
            } else {
                childrenMap.computeIfAbsent(parentId, k -> new ArrayList<>()).add(dept);
            }
        }
        List<SysmDept> ordered = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (SysmDept root : roots) {
            collectDept(root, childrenMap, ordered, visited);
        }
        // 剩下的（成环的）排在最后，别丢数据
        for (SysmDept dept : depts) {
            if (visited.add(dept.getId())) {
                ordered.add(dept);
            }
        }
        return ordered;
    }

    private void collectDept(SysmDept dept, Map<Long, List<SysmDept>> childrenMap,
                             List<SysmDept> ordered, Set<Long> visited) {
        if (!visited.add(dept.getId())) {
            return;
        }
        ordered.add(dept);
        for (SysmDept child : childrenMap.getOrDefault(dept.getId(), List.of())) {
            collectDept(child, childrenMap, ordered, visited);
        }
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
    private record ImportRow(int rowNumber, String parentCode, String deptName, String deptCode,
                             String shortName, String deptType, String phone, String fax,
                             String address, String remark, int sort, List<String> reasons) {
    }

    @Override
    public SysmDept getDeptById(Long id) {
        return id == null ? null : baseMapper.selectById(id);
    }

    @Override
    public Map<Long, String> getDeptNameMap() {
        Map<Long, String> nameMap = new HashMap<>();
        for (SysmDept dept : baseMapper.selectList(null)) {
            nameMap.put(dept.getId(), dept.getDeptName());
        }
        return nameMap;
    }

    @Override
    public Map<Long, String> getDeptCodeMap() {
        Map<Long, String> codeMap = new HashMap<>();
        for (SysmDept dept : baseMapper.selectList(null)) {
            codeMap.put(dept.getId(), dept.getDeptCode());
        }
        return codeMap;
    }

    @Override
    public Map<String, Long> getDeptIdByCodeMap() {
        Map<String, Long> idMap = new LinkedHashMap<>();
        for (SysmDept dept : baseMapper.selectList(null)) {
            idMap.putIfAbsent(dept.getDeptCode(), dept.getId());
        }
        return idMap;
    }

    @Override
    public Map<Long, String> getDeptFullNameMap() {
        List<SysmDept> depts = baseMapper.selectList(null);
        Map<Long, SysmDept> byId = new LinkedHashMap<>();
        for (SysmDept dept : depts) {
            byId.put(dept.getId(), dept);
        }
        Map<Long, String> fullNames = new HashMap<>();
        for (SysmDept dept : depts) {
            buildFullName(dept, byId, fullNames, new HashSet<>());
        }
        return fullNames;
    }

    @Override
    public Long getTopDeptId(Long deptId) {
        if (deptId == null || deptId <= ROOT_PARENT_ID) {
            return null;
        }
        // 走部门树缓存：全量部门在内存里走链，避免每个调用方各查一次库
        Map<Long, DeptTreeItem> byId = deptById();
        Long current = deptId;
        Long topDeptId = null;
        Set<Long> visited = new HashSet<>();
        // 一路向上，取最高一级的「部门」节点；遇到公司 / 子公司不算，但继续向上找
        while (current != null && current > ROOT_PARENT_ID && visited.add(current)) {
            DeptTreeItem dept = byId.get(current);
            if (dept == null) {
                break;
            }
            if (DEPT_TYPE_DEPT.equalsIgnoreCase(dept.getDeptType())) {
                topDeptId = dept.getId();
            }
            current = normalizeParentId(dept.getParentId());
        }
        return topDeptId;
    }

    @Override
    public List<DeptOrgPath> getDeptOrgPaths(Collection<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return new ArrayList<>();
        }
        // 部门树量级很小，一次全量取出来在内存里走链，避免每个部门各查一遍
        Map<Long, DeptTreeItem> byId = deptById();

        List<DeptOrgPath> paths = new ArrayList<>(deptIds.size());
        for (Long deptId : deptIds) {
            if (deptId == null || deptId <= ROOT_PARENT_ID || !byId.containsKey(deptId)) {
                continue;
            }
            DeptOrgPath path = new DeptOrgPath();
            path.setDeptId(deptId);
            Long current = deptId;
            Set<Long> visited = new HashSet<>();
            while (current != null && current > ROOT_PARENT_ID && visited.add(current)) {
                DeptTreeItem dept = byId.get(current);
                if (dept == null) {
                    break;
                }
                String deptType = dept.getDeptType();
                // 顶级部门：一路向上，取最高一级的「部门」节点；遇到公司 / 子公司不算，但继续向上找
                if (DEPT_TYPE_DEPT.equalsIgnoreCase(deptType)) {
                    path.setTopDeptId(dept.getId());
                }
                // 公司或子公司：第一个遇到的就算 —— 层级是「公司 → 子公司 → 部门」，
                // 部门节点向上最多只会遇到一个公司 / 子公司
                if (path.getCompanyOrSubsidiaryId() == null
                        && (DEPT_TYPE_COMPANY.equalsIgnoreCase(deptType)
                        || DEPT_TYPE_SUBSIDIARY.equalsIgnoreCase(deptType))) {
                    path.setCompanyOrSubsidiaryId(dept.getId());
                }
                current = normalizeParentId(dept.getParentId());
            }
            paths.add(path);
        }
        return paths;
    }

    @Override
    public Set<Long> getDeptAndDescendantIds(Long deptId) {
        if (deptId == null) {
            return new LinkedHashSet<>();
        }
        return deptCache.descendants(Set.of(deptId));
    }

    /**
     * 部门 id → 树节点（来自缓存）
     */
    private Map<Long, DeptTreeItem> deptById() {
        Map<Long, DeptTreeItem> byId = new HashMap<>();
        for (DeptTreeItem item : deptCache.list()) {
            if (item.getId() != null) {
                byId.put(item.getId(), item);
            }
        }
        return byId;
    }

    /**
     * 逐级向上拼出部门全路径（「总公司 / 研发中心」），并缓存中间结果。
     *
     * @param visiting 正在向上追溯的节点，用于兜住脏数据造成的环
     */
    private String buildFullName(SysmDept dept, Map<Long, SysmDept> byId,
                                 Map<Long, String> cache, Set<Long> visiting) {
        String cached = cache.get(dept.getId());
        if (cached != null) {
            return cached;
        }
        if (!visiting.add(dept.getId())) {
            // 数据成环，放弃拼接，只保留本级名称
            return dept.getDeptName();
        }
        String name = dept.getDeptName();
        Long parentId = normalizeParentId(dept.getParentId());
        if (!ROOT_PARENT_ID.equals(parentId)) {
            SysmDept parent = byId.get(parentId);
            if (parent != null) {
                name = buildFullName(parent, byId, cache, visiting) + " / " + name;
            }
        }
        visiting.remove(dept.getId());
        cache.put(dept.getId(), name);
        return name;
    }

    /**
     * 统计同编码的部门数，{@code excludeId} 非空时排除自身（更新场景）
     */
    private long countByCode(String deptCode, Long excludeId) {
        LambdaQueryWrapper<SysmDept> wrapper = new LambdaQueryWrapper<SysmDept>()
                .eq(SysmDept::getDeptCode, deptCode);
        if (excludeId != null) {
            wrapper.ne(SysmDept::getId, excludeId);
        }
        return baseMapper.selectCount(wrapper);
    }

    private SysmDeptResponse toResponse(SysmDept dept) {
        SysmDeptResponse response = new SysmDeptResponse();
        BeanUtils.copyProperties(dept, response);
        response.setParentId(normalizeParentId(dept.getParentId()));
        return response;
    }

    /**
     * NULL（历史数据）与 0 都表示顶级部门
     */
    private Long normalizeParentId(Long parentId) {
        return parentId == null ? ROOT_PARENT_ID : parentId;
    }
}
