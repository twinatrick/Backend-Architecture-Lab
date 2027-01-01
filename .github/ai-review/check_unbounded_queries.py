import os
import re
from typing import Any

from check_rules import (
    BOUNDED_DICTIONARY_FINDALL_REASONS,
    RULE_UNBOUNDED_SERVICE_QUERY,
    make_finding,
)

FIND_ALL_SIZE_RE = re.compile(r"\.\s*findAll\s*\(\s*\)\s*\.\s*size\s*\(\s*\)")
FIND_ALL_MEMORY_SLICE_RE = re.compile(
    r"\.\s*findAll\s*\(\s*\)(?:[\s\S]{0,160}?)(?:\.\s*limit\s*\(|\.\s*subList\s*\()"
)
ZERO_ARG_FIND_ALL_RE = re.compile(r"\b(\w+)\s*\.\s*findAll\s*\(\s*\)")


def _strip_comments(line: str) -> str:
    code = line.split("//", 1)[0]
    return code.strip()


def check_unbounded_service_queries(
    path: str,
    content: str,
    lines: list[str],
    changed_lines: set[int] | None = None,
    is_test: bool = False,
) -> list[dict[str, Any]]:
    """檢查 Service 實作層是否殘留無界 findAll()、findAll().size() 或記憶體 Top-N 截取。"""
    normalized_path = path.replace("\\", "/")
    filename = os.path.basename(normalized_path)
    is_service_impl = "/Service/Impl/" in normalized_path or filename.endswith("ServiceImpl.java")
    if is_test or not normalized_path.endswith(".java") or not is_service_impl:
        return []

    findings: list[dict[str, Any]] = []
    reported_lines: set[int] = set()

    for match_obj in FIND_ALL_SIZE_RE.finditer(content):
        line_num = content[: match_obj.start()].count("\n") + 1
        if changed_lines is not None and line_num not in changed_lines:
            continue
        reported_lines.add(line_num)
        findings.append(
            make_finding(
                path,
                line_num,
                "HIGH",
                "performance",
                RULE_UNBOUNDED_SERVICE_QUERY,
                "禁止以 findAll().size() 計算總筆數，避免整表實體載入 JVM 記憶體。",
                lines[line_num - 1].strip() if line_num <= len(lines) else match_obj.group(0),
                "增長型資料表呼叫 findAll().size() 會觸發全表掃描與大量物件配置導致 OOM。",
                "請改用 DataAccess / Repository 之 count() 或條件 countBy...()。",
            )
        )

    for match_obj in FIND_ALL_MEMORY_SLICE_RE.finditer(content):
        line_num = content[: match_obj.start()].count("\n") + 1
        if line_num in reported_lines:
            continue
        if changed_lines is not None and line_num not in changed_lines:
            continue
        reported_lines.add(line_num)
        findings.append(
            make_finding(
                path,
                line_num,
                "HIGH",
                "performance",
                RULE_UNBOUNDED_SERVICE_QUERY,
                "禁止先呼叫無界 findAll() 再於記憶體執行 limit/subList 截取。",
                lines[line_num - 1].strip() if line_num <= len(lines) else "findAll()...limit()",
                "在 JVM 記憶體截取 Top-N 仍會將整張資料表讀入記憶體，資料成長後必然惡化。",
                "請將 Pageable / PageRequest.of(0, limit, sort) 下推至資料庫查詢。",
            )
        )

    if filename in BOUNDED_DICTIONARY_FINDALL_REASONS:
        return findings

    for idx, raw_line in enumerate(lines, start=1):
        if idx in reported_lines:
            continue
        if changed_lines is not None and idx not in changed_lines:
            continue
        code = _strip_comments(raw_line)
        if not code or code.startswith("*"):
            continue
        match_obj = ZERO_ARG_FIND_ALL_RE.search(code)
        if not match_obj:
            continue
        findings.append(
            make_finding(
                path,
                idx,
                "HIGH",
                "performance",
                RULE_UNBOUNDED_SERVICE_QUERY,
                f"Service 層呼叫無界 '{match_obj.group(0)}'，增長型資料必須使用分頁或串流分塊查詢。",
                raw_line.strip(),
                "無參數 findAll() 缺乏筆數上限，隨資料累積將引發記憶體暴增與長查詢阻塞。",
                "請改用 Pageable 分頁查詢、游標分批處理；若確屬固定大小系統字典，須經架構審查登記理由。",
            )
        )

    return findings
