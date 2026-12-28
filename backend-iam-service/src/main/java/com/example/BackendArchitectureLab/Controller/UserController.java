package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Query.UserSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.BatchIdsRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateUserRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateUserRequest;
import com.example.BackendArchitectureLab.Dto.Request.UserRoleRebindRequest;
import com.example.BackendArchitectureLab.Dto.Request.UserRolesRequest;
import com.example.BackendArchitectureLab.Service.IAuthService;
import com.example.BackendArchitectureLab.Service.IRoleService;
import com.example.BackendArchitectureLab.Service.IUserService;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.RoleVo;
import com.example.BackendArchitectureLab.Vo.UserVo;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
@RequestMapping("/users")
@RequiredArgsConstructor
@ApiControllerTag(name = "Users", description = "使用者管理相關 API")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final IUserService userService;
    private final IAuthService authService;
    private final IRoleService roleService;

    @PostMapping
    @RequirePermission("Create")
    @ApiOperationBadRequest(summary = "新增使用者", description = "建立新的使用者帳號。")
    public ResponseType<UserVo> createUser(@ApiBody(description = "新增使用者請求資料") CreateUserRequest request) {
        return ResponseType.Success(userService.createUser(request), "新增使用者成功");
    }

    @GetMapping("/infoVo")
    @ApiOperationAuth(summary = "取得目前使用者資訊", description = "回傳目前使用者的個人資料與權限。")
    public ResponseType<UserVo> getUserInfo() {
        return new ResponseType<>(authService.getCurrentUserInfo());
    }

    @GetMapping("/{id}")
    @RequirePermission("View")
    @ApiOperationOk(summary = "依 ID 取得使用者", description = "根據 ID 取得使用者資訊。")
    public ResponseType<UserVo> getUserById(
            @ApiPath(description = "使用者唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") String id) {
        return ResponseType.Success(userService.getUserById(id), "使用者查詢成功");
    }

    @PostMapping("/batch-query")
    @RequirePermission("View")
    @ApiOperationOk(summary = "批次依 ID 取得使用者清單", description = "傳入使用者 ID 清單（最多 100 筆），優先命中細粒度快取，未命中批次查庫並回填快取。")
    public ResponseType<BatchResultVo<UserVo>> getUsersByIds(
            @ApiBody(description = "批次 ID 請求") BatchIdsRequest request) {
        return ResponseType.Success(userService.getUsersByIds(request.getIds()), "批次使用者查詢成功");
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationOk(summary = "串流分塊取得使用者清單", description = "透過 Server-Sent Events (SSE) 分塊串流推播使用者清單，支援心跳保活與非阻塞背壓。")
    public Flux<ServerSentEvent<List<UserVo>>> streamUsers(
            @ApiQuery(description = "串流分塊大小", defaultValue = "250", example = "250") int chunkSize
    ) {
        return userService.streamUsersChunked(chunkSize);
    }

    @PutMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "更新使用者與角色", description = "更新指定 ID 之使用者及其角色綁定。")
    public ResponseType<String> updateUser(
            @ApiPath(name = "id", description = "使用者唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "更新使用者請求資料") UpdateUserRequest request) {
        userService.updateUser(id, request);
        return new ResponseType<>(0, "使用者更新成功");
    }

    @DeleteMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "刪除使用者", description = "刪除指定 ID 之使用者並單向清除其角色綁定關聯。")
    public ResponseType<String> deleteUser(
            @ApiPath(description = "使用者唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") String id) {
        userService.deleteUser(id);
        return ResponseType.Success("使用者刪除成功");
    }

    @GetMapping("/{id}/roles")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得使用者綁定角色清單", description = "查詢指派給指定使用者的所有角色。")
    public ResponseType<List<RoleVo>> getUserRoles(
            @ApiPath(name = "id", description = "使用者唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        return ResponseType.Success(roleService.getRoleByUser(id.toString()), "角色查詢成功");
    }

    @DeleteMapping("/{id}/roles")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "移除使用者角色綁定", description = "從指定使用者移除一或多個角色綁定。")
    public ResponseType<UserVo> unbindUserRoles(
            @ApiPath(name = "id", description = "使用者唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "待解綁角色清單") UserRolesRequest request) {
        List<String> roleIds = request.getRoleIds().stream().map(UUID::toString).toList();
        roleService.userUnbindRole(id.toString(), roleIds);
        return ResponseType.Success(userService.getUserById(id.toString()), "使用者解除綁定角色成功");
    }

    @PostMapping("/{userId}/roles/rebind")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(
            summary = "重新綁定使用者角色",
            description = "完整覆蓋式綁定使用者角色。空清單清空所有角色，null 清單拋出異常。"
    )
    public ResponseType<String> rebindUserRoles(
            @ApiPath(description = "使用者唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") String userId,
            @ApiBody(description = "角色重新綁定請求") UserRoleRebindRequest request) {
        UUID userUuid = UUID.fromString(userId);
        List<String> roleIds = request.getRoleIds() == null
                ? List.of()
                : request.getRoleIds();
        log.info("Rebinding user {} roles to {} roles", userUuid, roleIds.size());
        userService.rebindUserRoles(userUuid, roleIds);
        log.info("Rebound user {} roles successfully", userUuid);
        return ResponseType.Success("使用者角色重新綁定成功");
    }

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationOk(summary = "分頁搜尋使用者", description = "搜尋使用者並回傳分頁結果，支援多種查詢條件與排序")
    public ResponseType<PageResult<UserVo>> searchUsers(@ApiBody(description = "分頁搜尋條件") UserSearchQuery query) {
        PageResult<UserVo> result = userService.searchUsers(query);
        return new ResponseType<>(result);
    }
}
