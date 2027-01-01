"""有限 Java 呼叫解析；未支援的語法只限制證明能力，不猜測符號歸屬。"""

import re
from dataclasses import dataclass

from java_call_expressions import (
    INHERITED_REPOSITORY_METHODS,
    InterfaceMethodSignature,
    extract_target_signatures,
    infer_whitelisted_expression_type,
    is_assignable_argument_type,
)
from java_code_analyzer import METHOD_HEADER_RE, strip_comments_and_strings

INHERITED_METHODS = INHERITED_REPOSITORY_METHODS


@dataclass(frozen=True)
class JavaCallModel:
    code: str
    package: str
    name: str
    imports: dict[str, str]
    depth: tuple[int, ...]
    complete: bool

    @property
    def qualified_name(self) -> str:
        return f"{self.package}.{self.name}" if self.package else self.name


def parse_java_calls(content: str) -> JavaCallModel:
    code, complete = strip_comments_and_strings(content, allow_text_blocks=True)
    if "\\u" in content:
        complete = False
    package_match = re.search(r"\bpackage\s+([\w.]+)\s*;", code)
    types = list(re.finditer(r"\b(class|interface|record|enum)\s+(\w+)", code))
    imports: dict[str, str] = {}
    for match in re.finditer(r"\bimport\s+(?!static\b)([\w.]+)\s*;", code):
        qualified = match.group(1)
        simple = qualified.rsplit(".", 1)[-1]
        if simple in imports and imports[simple] != qualified:
            complete = False
        imports[simple] = qualified
    depth: list[int] = []
    level = 0
    for char in code:
        depth.append(level)
        level += (char == "{") - (char == "}")
        if level < 0:
            complete = False
    complete = complete and level == 0 and len(types) == 1
    return JavaCallModel(
        code,
        package_match.group(1) if package_match else "",
        types[0].group(2) if types else "",
        imports,
        tuple(depth),
        complete,
    )


def split_parameters(text: str) -> list[str] | None:
    """只分割平衡括號／泛型；無法完整辨識時拒絕使用參數個數作證。"""
    pieces: list[str] = []
    stack: list[str] = []
    start = 0
    pairs = {")": "(", "]": "[", "}": "{", ">": "<"}
    for index, char in enumerate(text):
        if char in "([{<":
            stack.append(char)
        elif char in ")]}>":
            if not stack or stack.pop() != pairs[char]:
                return None
        elif char == "," and not stack:
            pieces.append(text[start:index].strip())
            start = index + 1
    if stack:
        return None
    pieces.append(text[start:].strip())
    return pieces if text.strip() else []


def canonical_type(model: JavaCallModel, declaration: str) -> str | None:
    declaration = re.sub(r"@\w+(?:\([^)]*\))?\s*|\bfinal\s+", "", declaration).strip()
    match = re.fullmatch(r"([\w.]+(?:<[^<>]+>)?)\s+\w+", declaration)
    if not match:
        return None
    text = match.group(1)
    if "?" in text or "..." in text:
        return None

    def qualify(item: re.Match[str]) -> str:
        name = item.group(0)
        if name in ("int", "long", "boolean", "double", "float", "byte", "short", "char"):
            return name
        if "." in name:
            return name
        if name in model.imports:
            return model.imports[name]
        if name in ("String", "Integer", "Long", "Boolean", "Object"):
            return "java.lang." + name
        return model.imports.get(name, model.package + "." + name)

    return re.sub(r"[A-Za-z_][\w.]*", qualify, text).replace(" ", "")


def target_signatures(model: JavaCallModel, method: str) -> list[InterfaceMethodSignature] | None:
    """擷取介面中某方法名之所有抽象簽名（支援無歧義重載逐簽名查證）。"""
    return extract_target_signatures(model, method, canonical_type, split_parameters)


def target_signature(model: JavaCallModel, method: str) -> tuple[int, str, tuple[str, ...]] | None:
    """單一唯一宣告捷徑；多載、覆寫及未知繼承契約回傳 None。"""
    sigs = target_signatures(model, method)
    if sigs is None or len(sigs) != 1:
        return None
    only = sigs[0]
    return only.arity, only.raw_declaration, only.parameter_types


def argument_type_matches(actual: str | None, required: str) -> bool:
    """僅納入明確無歧義的子型別契約（List -> Collection、PageRequest -> Pageable）。"""
    return is_assignable_argument_type(actual, required)


def local_argument_matches(
    model: JavaCallModel, body_start: int, offset: int, name: str, required: str
) -> bool:
    """只接受方法直接區塊已初始化的顯式型別，不猜 var／分支賦值／閉包作用域。"""
    prefix = model.code[body_start:offset]
    if re.search(r"\b(?:try|catch|finally|class|record)\b|->", prefix):
        return False
    declarations = list(
        re.finditer(rf"(?<![\w.])(?:final\s+)?([\w.]+(?:<[^<>;{{}}]+>)?)\s+{name}\s*=", prefix)
    )
    if len(declarations) != 1:
        return False
    declaration = declarations[0]
    absolute = body_start + declaration.start()
    if model.depth[absolute] != 2:
        return False
    boundary = prefix[: declaration.start()].rstrip()
    if boundary and boundary[-1] not in ";{}":
        return False
    actual = canonical_type(model, f"{declaration.group(1)} {name}")
    if not argument_type_matches(actual, required):
        return False
    end = prefix.find(";", declaration.end())
    if end < 0 or not prefix[declaration.end() : end].strip():
        return False
    initializer = prefix[declaration.end() : end]
    if re.search(rf"\b{name}\b|[{{}}]", initializer):
        return False
    remainder = prefix[end + 1 :]
    return not bool(
        re.search(rf"\b{name}\s*(?:[+*/%&|^\-]?=(?!=)|\+\+|--)|\b\w+\s+{name}\b", remainder)
    )


