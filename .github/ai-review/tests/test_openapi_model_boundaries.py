import sys
from pathlib import Path

import pytest

AI_REVIEW_DIR = Path(__file__).resolve().parents[1]
if str(AI_REVIEW_DIR) not in sys.path:
    sys.path.insert(0, str(AI_REVIEW_DIR))

import check_openapi_dto as dto_checker
import check_openapi_models as models


def write_java(root, path, code):
    target = root / "module/src/main/java/example" / path
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(code, encoding="utf-8")
    return target


@pytest.fixture(autouse=True)
def reset_cache(monkeypatch):
    monkeypatch.setattr(models, "_PUBLIC_API_MODELS_CACHE", None)


def test_graph_expands_nested_dto_cycle_but_not_unused_internal_objects(tmp_path):
    write_java(tmp_path, "Controller/PublicController.java", '''class PublicController {
    @GetMapping("/items")
    public ResponseEntity<List<ParentVo>> list() { return null; }
}''')
    write_java(tmp_path, "Vo/ParentVo.java", "class ParentVo { ChildVo child; }")
    write_java(tmp_path, "Vo/ChildVo.java", "class ChildVo { ParentVo parent; }")
    write_java(tmp_path, "Vo/UnusedVo.java", "class UnusedVo {}")
    write_java(tmp_path, "Controller/internal/Hidden.java", '''class Hidden {
    @GetMapping("/hidden")
    public UnusedVo hidden() { return null; }
}''')
    assert models.get_public_api_model_set(tmp_path) == {"ParentVo", "ChildVo"}


def test_internal_request_mapping_is_not_public_even_in_public_directory(tmp_path):
    write_java(tmp_path, "Vo/HiddenVo.java", "class HiddenVo {}")
    write_java(tmp_path, "Controller/BridgeController.java", '''@RequestMapping("/inner/items")
class BridgeController {
    @GetMapping("/items")
    public HiddenVo list() { return null; }
}''')
    assert models.get_public_api_model_set(tmp_path) == set()


def test_cache_is_scoped_to_repository_not_previous_checkout(tmp_path):
    first, second = tmp_path / "first", tmp_path / "second"
    write_java(first, "Vo/FirstVo.java", "class FirstVo {}")
    write_java(first, "Controller/OneController.java", '''class OneController {
    @GetMapping("/items")
    public FirstVo list() { return null; }
}''')
    assert models.get_public_api_model_set(first) == {"FirstVo"}
    assert models.get_public_api_model_set(second) == set()


def test_comments_and_strings_are_not_model_dependencies(tmp_path):
    write_java(tmp_path, "Vo/RealVo.java", '''class RealVo {
    // CommentVo is not a field
    String sample = "StringVo";
}''')
    write_java(tmp_path, "Vo/CommentVo.java", "class CommentVo {}")
    write_java(tmp_path, "Vo/StringVo.java", "class StringVo {}")
    write_java(tmp_path, "Controller/PublicController.java", '''class PublicController {
    // @GetMapping("/fake") public CommentVo fake() { return null; }
    @GetMapping("/items")
    public RealVo list() { return null; }
}''')
    assert models.get_public_api_model_set(tmp_path) == {"RealVo"}


@pytest.mark.parametrize("path,source", [
    ("module/Controller/internal/Hidden.java", ""),
    ("module/Controller/Public.java", '@RequestMapping(path = "/inner/items")'),
    ("module/Controller/Public.java", '@RequestMapping(value = "/inner/items")'),
])
def test_internal_controller_detection(path, source):
    assert models.is_internal_controller(path, source)


def test_missing_nested_model_paths_are_not_read(tmp_path):
    assert models.expand_nested_models({"MissingVo"}, {"MissingVo": tmp_path / "missing"}) == {
        "MissingVo",
    }


def test_cache_result_cannot_be_mutated_by_callers(tmp_path):
    result = models.get_public_api_model_set(tmp_path)
    result.add("FabricatedVo")
    assert models.get_public_api_model_set(tmp_path) == set()


def test_multiline_mapping_path_array_does_not_hide_public_signature(tmp_path):
    write_java(tmp_path, "Vo/ItemVo.java", "class ItemVo {}")
    write_java(tmp_path, "Controller/PublicController.java", '''class PublicController {
    @GetMapping(path = {
        "/first", "/second"
    })
    public ItemVo list() { return null; }
}''')
    assert models.get_public_api_model_set(tmp_path) == {"ItemVo"}


