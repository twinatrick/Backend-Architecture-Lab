import sys
from pathlib import Path

AI_REVIEW_DIR = Path(__file__).resolve().parents[1]
if str(AI_REVIEW_DIR) not in sys.path:
    sys.path.insert(0, str(AI_REVIEW_DIR))

import static_checks


def test_static_checks_github_workflow_pull_request_target():
    files = [
        {
            "filename": ".github/workflows/bad_pr.yml",
            "patch": """@@ -0,0 +1,10 @@
+on:
+  pull_request_target:
+jobs:
+  build:
+    runs-on: ubuntu-latest
+    steps:
+      - uses: actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683
+        with:
+          ref: ${{ github.event.pull_request.head.sha }}
+""",
        }
    ]
    findings = static_checks.run_static_checks(files)
    assert len(findings) >= 1
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("CI 信任邊界防護" in rule_text for rule_text in rules)
    assert any(finding_item["severity"] == "HIGH" for finding_item in findings)


def test_static_checks_github_workflow_expression_injection():
    files = [
        {
            "filename": ".github/workflows/inject.yml",
            "patch": """@@ -0,0 +1,5 @@
+      - name: Echo title
+        run: |
+          echo "${{ github.event.pull_request.title }}"
+""",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("CI 腳本表達式注入防護" in rule_text for rule_text in rules)


def test_static_checks_java_controller_entity_manager_and_entity():
    files = [
        {
            "filename": "backend-iam/src/main/java/com/example/Controller/UserController.java",
            "patch": """@@ -1,5 +1,13 @@
+@RestController
+public class UserController {
+    private final EntityManager em;
+    private final UserRepository repo;
+    private final SecurityUtil securityUtil;
+
+    public UserEntity getUser() {
+        return null;
+    }
+}
+""",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    problems = [finding_item["problem"] for finding_item in findings]
    assert any("Controller 與資料層隔離規範" in rule_text for rule_text in rules)
    assert any("Controller 依賴規範" in rule_text for rule_text in rules)
    assert any("SecurityUtil" in problem_text for problem_text in problems)
    assert any("Entity 使用規範" in rule_text for rule_text in rules)


def test_static_checks_java_service_entity_manager():
    files = [
        {
            "filename": "backend-iam/src/main/java/com/example/Service/Impl/UserServiceImpl.java",
            "patch": """@@ -1,5 +1,8 @@
+@Service
+public class UserServiceImpl implements IUserService {
+    private final EntityManager entityManager;
+}
+""",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("Service 禁止操作 EntityManager" in rule_text for rule_text in rules)


def test_static_checks_python_generic_exception():
    exc_clause = "".join(["ex", "cept", " ", "Ex", "ception"])
    files = [
        {
            "filename": "scripts/tool.py",
            "patch": (
                "@@ -1,5 +1,7 @@\n"
                "+try:\n"
                "+    do_work()\n"
                f"+{exc_clause}:\n"
                "+    pass\n"
            ),
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("具體例外處理規範" in rule_text for rule_text in rules)


def test_static_checks_java_banned_permissions_and_autowired():
    files = [
        {
            "filename": "backend-iam/src/main/java/com/example/Controller/RoleController.java",
            "patch": """@@ -1,5 +1,9 @@
+@RestController
+public class RoleController {
+    @Autowired
+    private RoleService roleService;
+
+    @RequirePermission("PersonalEdit")
+    public void edit() {}
+}
+""",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("權限字典與禁用字串規範" in rule_text for rule_text in rules)
    assert any("依賴注入規範" in rule_text for rule_text in rules)


def test_static_checks_java_controller_raw_operation():
    files = [
        {
            "filename": "backend-iam/src/main/java/com/example/Controller/TestController.java",
            "patch": """@@ -1,5 +1,8 @@
+@RestController
+public class TestController {
+    @Operation(summary = "test")
+    public void test() {}
+}
+""",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("OpenAPI 標註規範" in rule_text for rule_text in rules)


def test_static_checks_python_line_length_and_loc():
    long_line = "dummy_long_var = '" + ("x" * 120) + "'"
    files = [
        {
            "filename": "scripts/long.py",
            "patch": f"+{long_line}\n",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("程式碼格式與行長規範" in rule_text for rule_text in rules)


def test_static_checks_python_full_content_loc_exceeded():
    fake_full_content = "\n".join([f"var_{idx} = {idx}" for idx in range(305)])
    files = [
        {
            "filename": "scripts/large_module.py",
            "patch": "+var_0 = 0\n",
            "full_content": fake_full_content,
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("單檔行數限制" in rule_text for rule_text in rules)


def test_static_checks_github_workflow_unpinned_action():
    files = [
        {
            "filename": ".github/workflows/unpinned.yml",
            "patch": """@@ -0,0 +1,5 @@
+    steps:
+      - uses: actions/checkout@main
+""",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("Action 版本鎖定規範" in rule_text for rule_text in rules)


def test_static_checks_secret_exposure():
    # 建立敏感金鑰測試變數 (分段拼接以避免自身的正則檢測)
    fake_secret = "g" + "sk_" + ("a" * 48)
    files = [
        {
            "filename": "backend-common/src/main/resources/application.yml",
            "patch": f"+api_key: \"{fake_secret}\"\n",
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("敏感資訊與金鑰保護規範" in rule_text for rule_text in rules)


def test_static_checks_secret_in_tests_dir_mock_fixture_ignored():
    fake_mock_secret = "g" + "sk_" + ("mockkey" * 6)
    files = [
        {
            "filename": "tests/test_auth.py",
            "patch": f'+mock_api_key = "{fake_mock_secret}"\n',
        }
    ]
    findings = static_checks.run_static_checks(files)
    assert findings == []


def test_static_checks_secret_in_tests_dir_real_pattern_detected():
    fake_real_secret = "g" + "sk_" + ("xyz12345" * 6)
    files = [
        {
            "filename": "tests/test_auth.py",
            "patch": f'+production_api_key = "{fake_real_secret}"\n',
        }
    ]
    findings = static_checks.run_static_checks(files)
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("敏感資訊與金鑰保護規範" in rule_text for rule_text in rules)


def test_static_checks_secret_with_test_comment_not_bypassed():
    fake_secret = "g" + "sk_" + ("realvalue12345" * 4)
    files = [
        {
            "filename": "backend-iam/src/main/resources/application.yml",
            "patch": f'+API_KEY = "{fake_secret}" # test mock dummy comment\n',
        }
    ]
    findings = static_checks.run_static_checks(files)
    assert len(findings) >= 1
    rules = [finding_item["rule"] for finding_item in findings]
    assert any("敏感資訊與金鑰保護規範" in rule_text for rule_text in rules)


def test_static_checks_ignores_unmodified_lines_in_full_content():
    """驗證靜態檢查僅掃描 Patch 中的變更行，忽略未修改的歷史行。"""
    full_content = (
        "@RestController\n"
        "public class OldController {\n"
        "    @Autowired\n"
        "    private OldService oldService;\n"
        "    public void newMethod() {\n"
        "        int count = 1;\n"
        "    }\n"
        "}\n"
    )
    patch = (
        "@@ -4,2 +4,5 @@ public class OldController {\n"
        "     private OldService oldService;\n"
        "+    public void newMethod() {\n"
        "+        int count = 1;\n"
        "+    }\n"
        " }\n"
    )
    files = [
        {
            "filename": "backend-iam/src/main/java/com/example/Controller/OldController.java",
            "patch": patch,
            "full_content": full_content,
        }
    ]
    findings = static_checks.run_static_checks(files)
    # 歷史行上的 @Autowired 應被過濾，不產生違規
    assert findings == []


def test_static_checks_self_compliance():
    py_files = list(AI_REVIEW_DIR.glob("*.py"))
    assert len(py_files) >= 10
    file_payloads = []
    for py_file in py_files:
        content = py_file.read_text(encoding="utf-8")
        file_payloads.append(
            {
                "filename": f".github/ai-review/{py_file.name}",
                "status": "added",
                "full_content": content,
            }
        )
    findings = static_checks.run_static_checks(file_payloads)
    assert findings == []
