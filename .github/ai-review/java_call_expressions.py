"""受限 Java 常值、Spring Data 靜態工廠型別推論與無歧義介面多載簽名解析。"""

import re
from dataclasses import dataclass
from typing import Any

from check_rules import JPA_BUILTIN_METHODS

INHERITED_REPOSITORY_METHODS = JPA_BUILTIN_METHODS | {
    "saveAllAndFlush",
    "deleteAllByIdInBatch",
    "findBy",
    "findOne",
    "exists",
}

EXPECTED_SPRING_DATA_PARENTS: dict[str, str] = {
    "JpaRepository": "org.springframework.data.jpa.repository.JpaRepository",
    "CrudRepository": "org.springframework.data.repository.CrudRepository",
    "JpaSpecificationExecutor": (
        "org.springframework.data.jpa.repository.JpaSpecificationExecutor"
    ),
    "PagingAndSortingRepository": (
        "org.springframework.data.repository.PagingAndSortingRepository"
    ),
}

KNOWN_ASSIGNABLE_TYPES: dict[str, frozenset[str]] = {
    "org.springframework.data.domain.Pageable": frozenset(
        {"org.springframework.data.domain.PageRequest"}
    ),
}


@dataclass(frozen=True)
class InterfaceMethodSignature:
    start_line: int
    end_line: int
    arity: int
    raw_declaration: str
    parameter_types: tuple[str, ...]


def is_assignable_argument_type(actual: str | None, required: str) -> bool:
    """僅納入明確無歧義的子型別契約（List -> Collection、PageRequest -> Pageable）。"""
    if actual == required:
        return True
    if actual is None:
        return False
    if actual in KNOWN_ASSIGNABLE_TYPES.get(required, frozenset()):
        return True
    list_match = re.fullmatch(r"java\.util\.List<([^<>?]+)>", actual)
    return bool(list_match and required == f"java.util.Collection<{list_match.group(1)}>")


def infer_whitelisted_expression_type(
    expression: str,
    imports: dict[str, str],
    split_params_fn: Any,
) -> str | None:
    """僅推論無副作用基本常值與明確匯入之 Spring Data 分頁／排序靜態工廠型別。"""
    text = expression.strip()
    if not text or text == "null":
        return None
    if re.fullmatch(r'"[ \t]*"', text):
        return "java.lang.String"
    if text in ("true", "false"):
        return "boolean"
    if re.fullmatch(r"\d+", text):
        return "int"
    if re.fullmatch(r"\d+[lL]", text):
        return "long"

    factory_match = re.fullmatch(r"([A-Z]\w*)\s*\.\s*([a-z]\w*)\s*\((.*)\)", text, re.DOTALL)
    if not factory_match:
        return None
    class_name, factory_method, raw_inner = factory_match.groups()
    inner_args = split_params_fn(raw_inner)
    if inner_args is None or any(not item for item in inner_args):
        return None

    imported = imports.get(class_name)
    if (
        class_name == "PageRequest"
        and factory_method == "of"
        and imported == "org.springframework.data.domain.PageRequest"
        and len(inner_args) in (2, 3)
    ):
        return "org.springframework.data.domain.PageRequest"
    if (
        class_name == "Pageable"
        and imported == "org.springframework.data.domain.Pageable"
        and (
            (factory_method == "ofSize" and len(inner_args) == 1)
            or (factory_method == "unpaged" and len(inner_args) == 0)
        )
    ):
        return "org.springframework.data.domain.Pageable"
    if (
        class_name == "Sort"
        and imported == "org.springframework.data.domain.Sort"
        and (
            (factory_method == "by" and len(inner_args) >= 1)
            or (factory_method == "unsorted" and len(inner_args) == 0)
        )
    ):
        return "org.springframework.data.domain.Sort"
    return None


