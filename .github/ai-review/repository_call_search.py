import re
import time
from typing import Any

import requests
from check_rules import SERVICE_MODULES, SHARED_JAVA_MODULES
from java_call_expressions import select_target_signatures
from java_call_model import (
    JavaCallModel,
    parse_java_calls,
    resolved_overload_calls,
    target_signatures,
)
from review_snapshot import ReviewSnapshot


def _normalize_repo_path(path: str) -> str:
    return path.replace("\\", "/").lstrip("./")


def _scope_paths_for_repository(repository_path: str, all_paths: list[str]) -> list[str]:
    """獨立微服務私有 Repository 僅能被同一微服務（及共用模組型別空間）解析。"""
    normalized = _normalize_repo_path(repository_path)
    top_module = normalized.split("/", 1)[0]
    if top_module not in SERVICE_MODULES:
        return all_paths
    allowed_prefixes = tuple(f"{mod}/" for mod in (top_module, *SHARED_JAVA_MODULES))
    return [
        candidate
        for candidate in all_paths
        if _normalize_repo_path(candidate).startswith(allowed_prefixes)
    ]


class SnapshotRepositorySearch:
    """以固定版本生產來源查證接收者；支援微服務模組邊界與無歧義多載簽名。"""

    def __init__(
        self,
        snapshot: ReviewSnapshot,
        getter: Any,
        deadline: float | None = None,
    ) -> None:
        resolved_deadline = time.monotonic() + 900 if deadline is None else deadline
        self.snapshot, self.getter, self.deadline = snapshot, getter, resolved_deadline
        self.paths: list[str] | None = None
        self.tree_attempted = False
        self.unknown_sources = False
        self.outcomes: dict[tuple[str, str], dict[str, Any]] = {}

    @property
    def incomplete(self) -> set[str]:
        return {
            path
            for (path, _), result in self.outcomes.items()
            if result["status"] == "INCONCLUSIVE"
        }

    def _load_tree(self) -> list[str] | None:
        if time.monotonic() >= self.deadline:
            return None
        if self.paths is not None:
            return self.paths
        if self.tree_attempted:
            return None
        self.tree_attempted = True
        tree = self.getter(
            f"https://api.github.com/repos/{self.snapshot.repo_name}/git/trees/"
            f"{self.snapshot.head_sha}",
            params={"recursive": "1"},
        )
        if not isinstance(tree, dict) or tree.get("truncated") is not False:
            return None
        entries = tree.get("tree")
        if not isinstance(entries, list) or any(not isinstance(item, dict) for item in entries):
            return None
        self.unknown_sources = any(
            item.get("type") == "commit"
            or (
                isinstance(item.get("path"), str)
                and item["path"].endswith((".kt", ".scala", ".groovy"))
                and "/src/test/" not in "/" + item["path"]
            )
            for item in entries
        )
        self.paths = [
            item["path"]
            for item in entries
            if item.get("type") == "blob"
            and isinstance(item.get("path"), str)
            and item["path"].endswith(".java")
        ]
        return self.paths

    def _model(self, path: str) -> JavaCallModel | None:
        content = self.snapshot.get_file_content(path)
        if not content:
            return None
        key = ("java_calls", self.snapshot.repo_name, self.snapshot.head_sha, path)
        return self.snapshot.source_budget.parse_once(key, lambda: parse_java_calls(content))

    def __call__(
        self,
        method_name: str,
        repository_path: str,
        declaration_line: int | None = None,
    ) -> list[str]:
        method_key = (
            method_name if declaration_line is None else f"{method_name}@{declaration_line}"
        )
        key = (repository_path, method_key)
        if key in self.outcomes:
            return list(self.outcomes[key]["callers"])
        outcome: dict[str, Any] = {
            "status": "INCONCLUSIVE",
            "callers": [],
            "evidence": [],
            "reason": "必要生產來源、方法簽名或符號解析尚未完整",
        }
        self.outcomes[key] = outcome
        try:
            target = self._model(repository_path)
            all_sigs = target_signatures(target, method_name) if target else None
            selected_sigs = select_target_signatures(all_sigs, declaration_line)
            all_paths = self._load_tree()
            if (
                target is None
                or all_sigs is None
                or selected_sigs is None
                or all_paths is None
                or repository_path not in all_paths
            ):
                return []

            scoped_paths = _scope_paths_for_repository(repository_path, all_paths)
            outcome["excluded_test_sources"] = [
                path for path in scoped_paths if "/src/test/" in "/" + path
            ]
            suffix = target.qualified_name.replace(".", "/") + ".java"
            if sum(path.endswith("/" + suffix) for path in scoped_paths) > 1:
                return []

            all_overload_types = tuple(sig.parameter_types for sig in all_sigs)
            callers_by_sig: dict[tuple[str, ...], list[str]] = {
                sig.parameter_types: [] for sig in selected_sigs
            }
            evidence_items: list[dict[str, str]] = []

            stem = target.name.removesuffix("Repository")
            ordered = sorted(
                scoped_paths,
                key=lambda path: (
                    stem not in path.rsplit("/", 1)[-1],
                    self.snapshot.find_file_entry(path) is None,
                    path,
                ),
            )
            complete = not self.unknown_sources
            for path in ordered:
                if path == repository_path or "/src/test/" in "/" + path:
                    continue
                if "/src/main/java/" not in "/" + path:
                    complete = False
                    continue
                if time.monotonic() >= self.deadline:
                    return []
                model = self._model(path)
                if model is None:
                    complete = False
                    if not self.snapshot.can_fetch_more():
                        return []
                    continue

                proven_in_file = 0
                selected_set = {sig.parameter_types for sig in selected_sigs}
                for sig in all_sigs:
                    calls = resolved_overload_calls(
                        model,
                        target,
                        method_name,
                        sig.parameter_types,
                        all_overload_types,
                    )
                    proven_in_file += len(calls)
                    if (
                        calls
                        and sig.parameter_types in selected_set
                        and not callers_by_sig[sig.parameter_types]
                    ):
                        callers_by_sig[sig.parameter_types].append(path)
                        evidence_items.extend(
                            {"location": f"{path}:{line}", "snippet": snippet}
                            for line, snippet in calls
                        )

                if all(bool(callers_by_sig[sig.parameter_types]) for sig in selected_sigs):
                    if time.monotonic() >= self.deadline:
                        return []
                    unique_callers = list(
                        dict.fromkeys(
                            caller
                            for sig in selected_sigs
                            for caller in callers_by_sig[sig.parameter_types]
                        )
                    )
                    outcome.update(
                        status="COMPLIANT",
                        callers=unique_callers,
                        reason="已確認生產程式中有無歧義靜態呼叫；未推論入口可達性",
                        evidence=evidence_items,
                    )
                    return unique_callers

                name_hits = len(re.findall(rf"\b{re.escape(method_name)}\b", model.code))
                if (
                    not model.complete
                    or name_hits > proven_in_file
                    or re.search(r"\b(?:reflect|invoke|getMethod)\b", model.code)
                ):
                    complete = False

            entrypoint = re.search(
                r"@(?:EventListener|Scheduled|Bean|RequestMapping|GetMapping|PostMapping|"
                r"RepositoryRestResource|RestResource)\b",
                target.code,
            )
            if (
                complete
                and "/src/main/java/" in "/" + repository_path
                and repository_path.endswith("Repository.java")
                and not entrypoint
            ):
                outcome.update(
                    status="VIOLATION",
                    reason="完整已辨識生產來源中未找到靜態呼叫；不等於執行時不可達",
                )
            return []
        except (requests.RequestException, ValueError, KeyError):
            outcome["reason"] = "固定版本讀取或解析失敗，未形成完整證明"
            return []
