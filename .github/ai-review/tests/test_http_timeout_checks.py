import sys
from pathlib import Path

AI_REVIEW_DIR = Path(__file__).resolve().parents[1]
if str(AI_REVIEW_DIR) not in sys.path:
    sys.path.insert(0, str(AI_REVIEW_DIR))

import static_checks


def test_rejects_unbounded_http_clients_in_production_java() -> None:
    content = (
        "package com.example.BackendArchitectureLab.Config;\n"
        "public class BadHttpClients {\n"
        "    Object a() { return new RestTemplate(); }\n"
        "    Object b() { return HttpClient.newHttpClient(); }\n"
        "    Object c() { return WebClient.create(\"http://localhost\"); }\n"
        "    Object d(URL target) throws Exception { return target.openConnection(); }\n"
        "}\n"
    )
    files = [
        {
            "filename": "backend-common/src/main/java/com/example/Config/BadHttpClients.java",
            "status": "added",
            "full_content": content,
        }
    ]
    findings = static_checks.run_static_checks(files)
    timeout_findings = [
        item for item in findings if "外部 HTTP 客戶端與跨服務呼叫逾時預算規範" in item["rule"]
    ]
    assert len(timeout_findings) == 4
    assert all(item["severity"] == "HIGH" for item in timeout_findings)


def test_allows_bounded_http_clients_and_test_files() -> None:
    bounded_prod = (
        "package com.example.BackendArchitectureLab.Util;\n"
        "public class BoundedHttp {\n"
        "    Object a(ClientHttpRequestFactory factory) { return new RestTemplate(factory); }\n"
        "    Object b() {\n"
        "        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();\n"
        "    }\n"
        "    void c(HttpURLConnection conn, URL target) throws Exception {\n"
        "        HttpURLConnection active = (HttpURLConnection) target.openConnection();\n"
        "        active.setConnectTimeout(5000);\n"
        "        active.setReadTimeout(15000);\n"
        "    }\n"
        "}\n"
    )
    test_file = (
        "package com.example.BackendArchitectureLab.Util;\n"
        "public class HttpTest {\n"
        "    Object a() { return new RestTemplate(); }\n"
        "}\n"
    )
    files = [
        {
            "filename": "backend-common/src/main/java/com/example/Util/BoundedHttp.java",
            "status": "added",
            "full_content": bounded_prod,
        },
        {
            "filename": "backend-common/src/test/java/com/example/Util/HttpTest.java",
            "status": "added",
            "full_content": test_file,
        },
    ]
    findings = static_checks.run_static_checks(files)
    timeout_findings = [
        item for item in findings if "外部 HTTP 客戶端與跨服務呼叫逾時預算規範" in item["rule"]
    ]
    assert timeout_findings == []
