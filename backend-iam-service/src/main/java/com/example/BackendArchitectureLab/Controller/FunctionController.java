package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Query.FunctionSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.BatchIdsRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.FunctionRolesRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateFunctionRequest;
import com.example.BackendArchitectureLab.Service.IFunctionCommandService;
import com.example.BackendArchitectureLab.Service.IFunctionHierarchyService;
import com.example.BackendArchitectureLab.Service.IFunctionQueryService;
import com.example.BackendArchitectureLab.Service.IRoleService;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.RoleVo;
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
@RequestMapping("/function")
@RequiredArgsConstructor
@ApiControllerTag(name = "Functions", description = "功能管理相關 API")
public class FunctionController {
    private final IFunctionCommandService functionCommandService;
    private final IFunctionQueryService functionQueryService;
    private final IFunctionHierarchyService functionHierarchyService;
    private final IRoleService roleService;

    @PostMapping
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "新增功能", description = "建立新的功能項目。")
    public ResponseType<?> addFunction(
            @ApiBody(description = "新增功能請求資料") CreateFunctionRequest request) {
        functionCommandService.addFunction(request);
        return ResponseType.Success("功能新增成功");
    }

    @PutMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "更新功能", description = "更新指定 ID 之既有功能。")
    public ResponseType<String> updateFunction(
            @ApiPath(name = "id", description = "功能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "更新功能請求資料") UpdateFunctionRequest request) {
        functionCommandService.updateFunction(id, request);
        return ResponseType.Success("功能更新成功");
    }

    @DeleteMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "刪除功能", description = "根據功能 ID 刪除一筆功能。")
    public ResponseType<String> deleteFunction(
            @ApiPath(name = "id", description = "功能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        functionCommandService.deleteFunction(id);
        return ResponseType.Success("功能刪除成功");
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationOk(summary = "串流分塊取得功能列表", description = "透過 SSE 串流分塊取得功能列表，每批次預設 250 筆")
    public Flux<ServerSentEvent<List<FunctionVo>>> streamFunctions(
            @ApiQuery(name = "chunkSize", defaultValue = "250", description = "串流分塊大小", example = "250") int chunkSize) {
        return functionQueryService.streamFunctionsChunked(chunkSize);
    }

    @GetMapping("/{id}")
    @RequirePermission("View")
    @ApiOperationOk(summary = "依 ID 取得功能", description = "根據功能 ID 取得功能詳細資訊。")
    public ResponseType<FunctionVo> getFunctionById(
            @ApiPath(description = "功能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") String id) {
        return ResponseType.Success(functionQueryService.getFunctionById(id), "功能查詢成功");
    }

    @GetMapping("/{id}/roles")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得功能綁定角色清單", description = "查詢擁有指定功能權限的所有角色。")
    public ResponseType<List<RoleVo>> getFunctionRoles(
            @ApiPath(name = "id", description = "功能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        return ResponseType.Success(roleService.getRoleByFunction(id.toString()), "角色查詢成功");
    }

    @PostMapping("/{id}/roles")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "新增功能角色綁定", description = "指派一或多個角色至指定功能。")
    public ResponseType<FunctionVo> bindFunctionRoles(
            @ApiPath(name = "id", description = "功能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "功能角色綁定請求") FunctionRolesRequest request) {
        List<String> roleIds = request.getRoleIds().stream().map(UUID::toString).toList();
        roleService.functionBindRole(id.toString(), roleIds);
        return ResponseType.Success(functionQueryService.getFunctionById(id.toString()), "功能綁定角色成功");
    }

    @DeleteMapping("/{id}/roles")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "移除功能角色綁定", description = "將一或多個角色從指定功能中解除綁定。")
    public ResponseType<FunctionVo> unbindFunctionRoles(
            @ApiPath(name = "id", description = "功能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "功能角色解綁請求") FunctionRolesRequest request) {
        List<String> roleIds = request.getRoleIds().stream().map(UUID::toString).toList();
        roleService.functionUnbindRole(id.toString(), roleIds);
        return ResponseType.Success(functionQueryService.getFunctionById(id.toString()), "功能解除綁定角色成功");
    }

    @PostMapping("/batch-query")
    @RequirePermission("View")
    @ApiOperationOk(summary = "批次依 ID 取得功能清單", description = "傳入功能 ID 清單（最多 100 筆），優先命中細粒度快取，未命中批次查庫並回填快取。")
    public ResponseType<BatchResultVo<FunctionVo>> getFunctionsByIds(
            @ApiBody(description = "批次功能 ID 請求") BatchIdsRequest request) {
        return ResponseType.Success(functionQueryService.getFunctionsByIds(request.getIds()), "批次功能查詢成功");
    }

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationOk(summary = "分頁搜尋功能", description = "搜尋功能並回傳分頁結果，支援多種查詢條件與排序")
    public ResponseType<PageResult<FunctionVo>> searchFunctions(
            @ApiBody(description = "分頁搜尋條件") FunctionSearchQuery query) {
        PageResult<FunctionVo> result = functionQueryService.searchFunctions(query);
        return ResponseType.Success(result, "功能查詢成功");
    }

    @PostMapping("/batch")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "批次儲存功能變更", description = "套用功能刪除，並儲存新增或更新的功能。")
    public ResponseType<?> saveAllFunction(
            @ApiBody(description = "批次功能異動資料") BatchFunctionRequest request) {
        functionCommandService.deleteFunctions(request.getToDelete());
        functionCommandService.saveFunctions(request.getToSave());
        functionHierarchyService.saveFunctionNewChild(request.getToSaveChildren());
        return ResponseType.Success("功能保存成功");
    }
}
