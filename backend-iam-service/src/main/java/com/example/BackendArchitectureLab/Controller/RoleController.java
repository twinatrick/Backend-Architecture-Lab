package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Query.RoleSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.BatchStringIdsRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateRoleRequest;
import com.example.BackendArchitectureLab.Dto.Request.RoleUsersRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateRoleRequest;
import com.example.BackendArchitectureLab.Service.IRoleService;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.RoleVo;
import com.example.BackendArchitectureLab.Vo.UserVo;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/role")
@RequiredArgsConstructor
@ApiControllerTag(name = "Roles", description = "角色與權限管理相關 API")
public class RoleController {
    private final IRoleService roleService;

    @PostMapping
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "新增角色並綁定權限", description = "建立角色並同步綁定 functionIds 權限。functionIds = null 時不處理權限；functionIds = [] 時清空權限；functionIds 有值時，以該清單為準綁定角色權限。")
    public ResponseType<RoleVo> createRole(
            @ApiBody(description = "新增角色請求資料") CreateRoleRequest request) {
        return ResponseType.Success(roleService.addRoleWithFunctions(request), "角色新增成功");
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationOk(summary = "串流分塊取得角色列表", description = "透過 SSE 串流分塊取得角色列表，每批次預設 250 筆")
    public Flux<ServerSentEvent<List<RoleVo>>> streamRoles(
            @ApiQuery(name = "chunkSize", defaultValue = "250", description = "串流分塊大小", example = "250") int chunkSize) {
        return roleService.streamRolesChunked(chunkSize);
    }

    @GetMapping("/{id}")
    @RequirePermission("View")
    @ApiOperationOk(summary = "依 ID 取得角色", description = "根據角色 ID 取得角色詳細資訊與綁定的權限列表。")
    public ResponseType<RoleVo> getRoleById(
            @ApiPath(description = "角色唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") String id) {
        return ResponseType.Success(roleService.getRoleById(id), "角色查詢成功");
    }

    @PostMapping("/batch-query")
    @RequirePermission("View")
    @ApiOperationOk(summary = "批次依 ID 取得角色清單", description = "傳入角色 ID 清單（最多 100 筆），優先命中細粒度快取，未命中批次查庫並回填快取。")
    public ResponseType<BatchResultVo<RoleVo>> getRolesByIds(
            @ApiBody(description = "批次角色 ID 請求") BatchStringIdsRequest request) {
        return ResponseType.Success(roleService.getRolesByIds(request.getIds()), "批次角色查詢成功");
    }

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationOk(summary = "分頁搜尋角色", description = "搜尋角色並回傳分頁結果，支援多種查詢條件與排序")
    public ResponseType<PageResult<RoleVo>> searchRoles(
            @ApiBody(description = "分頁搜尋條件") RoleSearchQuery query) {
        PageResult<RoleVo> result = roleService.searchRoles(query);
        return ResponseType.Success(result, "角色查詢成功");
    }

    @PutMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "更新角色並同步權限", description = "更新指定 ID 之角色資料並同步 functionIds 權限。functionIds = null 時保留既有權限不變；functionIds = [] 時清空該角色所有權限；functionIds 有值時，以該清單覆蓋該角色權限。")
    public ResponseType<RoleVo> updateRole(
            @ApiPath(name = "id", description = "角色唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "更新角色請求資料") UpdateRoleRequest request) {
        return ResponseType.Success(roleService.updateRoleWithFunctions(id, request), "角色更新成功");
    }

    @DeleteMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "刪除角色", description = "刪除指定 ID 之角色。")
    public ResponseType<String> deleteRole(
            @ApiPath(name = "id", description = "角色唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        roleService.deleteRole(id);
        return ResponseType.Success("角色刪除成功");
    }

    @GetMapping("/{id}/functions")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得角色綁定功能清單", description = "查詢指派給指定角色的所有功能節點。")
    public ResponseType<List<FunctionVo>> getRoleFunctions(
            @ApiPath(name = "id", description = "角色唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        return ResponseType.Success(roleService.getFunctionByRole(id.toString()), "功能查詢成功");
    }

    @GetMapping("/{id}/users")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得角色綁定使用者清單", description = "查詢指派給指定角色的所有使用者。")
    public ResponseType<List<UserVo>> getRoleUsers(
            @ApiPath(name = "id", description = "角色唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        return ResponseType.Success(roleService.getUserByRole(id.toString()), "使用者查詢成功");
    }

    @PostMapping("/{id}/users")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "新增角色使用者綁定", description = "指派一或多個使用者至指定角色。")
    public ResponseType<RoleVo> bindRoleUsers(
            @ApiPath(name = "id", description = "角色唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "角色使用者綁定請求") RoleUsersRequest request) {
        List<String> userIds = request.getUserIds().stream().map(UUID::toString).toList();
        roleService.roleBindUser(id.toString(), userIds);
        return ResponseType.Success(roleService.getRoleById(id.toString()), "角色綁定使用者成功");
    }

    @DeleteMapping("/{id}/users")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "移除角色使用者綁定", description = "將一或多個使用者從指定角色中解除綁定。")
    public ResponseType<RoleVo> unbindRoleUsers(
            @ApiPath(name = "id", description = "角色唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "角色使用者解綁請求") RoleUsersRequest request) {
        List<String> userIds = request.getUserIds().stream().map(UUID::toString).toList();
        roleService.roleUnbindUser(id.toString(), userIds);
        return ResponseType.Success(roleService.getRoleById(id.toString()), "角色解除綁定使用者成功");
    }
}