@pytest.mark.parametrize("filename", ["PublicController.java", "ParentVo.java"])
@pytest.mark.parametrize("failure", [
    PermissionError("fake_test_secret"),
    UnicodeDecodeError("utf-8", b"\xff", 0, 1, "fake_test_secret"),
])
def test_failed_required_read_aborts_without_caching_partial_models(
    tmp_path, monkeypatch, caplog, filename, failure,
):
    write_java(tmp_path, "Controller/PublicController.java", '''class PublicController {
    @GetMapping("/items")
    public ParentVo list() { return null; }
}''')
    write_java(tmp_path, "Vo/ParentVo.java", "class ParentVo { ChildVo child; }")
    write_java(tmp_path, "Vo/ChildVo.java", "class ChildVo {}")
    original_read = Path.read_text

    def failing_read(path, *args, **kwargs):
        if path.name == filename:
            raise failure
        return original_read(path, *args, **kwargs)

    monkeypatch.setattr(Path, "read_text", failing_read)
    with pytest.raises(RuntimeError, match="掃描未完成") as caught:
        models.get_public_api_model_set(tmp_path)
    assert caught.value.__cause__ is failure
    assert tmp_path.resolve() not in models._PUBLIC_API_MODELS_CACHE
    assert filename in caplog.text
    assert type(failure).__name__ in caplog.text
    assert "fake_test_secret" not in caplog.text
    monkeypatch.setattr(Path, "read_text", original_read)
    assert models.get_public_api_model_set(tmp_path) == {"ParentVo", "ChildVo"}


def test_external_google_place_id_does_not_require_uuid_format():
    content = (
        '@ApiDto(description = "測試地點請求")\n'
        "public class ResolveRestaurantLocationRequest {\n"
        '    @ApiField(description = "Google Place 識別碼", example = "ChIJN1t_tDeuEmsRUsoyG83frY4")\n'
        "    private String googlePlaceId;\n"
        "}\n"
    )
    findings = dto_checker.check_dto_field_and_schema_contract(
        "backend-external-api-service/src/main/java/com/example/Dto/Request/"
        "ResolveRestaurantLocationRequest.java",
        content,
        content.splitlines(),
    )
    assert findings == []


def test_internal_uuid_id_field_still_requires_uuid_format():
    content = (
        '@ApiDto(description = "測試地點請求")\n'
        "public class ResolveRestaurantLocationRequest {\n"
        '    @ApiField(description = "店家據點識別碼", example = "00000000-0000-0000-0000-000000000001")\n'
        "    private UUID restaurantLocationId;\n"
        "}\n"
    )
    findings = dto_checker.check_dto_field_and_schema_contract(
        "backend-external-api-service/src/main/java/com/example/Dto/Request/"
        "ResolveRestaurantLocationRequest.java",
        content,
        content.splitlines(),
    )
    assert len(findings) == 1
    assert "restaurantLocationId" in findings[0]["problem"]
    assert 'format = "uuid"' in findings[0]["problem"]


@pytest.mark.parametrize("code,expected_model", [
    (
        'class SampleController {\n'
        '    @PostMapping\n'
        '    public void create(@ApiBody(description = "使用者") UserVo body) {}\n'
        '}\n',
        "UserVo",
    ),
    (
        'class SampleController {\n'
        '    @PostMapping\n'
        '    public void batch(\n'
        '        @ApiBody(description = "角色清單")\n'
        '        List<RoleVo> items\n'
        '    ) {}\n'
        '}\n',
        "RoleVo",
    ),
    (
        'import com.example.BackendArchitectureLab.Vo.AquarkUse.TimeRange;\n'
        'class SampleController {\n'
        '    @PostMapping("/averages")\n'
        '    public void query(@ApiBody(description = "時間區間") TimeRange time) {}\n'
        '}\n',
        "TimeRange",
    ),
])
def test_controller_api_body_rejects_vo_and_vo_package_models(code, expected_model):
    findings = dto_checker.check_controller_openapi_contract(
        "backend-iam-service/src/main/java/com/example/Controller/SampleController.java",
        code,
        code.splitlines(),
    )
    assert len(findings) == 1
    assert expected_model in findings[0]["problem"]


def test_controller_api_body_allows_request_and_query_dtos():
    code = (
        'class SampleController {\n'
        '    @PostMapping\n'
        '    public void create(@ApiBody(description = "新增角色") CreateRoleRequest request) {}\n'
        '    @PostMapping("/averages")\n'
        '    public void avg(@ApiBody(description = "查詢平均") AquarkAverageQuery query) {}\n'
        '    @PostMapping("/{id}/roles/rebind")\n'
        '    public void rebind(@ApiBody(description = "重綁") UserRoleRebindRequest request) {}\n'
        '}\n'
    )
    findings = dto_checker.check_controller_openapi_contract(
        "backend-iam-service/src/main/java/com/example/Controller/SampleController.java",
        code,
        code.splitlines(),
    )
    assert findings == []


@pytest.mark.parametrize("bad_route", [
    "/getFunctionByRole",
    "/roleBindUser",
    "/functionUnbindRole",
    "/bindSkill",
    "/personal/{projectId}/skill/bind",
    "/getAverage",
    "/getColumnNameList",
    "/saveUser",
])
def test_controller_rejects_legacy_rpc_verb_routes(bad_route):
    code = (
        'class SampleController {\n'
        f'    @PostMapping("{bad_route}")\n'
        '    public void action() {}\n'
        '}\n'
    )
    findings = dto_checker.check_controller_openapi_contract(
        "backend-iam-service/src/main/java/com/example/Controller/SampleController.java",
        code,
        code.splitlines(),
    )
    assert len(findings) == 1
    assert "RPC 動詞" in findings[0]["problem"]