def _blank_annotations_preserving_lines(code: str) -> str:
    return re.sub(
        r"@\w+(?:\([^)]*\))?",
        lambda item: "".join("\n" if char == "\n" else " " for char in item.group(0)),
        code,
    )


def extract_target_signatures(
    model: Any,
    method: str,
    canonical_type_fn: Any,
    split_params_fn: Any,
) -> list[InterfaceMethodSignature] | None:
    """擷取介面中某方法名稱之全部明確抽象宣告；含不支援語法或重複擦除簽名時回傳 None。"""
    if (
        not model.complete
        or method in INHERITED_REPOSITORY_METHODS
        or "@Override" in model.code
        or re.search(r"\bimport\s+[\w.]+\.\*|\binterface\s+\w+\s*<", model.code)
        or not re.search(r"\binterface\s+" + re.escape(model.name) + r"\b", model.code)
    ):
        return None

    parents = re.search(r"\binterface\s+\w+[^\{]*\bextends\s+([^\{]+)", model.code)
    if parents:
        parent_types = split_params_fn(parents.group(1))
        if parent_types is None:
            return None
        for item in parent_types:
            parent_match = re.fullmatch(r"\s*(\w+)\s*<[^<>]+>\s*", item)
            if (
                not parent_match
                or parent_match.group(1) not in EXPECTED_SPRING_DATA_PARENTS
                or model.imports.get(parent_match.group(1))
                != EXPECTED_SPRING_DATA_PARENTS[parent_match.group(1)]
            ):
                return None

    masked_code = _blank_annotations_preserving_lines(model.code)
    candidates = list(re.finditer(rf"\b{re.escape(method)}\s*\(([^()]*)\)\s*;", masked_code))
    total_occurrences = len(re.findall(rf"\b{re.escape(method)}\s*\(", masked_code))
    if not candidates or total_occurrences != len(candidates):
        return None

    signatures: list[InterfaceMethodSignature] = []
    seen_param_tuples: set[tuple[str, ...]] = set()
    for candidate in candidates:
        prev_boundary = max(
            masked_code.rfind(";", 0, candidate.start()),
            masked_code.rfind("{", 0, candidate.start()),
        )
        prefix_segment = masked_code[prev_boundary + 1 : candidate.start()]
        if re.search(
            r"(?:^|\s)<\w+(?:\s+extends\s+[^>]+)?>|\b(?:default|static)\b",
            prefix_segment,
        ):
            return None
        if model.depth[candidate.start()] != 1:
            return None
        params = split_params_fn(candidate.group(1))
        if params is None or any("..." in param for param in params):
            return None
        resolved_types = [canonical_type_fn(model, param) for param in params]
        if any(item is None for item in resolved_types):
            return None
        param_tuple = tuple(item for item in resolved_types if item is not None)
        if param_tuple in seen_param_tuples:
            return None
        seen_param_tuples.add(param_tuple)

        raw_segment = model.code[prev_boundary + 1 : candidate.end()]
        leading_ws_len = len(raw_segment) - len(raw_segment.lstrip())
        first_pos = prev_boundary + 1 + leading_ws_len
        start_line = model.code.count("\n", 0, first_pos) + 1
        end_line = model.code.count("\n", 0, candidate.end()) + 1
        signatures.append(
            InterfaceMethodSignature(
                start_line=start_line,
                end_line=end_line,
                arity=len(params),
                raw_declaration=candidate.group(0),
                parameter_types=param_tuple,
            )
        )
    return signatures


def select_target_signatures(
    signatures: list[InterfaceMethodSignature] | None,
    declaration_line: int | None,
) -> list[InterfaceMethodSignature] | None:
    """未指定行號時回傳全部重載簽名；指定行號時精確選取包含該行號之唯一宣告。"""
    if not signatures:
        return None
    if declaration_line is None:
        return signatures
    matched = [sig for sig in signatures if sig.start_line <= declaration_line <= sig.end_line]
    return matched if len(matched) == 1 else None
