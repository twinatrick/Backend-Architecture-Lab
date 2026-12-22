import re
from typing import Any

from check_rules import RULE_EXTERNAL_HTTP_TIMEOUT, make_finding

BARE_REST_TEMPLATE_RE = re.compile(r"\bnew\s+RestTemplate\s*\(\s*\)")
BARE_HTTP_CLIENT_RE = re.compile(r"\bHttpClient\s*\.\s*newHttpClient\s*\(\s*\)")
BARE_WEB_CLIENT_RE = re.compile(r"\bWebClient\s*\.\s*create\s*\(")
OPEN_CONNECTION_RE = re.compile(r"\.\s*openConnection\s*\(\s*\)")


def check_unbounded_http_clients(
    path: str,
    content: str,
    lines: list[str],
    changed_lines: set[int] | None = None,
    is_test: bool = False,
) -> list[dict[str, Any]]:
    """檢查生產 Java 程式碼是否建立未設定逾時之外部 HTTP 客戶端。"""
    if is_test:
        return []

    findings: list[dict[str, Any]] = []
    has_url_timeouts = (
        "setConnectTimeout(" in content and "setReadTimeout(" in content
    )

    for line_no, raw_line in enumerate(lines, start=1):
        if changed_lines is not None and line_no not in changed_lines:
            continue
        clean_line = re.sub(r"//.*$", "", raw_line.lstrip("+- "))
        if not clean_line.strip() or clean_line.strip().startswith("*"):
            continue

        if BARE_REST_TEMPLATE_RE.search(clean_line):
            findings.append(make_finding(
                path, line_no, "HIGH", "RESILIENCE",
                RULE_EXTERNAL_HTTP_TIMEOUT,
                "禁止使用無逾時配置的 `new RestTemplate()`",
                raw_line.strip(),
                "預設無界 socket read/connect timeout 會在下游卡死時耗盡執行緒池",
                "改注入明確設定 connectTimeout 與 readTimeout 之 ClientHttpRequestFactory",
            ))
        if BARE_HTTP_CLIENT_RE.search(clean_line):
            findings.append(make_finding(
                path, line_no, "HIGH", "RESILIENCE",
                RULE_EXTERNAL_HTTP_TIMEOUT,
                "禁止使用無逾時配置的 `HttpClient.newHttpClient()`",
                raw_line.strip(),
                "未設定 connectTimeout 與 HttpRequest.timeout 將造成外部連線無限阻塞",
                "改用 `HttpClient.newBuilder().connectTimeout(...)` 搭配 `HttpRequest.timeout(...)`",
            ))
        if BARE_WEB_CLIENT_RE.search(clean_line):
            findings.append(make_finding(
                path, line_no, "HIGH", "RESILIENCE",
                RULE_EXTERNAL_HTTP_TIMEOUT,
                "禁止使用無底層連線逾時的 `WebClient.create(...)`",
                raw_line.strip(),
                "預設 Reactor Netty HttpClient 無 connect/response timeout 保護",
                "改用 `WebClient.builder()` 搭配具逾時的 `ReactorClientHttpConnector`",
            ))
        if OPEN_CONNECTION_RE.search(clean_line) and not has_url_timeouts:
            findings.append(make_finding(
                path, line_no, "HIGH", "RESILIENCE",
                RULE_EXTERNAL_HTTP_TIMEOUT,
                "`openConnection()` 缺少顯式 `setConnectTimeout` 與 `setReadTimeout` 設定",
                raw_line.strip(),
                "JDK HttpURLConnection 預設逾時為 0（無限等待），外部來源掛起將阻塞排程或請求",
                "於發送請求前顯式呼叫 `setConnectTimeout(...)` 與 `setReadTimeout(...)`",
            ))

    return findings
