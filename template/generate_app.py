#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从 tflow 应用模板生成新应用。

功能：
  1. 把模板复制一份到输出目录（默认不改动模板本身）；
  2. 把目录名（含根路径文件夹）、文件名、文件内容中的占位符替换为真实值：
       ${appName}            -> 传入的应用名，例如 user-center
       ${appNameCombination} -> 应用名去掉横线(-)和下划线(_)，例如 usercenter
       ${appNameCamel}       -> 应用名的大驼峰形式（去掉横线和下划线，每个单词首字母大写），
                                例如 UserCenter（模板中用于拼 Java 类名，如 UserCenterServer）
       ${revision}           -> Maven 版本号；默认取项目根 pom.xml 里的 <revision>，
                                也可用 --revision 指定
  3. 其他的占位符保持原样不动。

用法：
  python3 generate_app.py <appName> [选项]

示例：
  python3 generate_app.py user-center
  python3 generate_app.py user-center --revision 2.0.0-SNAPSHOT
  python3 generate_app.py user-center --output ../apps/user-center
  python3 generate_app.py user-center --in-place
  python3 generate_app.py user-center --dry-run
"""

import argparse
import os
import re
import shutil
import sys
from pathlib import Path

# 占位符定义
PLACEHOLDER_APP_NAME = "${appName}"
PLACEHOLDER_COMBINATION = "${appNameCombination}"
PLACEHOLDER_CAMEL = "${appNameCamel}"
PLACEHOLDER_REVISION = "${revision}"
TEMPLATE_ROOT_NAME = "tflow-${appName}"

# 说明：替换顺序很重要。${appName} 是 ${appNameCombination} 和 ${appNameCamel} 的前缀，
# 必须先替换长的，否则它们会被错误地切成 <值>Combination} / <值>Camel}。
REPLACEMENT_ORDER = (
    PLACEHOLDER_COMBINATION,
    PLACEHOLDER_CAMEL,
    PLACEHOLDER_APP_NAME,
    PLACEHOLDER_REVISION,
)


def read_default_revision(project_root: Path) -> str:
    """从项目根 pom.xml 的 <properties> 中读取 <revision> 默认值。"""
    pom = project_root / "pom.xml"
    if not pom.exists():
        return ""
    try:
        text = pom.read_text(encoding="utf-8")
    except OSError:
        return ""
    # 只匹配 <properties> 内形如 <revision>x.y.z</revision> 的定义，
    # 不匹配 <version>${revision}</version> 这类引用。
    match = re.search(r"<revision>\s*([^<$\s][^<]*?)\s*</revision>", text)
    return match.group(1).strip() if match else ""


def to_camel_case(app_name: str) -> str:
    """把应用名转成大驼峰：按横线/下划线分词，每词首字母大写，其余保留原样。"""
    words = [w for w in re.split(r"[-_]+", app_name) if w]
    return "".join(w[0].upper() + w[1:] for w in words)


def build_replacements(app_name: str, revision: str) -> dict:
    """根据 appName 和 revision 计算所有占位符 -> 真实值的映射。"""
    app_name_combination = re.sub(r"[-_]", "", app_name)
    return {
        PLACEHOLDER_COMBINATION: app_name_combination,
        PLACEHOLDER_CAMEL: to_camel_case(app_name),
        PLACEHOLDER_APP_NAME: app_name,
        PLACEHOLDER_REVISION: revision,
    }


def validate_app_name(app_name: str) -> None:
    """做基本校验，避免生成非法路径或破坏模板。"""
    if not app_name:
        raise ValueError("appName 不能为空")
    if "/" in app_name or "\\" in app_name or os.sep in app_name:
        raise ValueError("appName 不能包含路径分隔符")
    if "${" in app_name or "}" in app_name:
        raise ValueError("appName 不能包含占位符字符 ${ 或 }")
    if app_name in (".", ".."):
        raise ValueError("appName 不能是 . 或 ..")


def apply_replacements(text: str, replacements: dict) -> str:
    """按既定顺序替换文本中的所有占位符。"""
    for placeholder in REPLACEMENT_ORDER:
        text = text.replace(placeholder, replacements[placeholder])
    return text


def is_binary(path: Path) -> bool:
    """通过读取开头若干字节判断是否为二进制文件（含 NUL 字节即视为二进制）。"""
    try:
        with path.open("rb") as f:
            chunk = f.read(8192)
        return b"\0" in chunk
    except OSError:
        return True


def process_file_contents(root: Path, replacements: dict, dry_run: bool, stats: dict) -> None:
    """遍历目录，替换所有文本文件的内容。"""
    for path in sorted(root.rglob("*")):
        if not path.is_file() or path.is_symlink():
            continue
        if is_binary(path):
            continue
        try:
            original = path.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            # 非 UTF-8 的文本文件跳过，避免损坏内容
            continue

        updated = apply_replacements(original, replacements)
        if updated != original:
            stats["content_files"] += 1
            if not dry_run:
                path.write_text(updated, encoding="utf-8")


def rename_paths(root: Path, replacements: dict, dry_run: bool, stats: dict) -> Path:
    """
    自底向上重命名包含占位符的文件和目录，包含根路径文件夹本身。
    必须先处理深层路径，否则父目录改名后子路径会失效；根目录最深处理。
    返回重命名后的根路径（若根目录被改名）。
    """
    all_paths = [root]  # 根路径文件夹本身也要替换
    for path in root.rglob("*"):
        if path.is_symlink():
            continue
        all_paths.append(path)

    # 按路径深度降序排序：越深的越先处理，根目录最后处理
    all_paths.sort(key=lambda p: len(p.parts), reverse=True)

    new_root = root
    for path in all_paths:
        if not path.exists():
            continue
        new_name = apply_replacements(path.name, replacements)
        if new_name == path.name:
            continue
        target = path.with_name(new_name)
        if target.exists():
            raise RuntimeError(f"重命名失败，目标已存在：{target}")
        stats["renamed_paths"] += 1
        if not dry_run:
            path.rename(target)
        if path == root:
            new_root = target

    return new_root


def verify_no_leftovers(root: Path) -> list:
    """检查是否还残留目标占位符（仅作提示，其他占位符不属于本脚本职责）。"""
    leftovers = []
    for placeholder in REPLACEMENT_ORDER:
        for path in root.rglob("*"):
            if not path.is_file() or path.is_symlink() or is_binary(path):
                continue
            try:
                if placeholder in path.read_text(encoding="utf-8"):
                    leftovers.append((str(path), placeholder))
            except (UnicodeDecodeError, OSError):
                continue
    return leftovers


def main() -> int:
    script_dir = Path(__file__).resolve().parent
    template_root = script_dir / TEMPLATE_ROOT_NAME

    parser = argparse.ArgumentParser(
        description="从 tflow 模板生成新应用：替换目录名、文件名、文件内容中的 appName / appNameCombination / revision 占位符。",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=__doc__,
    )
    parser.add_argument("app_name", help="真实应用名，例如 user-center")
    parser.add_argument(
        "--revision",
        "-r",
        help="Maven 版本号，替换 ${revision}；默认读取项目根 pom.xml 中的 <revision> 值",
    )
    parser.add_argument(
        "--output",
        "-o",
        help="输出目录；默认是模板上一级目录下的 tflow-<appName>（模板本身不会被修改）",
    )
    parser.add_argument(
        "--in-place",
        action="store_true",
        help="直接修改模板目录（会消耗模板，慎用；与 --output 互斥）",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="只打印将要做的改动，不实际写入",
    )
    args = parser.parse_args()

    try:
        validate_app_name(args.app_name)
    except ValueError as e:
        print(f"错误：{e}", file=sys.stderr)
        return 2

    if args.in_place and args.output:
        print("错误：--in-place 与 --output 不能同时使用", file=sys.stderr)
        return 2

    revision = args.revision if args.revision is not None else read_default_revision(script_dir.parent)
    if not revision:
        print("错误：无法确定 revision，请用 --revision 指定版本号", file=sys.stderr)
        return 2
    replacements = build_replacements(args.app_name, revision)

    if not template_root.exists():
        print(f"错误：找不到模板目录 {template_root}", file=sys.stderr)
        return 2

    if args.in_place:
        target_root = template_root
        display_root = template_root
    else:
        output = Path(args.output).expanduser() if args.output else script_dir.parent / apply_replacements(TEMPLATE_ROOT_NAME, replacements)
        output = output.resolve()
        display_root = output
        if args.dry_run:
            # 预览模式还没复制目录，直接扫描模板来统计会发生的改动
            target_root = template_root
        else:
            if output.exists():
                print(f"错误：输出目录已存在：{output}", file=sys.stderr)
                return 2
            output.parent.mkdir(parents=True, exist_ok=True)
            shutil.copytree(template_root, output, symlinks=True)
            target_root = output

    stats = {"content_files": 0, "renamed_paths": 0}
    process_file_contents(target_root, replacements, args.dry_run, stats)
    new_root = rename_paths(target_root, replacements, args.dry_run, stats)

    if not args.dry_run and new_root != target_root:
        # 根目录本身被重命名时，同步更新展示路径与后续校验路径
        display_root = display_root.with_name(new_root.name)

    mode = "（预览模式，未实际写入）" if args.dry_run else "已完成"
    print(f"{mode}：appName={args.app_name}, appNameCombination={replacements[PLACEHOLDER_COMBINATION]}, "
          f"appNameCamel={replacements[PLACEHOLDER_CAMEL]}, revision={revision}")
    print(f"  替换内容的文件数：{stats['content_files']}")
    print(f"  重命名的路径数：  {stats['renamed_paths']}")
    print(f"  目标目录：        {display_root}")

    if not args.dry_run:
        leftovers = verify_no_leftovers(new_root)
        if leftovers:
            print("警告：以下文件仍残留目标占位符：", file=sys.stderr)
            for path, placeholder in leftovers:
                print(f"  {path}: {placeholder}", file=sys.stderr)

    return 0


if __name__ == "__main__":
    sys.exit(main())