def arguments_match(
    model: JavaCallModel, offset: int, args: list[str], expected: tuple[str, ...]
) -> bool:
    """接受方法參數、直接區塊顯式局部變數，以及無副作用常值與明確匯入之白名單靜態工廠。"""
    headers = [
        item
        for item in METHOD_HEADER_RE.finditer(model.code)
        if item.end() <= offset and model.depth[item.start()] == 1
    ]
    if not headers:
        return False
    header = headers[-1]
    generic_hdr = (
        r"\b(?:public|protected|private|default)\s+"
        r"(?:(?:static|final|synchronized|abstract)\s+)*<"
    )
    if re.search(generic_hdr, header.group(0)):
        return False
    if any(model.depth[idx] == 2 and model.code[idx] == "}" for idx in range(header.end(), offset)):
        return False
    parameters = split_parameters(header.group(3))
    if parameters is None:
        return False
    by_name = {param.split()[-1]: canonical_type(model, param) for param in parameters}
    for arg, required in zip(args, expected, strict=True):
        if re.fullmatch(r"[A-Za-z_]\w*", arg) and arg not in ("true", "false", "null"):
            if arg not in by_name:
                if not local_argument_matches(model, header.end(), offset, arg, required):
                    return False
                continue
            if not argument_type_matches(by_name[arg], required):
                return False
            prefix = model.code[header.end() : offset]
            if re.search(rf"\b{arg}\s*=(?!=)|\b\w+\s+{arg}\b|\b{arg}\s*->", prefix):
                return False
            continue
        expr_type = infer_whitelisted_expression_type(arg, model.imports, split_parameters)
        if not argument_type_matches(expr_type, required):
            return False
    return True


def resolved_overload_calls(
    model: JavaCallModel,
    target: JavaCallModel,
    method: str,
    target_types: tuple[str, ...],
    all_overload_types: tuple[tuple[str, ...], ...],
) -> list[tuple[int, str]]:
    """只接受無遮蔽欄位接收者，且呼叫引數唯一匹配目標簽名、不與同介面其他重載同時相容。"""
    if not model.complete or not target.complete:
        return []
    unsafe_cls = (
        r"\bextends\b|\bimport\s+[\w.]+\.\*|\bnew\b[^;{}]*\{"
        r"|\b(?:class|interface|record)\s+\w+\s*<"
    )
    if re.search(unsafe_cls, model.code):
        return []
    fields = list(
        re.finditer(
            r"\b(?:private|protected|public)\s+(?:final\s+)?(\w+)\s+(\w+)\s*;",
            model.code,
        )
    )
    other_overloads = [cand for cand in all_overload_types if cand != target_types]
    found: list[tuple[int, str]] = []
    for field in fields:
        simple, receiver = field.groups()
        qualified = model.imports.get(simple, f"{model.package}.{simple}")
        if qualified != target.qualified_name or model.depth[field.start()] != 1:
            continue
        remainder = (
            model.code[: field.start()] + " " * len(field.group(0)) + model.code[field.end() :]
        )
        declarations = re.findall(rf"\b([\w<>\[\].?]+)\s+{receiver}\b", remainder)
        non_types = {"return", "throw", "yield", "case", "new", "else"}
        if any(item not in non_types for item in declarations) or re.search(
            rf"\b{receiver}\s*=(?!=)", remainder
        ):
            continue
        pattern = re.compile(
            rf"(?<![\w.])(?:this\s*\.\s*)?{receiver}\s*\.\s*{re.escape(method)}\s*\("
        )
        for call in pattern.finditer(model.code):
            start, level, end = call.end(), 1, call.end()
            while end < len(model.code) and level:
                level += (model.code[end] == "(") - (model.code[end] == ")")
                end += 1
            args = split_parameters(model.code[start : end - 1]) if level == 0 else None
            if args is None or len(args) != len(target_types):
                continue
            if not arguments_match(model, call.start(), args, target_types):
                continue
            if any(
                len(other) == len(args) and arguments_match(model, call.start(), args, other)
                for other in other_overloads
            ):
                continue
            line = model.code.count("\n", 0, call.start()) + 1
            found.append((line, model.code[call.start() : end].strip()))
    return found


def resolved_calls(
    model: JavaCallModel, target: JavaCallModel, method: str, types: tuple[str, ...]
) -> list[tuple[int, str]]:
    """單一目標簽名解析捷徑。"""
    return resolved_overload_calls(model, target, method, types, (types,))
