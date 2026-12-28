import re
import time
from typing import Any

from check_java_quality import extract_interface_methods
from check_rules import RULE_DEAD_CODE_REPOSITORY
from github_client import gh_get
from repository_call_search import SnapshotRepositorySearch
from review_snapshot import (
    InspectionStatus,
    ReviewSnapshot,
    RuleInspectionResult,
    RuleInspector,
)


def _extract_method_at_line(content: str, line: int) -> str | None:
    for start_line, end_line, method_name, _ in extract_interface_methods(content):
        if start_line <= line <= end_line:
            return method_name
    lines = content.splitlines()
    if 0 < line <= len(lines):
        cleaned = re.sub(r"@\w+(?:\([^)]*\))?", " ", lines[line - 1])
        match = re.search(r"\b(\w+)\s*\(", cleaned)
        return match.group(1) if match else None
    return None


class RepositoryCallInspector(RuleInspector):
    rule_name = RULE_DEAD_CODE_REPOSITORY

    def inspect(self, finding: dict[str, Any], snapshot: ReviewSnapshot) -> RuleInspectionResult:
        path, line = snapshot.parse_location(str(finding.get("location", "")))
        content = snapshot.get_file_content(path)
        method = _extract_method_at_line(content, line) if content else None
        search = SnapshotRepositorySearch(
            snapshot,
            snapshot.repository_getter or gh_get,
            min(snapshot.source_budget.deadline, time.monotonic() + 900),
        )
        method_key = f"{method}@{line}" if method else None
        if method and snapshot.repo_name and snapshot.head_sha:
            search(method, path, declaration_line=line)
        outcome = search.outcomes.get((path, method_key), {}) if method_key else {}
        status = InspectionStatus(outcome.get("status", "INCONCLUSIVE"))
        return RuleInspectionResult(
            status=status,
            rule_name=self.rule_name,
            location=f"{path}:{line}",
            verdict_reason=outcome.get("reason", "缺少方法宣告或固定版本搜尋範圍"),
            verified_snippet="\n".join(
                f"{item['location']}: {item['snippet']}" for item in outcome.get("evidence", [])
            ),
            missing_context=("repository_call_resolution",)
            if status == InspectionStatus.INCONCLUSIVE
            else (),
        )
