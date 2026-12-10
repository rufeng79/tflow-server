package com.tflow.app.sys.server.support;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.exception.ExcelCommonException;
import org.springframework.core.io.ClassPathResource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 系统管理模块「导入 / 导出」共用的 Excel 工具 —— docs/API.md §16.1.5 ~ §16.5.10。
 *
 * <p>部门、职务、用户、菜单四个模块各有一份静态模板（{@code resources/template/}），
 * 用 {@link #DEPTS} / {@link #POSITIONS} / {@link #USERS} / {@link #PERMISSIONS} 四个实例区分。
 *
 * <p><b>导出列与导入模板列完全一致</b>，所以导出的文件改完可以直接再导回来。
 *
 * <p>导入模板是 classpath 下的静态文件，下载接口直接把它读出来返回。
 * <b>表头以模板文件为准</b> —— 要改列名改文件就行，代码不用动，
 * 导出和导入的列校验都会跟着变。
 *
 * <p>用 EasyExcel（底层 POI）：写用 {@code doWrite}，读用 streaming listener
 * —— 一次只驻留一行，文件多大都不吃内存。
 */
public final class ExcelSupport {

    /**
     * xlsx 的 Content-Type
     */
    public static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    /**
     * xlsx（=zip）的文件头
     */
    private static final byte[] ZIP_MAGIC = {'P', 'K'};

    /**
     * Excel 日期单元格读出来之后的格式 —— 只到「日」
     */
    private static final DateTimeFormatter DATE_CELL_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /**
     * 一个单元格里填多个编码（角色编码 / 岗位编码）时的导出分隔符
     */
    public static final String CODE_SEPARATOR = ",";

    /**
     * 导入时多个编码的分隔符 —— 半角 / 全角逗号、分号、顿号、空白都认
     */
    private static final Pattern CODE_SEPARATOR_PATTERN = Pattern.compile("[,，;；、\\s]+");

    /**
     * 部门 —— docs/API.md §16.1
     */
    public static final ExcelSupport DEPTS =
            new ExcelSupport("Depts", "template/depts-import-template.xlsx", "部门");

    /**
     * 职务 —— docs/API.md §16.2
     */
    public static final ExcelSupport POSITIONS =
            new ExcelSupport("Positions", "template/positions-import-template.xlsx", "职务");

    /**
     * 用户 —— docs/API.md §16.3
     */
    public static final ExcelSupport USERS =
            new ExcelSupport("Users", "template/users-import-template.xlsx", "用户");

    /**
     * 岗位 —— docs/API.md §16.11
     */
    public static final ExcelSupport POSTS =
            new ExcelSupport("Posts", "template/posts-import-template.xlsx", "岗位");

    /**
     * 菜单 / 权限 —— docs/API.md §16.5
     */
    public static final ExcelSupport PERMISSIONS =
            new ExcelSupport("Permissions", "template/permissions-import-template.xlsx", "菜单");

    /**
     * 商户 —— docs/API.md §16.10
     */
    public static final ExcelSupport TENANTS =
            new ExcelSupport("Tenants", "template/tenants-import-template.xlsx", "商户");

    /**
     * 机构类型别名 —— Excel 里写中文或英文都认，空值按「部门」处理
     */
    private static final Map<String, String> DEPT_TYPE_ALIASES = new LinkedHashMap<>();

    /**
     * 机构类型 → 导出时写的中文名
     */
    private static final Map<String, String> DEPT_TYPE_LABELS = new LinkedHashMap<>();

    /**
     * 用户状态别名 —— 中文 / 英文 / 0-1 都认，空值按「启用」处理
     */
    private static final Map<String, Integer> USER_STATUS_ALIASES = new LinkedHashMap<>();

    /**
     * 用户状态 → 导出时写的中文名
     */
    private static final Map<Integer, String> USER_STATUS_LABELS = new LinkedHashMap<>();

    /**
     * 权限类型别名 —— 中文 / 英文都认
     */
    private static final Map<String, String> PERM_TYPE_ALIASES = new LinkedHashMap<>();

    /**
     * 权限类型 → 导出时写的中文名
     */
    private static final Map<String, String> PERM_TYPE_LABELS = new LinkedHashMap<>();

    /**
     * 商户状态别名 —— 中文 / 数字都认，空值按「正常」处理
     */
    private static final Map<String, Integer> TENANT_STATUS_ALIASES = new LinkedHashMap<>();

    /**
     * 商户状态 → 导出时写的中文名
     */
    private static final Map<Integer, String> TENANT_STATUS_LABELS = new LinkedHashMap<>();

    /**
     * 「是否仅平台可用」别名 —— 是 / 否 / 1 / 0 都认
     */
    private static final Map<String, Integer> PLATFORM_ONLY_ALIASES = new LinkedHashMap<>();

    static {
        DEPT_TYPE_ALIASES.put("", "dept");
        DEPT_TYPE_ALIASES.put("公司", "company");
        DEPT_TYPE_ALIASES.put("company", "company");
        DEPT_TYPE_ALIASES.put("子公司", "subsidiary");
        DEPT_TYPE_ALIASES.put("subsidiary", "subsidiary");
        DEPT_TYPE_ALIASES.put("部门", "dept");
        DEPT_TYPE_ALIASES.put("dept", "dept");

        DEPT_TYPE_LABELS.put("company", "公司");
        DEPT_TYPE_LABELS.put("subsidiary", "子公司");
        DEPT_TYPE_LABELS.put("dept", "部门");

        USER_STATUS_ALIASES.put("", 1);
        USER_STATUS_ALIASES.put("启用", 1);
        USER_STATUS_ALIASES.put("enabled", 1);
        USER_STATUS_ALIASES.put("1", 1);
        USER_STATUS_ALIASES.put("禁用", 0);
        USER_STATUS_ALIASES.put("disabled", 0);
        USER_STATUS_ALIASES.put("0", 0);

        USER_STATUS_LABELS.put(1, "启用");
        USER_STATUS_LABELS.put(0, "禁用");

        PERM_TYPE_ALIASES.put("菜单", "menu");
        PERM_TYPE_ALIASES.put("menu", "menu");
        PERM_TYPE_ALIASES.put("按钮", "button");
        PERM_TYPE_ALIASES.put("button", "button");
        PERM_TYPE_ALIASES.put("接口", "api");
        PERM_TYPE_ALIASES.put("api", "api");
        PERM_TYPE_ALIASES.put("数据", "data");
        PERM_TYPE_ALIASES.put("data", "data");

        PERM_TYPE_LABELS.put("menu", "菜单");
        PERM_TYPE_LABELS.put("button", "按钮");
        PERM_TYPE_LABELS.put("api", "接口");
        PERM_TYPE_LABELS.put("data", "数据");

        TENANT_STATUS_ALIASES.put("", 1);
        TENANT_STATUS_ALIASES.put("正常", 1);
        TENANT_STATUS_ALIASES.put("normal", 1);
        TENANT_STATUS_ALIASES.put("1", 1);
        TENANT_STATUS_ALIASES.put("禁用", 0);
        TENANT_STATUS_ALIASES.put("disabled", 0);
        TENANT_STATUS_ALIASES.put("0", 0);
        TENANT_STATUS_ALIASES.put("注销", -1);
        TENANT_STATUS_ALIASES.put("cancelled", -1);
        TENANT_STATUS_ALIASES.put("-1", -1);

        TENANT_STATUS_LABELS.put(1, "正常");
        TENANT_STATUS_LABELS.put(0, "禁用");
        TENANT_STATUS_LABELS.put(-1, "注销");

        PLATFORM_ONLY_ALIASES.put("是", 1);
        PLATFORM_ONLY_ALIASES.put("1", 1);
        PLATFORM_ONLY_ALIASES.put("true", 1);
        PLATFORM_ONLY_ALIASES.put("yes", 1);
        PLATFORM_ONLY_ALIASES.put("否", 0);
        PLATFORM_ONLY_ALIASES.put("0", 0);
        PLATFORM_ONLY_ALIASES.put("false", 0);
        PLATFORM_ONLY_ALIASES.put("no", 0);
    }

    /**
     * 工作表名
     */
    private final String sheetName;

    /**
     * 导入模板在 classpath 下的位置
     */
    private final String templateResource;

    /**
     * 模块名（日志里用）
     */
    private final String displayName;

    /**
     * 模板内容 + 表头，进程内只读一次
     */
    private volatile Template template;

    private ExcelSupport(String sheetName, String templateResource, String displayName) {
        this.sheetName = sheetName;
        this.templateResource = templateResource;
        this.displayName = displayName;
    }

    /**
     * 工作表名
     */
    public String sheetName() {
        return sheetName;
    }

    /**
     * 模块名（日志里用）
     */
    public String displayName() {
        return displayName;
    }

    /**
     * 导入模板的字节内容 —— 下载接口直接返回这个。
     */
    public byte[] templateContent() {
        return template().content().clone();
    }

    /**
     * 导入模板的表头 —— 以模板文件为准，代码里的列定义不会和文件对不上。
     */
    public List<String> templateHeaders() {
        return template().headers();
    }

    /**
     * 读模板文件并解析出表头，进程内只做一次。
     */
    private Template template() {
        Template local = template;
        if (local == null) {
            synchronized (this) {
                local = template;
                if (local == null) {
                    local = loadTemplate();
                    template = local;
                }
            }
        }
        return local;
    }

    private Template loadTemplate() {
        byte[] content;
        try (InputStream in = new ClassPathResource(templateResource).getInputStream()) {
            content = in.readAllBytes();
        } catch (IOException e) {
            throw new ExcelCommonException("读取" + displayName + "导入模板失败：" + templateResource, e);
        }
        List<SheetRow> rows;
        try {
            rows = read(new ByteArrayInputStream(content));
        } catch (RuntimeException e) {
            throw new ExcelCommonException("解析" + displayName + "导入模板失败：" + templateResource, e);
        }
        if (rows.isEmpty() || rows.get(0).isBlank()) {
            throw new ExcelCommonException(displayName + "导入模板缺少表头行：" + templateResource);
        }
        return new Template(content, List.copyOf(rows.get(0).cells()));
    }

    /**
     * 把若干行写成 xlsx 字节流。
     *
     * @param rows 行数据，{@code rows.get(0)} 是表头
     */
    public byte[] write(List<List<Object>> rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out).sheet(sheetName).doWrite(rows);
        return out.toByteArray();
    }

    /**
     * 读 xlsx —— 返回按物理行号排列的行数据。
     *
     * <p>{@code headRowNumber(0)}：第一行也当普通数据行返回，交给调用方自己校验表头
     * （表头不对时要给出「应该是什么样」的提示，不能默默跳过）。
     *
     * @throws ExcelCommonException 不是 xlsx（没有 zip 文件头）或文件损坏
     */
    public List<SheetRow> read(InputStream in) {
        List<SheetRow> rows = new ArrayList<>();
        try (PushbackInputStream pushback = new PushbackInputStream(in, ZIP_MAGIC.length)) {
            requireXlsx(pushback);
            EasyExcel.read(pushback, new AnalysisEventListener<Map<Integer, Object>>() {
                @Override
                public void invoke(Map<Integer, Object> data, AnalysisContext context) {
                    // readRowHolder().getRowIndex() 是 0 基的物理行号，Excel 行号 = index + 1
                    rows.add(new SheetRow(context.readRowHolder().getRowIndex() + 1, toCells(data)));
                }

                @Override
                public void doAfterAllAnalysed(AnalysisContext context) {
                    // 全部读完，无需额外处理
                }
            }).headRowNumber(0).sheet(0).doRead();
        } catch (IOException e) {
            throw new ExcelCommonException("读取" + displayName + "导入文件失败", e);
        }
        return rows;
    }

    /**
     * 表头必须与导入模板完全一致；多出来的列必须为空。
     */
    public boolean isTemplateHeader(SheetRow header) {
        List<String> expected = templateHeaders();
        List<String> cells = header.cells();
        if (cells.size() < expected.size()) {
            return false;
        }
        for (int i = 0; i < expected.size(); i++) {
            if (!expected.get(i).equals(cells.get(i))) {
                return false;
            }
        }
        for (int i = expected.size(); i < cells.size(); i++) {
            if (!cells.get(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 「应该是什么样」的列名 —— 表头不对时的提示文案。
     */
    public String headerHint() {
        return String.join(" | ", templateHeaders());
    }

    /**
     * 校验确实是 xlsx —— xlsx 就是个 zip，文件头必须是 {@code PK}。
     *
     * <p>不校验的话 EasyExcel 会把任意文本当成 CSV 解析「成功」，
     * 用户传错文件时就会得到一堆莫名其妙的行级错误，而不是「文件格式不对」。
     */
    private static void requireXlsx(PushbackInputStream in) throws IOException {
        byte[] magic = new byte[ZIP_MAGIC.length];
        int read = in.read(magic);
        if (read < ZIP_MAGIC.length) {
            throw new ExcelCommonException("文件为空或不是 xlsx");
        }
        for (int i = 0; i < ZIP_MAGIC.length; i++) {
            if (magic[i] != ZIP_MAGIC[i]) {
                throw new ExcelCommonException("文件不是 xlsx");
            }
        }
        // 校验用的字节要还给 EasyExcel
        in.unread(magic);
    }

    /**
     * EasyExcel 给的是「列索引 → 单元格值」，这里转成按列顺序排好的字符串列表，
     * 缺失的列补空串。
     */
    private static List<String> toCells(Map<Integer, Object> data) {
        int maxIndex = -1;
        for (Integer key : data.keySet()) {
            if (key != null && key > maxIndex) {
                maxIndex = key;
            }
        }
        List<String> cells = new ArrayList<>(maxIndex + 1);
        for (int i = 0; i <= maxIndex; i++) {
            cells.add(cellText(data.get(i)));
        }
        return cells;
    }

    /**
     * 单元格值转文本。
     *
     * <p>EasyExcel 以 {@code Map} 读出来时值基本都是字符串，但日期单元格在某些
     * 读取配置下会是 {@link Date} 对象 —— 直接 {@code String.valueOf} 会变成
     * 「Wed Dec 31 00:00:00 CST 2027」这种没法解析的串，所以日期单独按「日」格式化。
     */
    private static String cellText(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Date date) {
            return DATE_CELL_FORMAT.format(date.toInstant().atZone(ZoneOffset.UTC).toLocalDate());
        }
        return String.valueOf(value).trim();
    }

    /**
     * Excel 里写的机构类型 → 库里存的取值（{@code company} / {@code subsidiary} / {@code dept}）。
     *
     * @return 认不出来时返回 {@code null}
     */
    public static String normalizeDeptType(String raw) {
        return raw == null ? null : DEPT_TYPE_ALIASES.get(raw.trim());
    }

    /**
     * 库里存的机构类型 → 导出用的中文名；认不出来写空串。
     */
    public static String deptTypeLabel(String deptType) {
        if (deptType == null) {
            return "";
        }
        return DEPT_TYPE_LABELS.getOrDefault(deptType.trim(), "");
    }

    /**
     * Excel 里写的用户状态 → 库里存的取值（{@code 1} 启用 / {@code 0} 禁用）。
     *
     * @return 认不出来时返回 {@code null}
     */
    public static Integer normalizeUserStatus(String raw) {
        return raw == null ? null : USER_STATUS_ALIASES.get(raw.trim());
    }

    /**
     * 库里存的用户状态 → 导出用的中文名；认不出来写空串。
     */
    public static String userStatusLabel(Integer status) {
        if (status == null) {
            return "";
        }
        return USER_STATUS_LABELS.getOrDefault(status, "");
    }

    /**
     * Excel 里写的权限类型 → 库里存的取值（{@code menu} / {@code button} / {@code api}）。
     *
     * @return 认不出来时返回 {@code null}
     */
    public static String normalizePermType(String raw) {
        return raw == null ? null : PERM_TYPE_ALIASES.get(raw.trim());
    }

    /**
     * 库里存的权限类型 → 导出用的中文名；认不出来写空串。
     */
    public static String permTypeLabel(String permType) {
        if (permType == null) {
            return "";
        }
        return PERM_TYPE_LABELS.getOrDefault(permType.trim(), "");
    }

    /**
     * Excel 里写的商户状态 → 库里存的取值（{@code 1} 正常 / {@code 0} 禁用 / {@code -1} 注销）。
     *
     * @return 认不出来时返回 {@code null}
     */
    public static Integer normalizeTenantStatus(String raw) {
        return raw == null ? null : TENANT_STATUS_ALIASES.get(raw.trim());
    }

    /**
     * 库里存的商户状态 → 导出用的中文名；认不出来写空串。
     */
    public static String tenantStatusLabel(Integer status) {
        if (status == null) {
            return "";
        }
        return TENANT_STATUS_LABELS.getOrDefault(status, "");
    }

    /**
     * Excel 里写的「是否仅平台可用」→ 库里存的取值（{@code 1} 是 / {@code 0} 否）。
     *
     * @return 认不出来时返回 {@code null}
     */
    public static Integer normalizePlatformOnly(String raw) {
        return raw == null ? null : PLATFORM_ONLY_ALIASES.get(raw.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * 库里的「是否仅平台可用」→ 导出用的中文名。
     */
    public static String platformOnlyLabel(Integer isPlatformOnly) {
        return isPlatformOnly != null && isPlatformOnly == 1 ? "是" : "否";
    }

    /**
     * 把「一个单元格填多个编码」拆成列表。
     *
     * <p>半角 / 全角逗号、分号、顿号、空白都当分隔符；空值返回空列表；
     * 重复的编码只保留第一次出现，保证绑定不会重复。
     */
    public static List<String> splitCodes(String raw) {
        List<String> codes = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return codes;
        }
        for (String part : CODE_SEPARATOR_PATTERN.split(raw.trim())) {
            String code = part.trim();
            if (!code.isEmpty() && !codes.contains(code)) {
                codes.add(code);
            }
        }
        return codes;
    }

    /**
     * 读出来的一行。
     *
     * @param rowNumber Excel 里的行号（1 基，含表头）
     * @param cells     按列顺序排好的单元格文本
     */
    public record SheetRow(int rowNumber, List<String> cells) {

        /**
         * 取某一列的文本；列不存在返回空串
         */
        public String cell(int index) {
            return index >= 0 && index < cells.size() ? cells.get(index) : "";
        }

        /**
         * 整行都是空的
         */
        public boolean isBlank() {
            return cells.stream().allMatch(String::isEmpty);
        }
    }

    /**
     * 导入模板：文件内容 + 表头。
     */
    private record Template(byte[] content, List<String> headers) {
    }
}
