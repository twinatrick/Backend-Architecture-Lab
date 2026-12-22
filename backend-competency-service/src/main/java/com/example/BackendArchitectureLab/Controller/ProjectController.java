package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Request.BatchIdsRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateProjectRequest;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Dto.Query.ProjectSearchQuery;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Service.IProjectCommandService;
import com.example.BackendArchitectureLab.Service.IProjectCurrentUserService;
import com.example.BackendArchitectureLab.Service.IProjectQueryService;
import com.example.BackendArchitectureLab.Service.IProjectSkillService;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Vo.ProjectSkillVo;
import com.example.BackendArchitectureLab.Vo.ProjectVo;
import com.example.BackendArchitectureLab.Vo.ResponseType;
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
@RequestMapping("/project")
@RequiredArgsConstructor
@ApiControllerTag(name = "Projects", description = "專案管理相關 API")
public class ProjectController {
    private final IProjectCommandService projectCommandService;
    private final IProjectQueryService projectQueryService;
    private final IProjectSkillService projectSkillService;
    private final IProjectCurrentUserService projectCurrentUserService;

    @PostMapping
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "新增專案", description = "建立新的專案。")
    public ResponseType<ProjectVo> addProject(
            @ApiBody(description = "專案新增請求") CreateProjectRequest request) {
        return ResponseType.Success(projectCommandService.addProject(request), "專案新增成功");
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationOk(summary = "專案分塊串流", description = "以 SSE 響應式分塊串流取得專案列表，避免萬筆級全表查詢與記憶體過載")
    public Flux<ServerSentEvent<List<ProjectVo>>> streamProjects(
            @ApiQuery(name = "chunkSize", defaultValue = "250", description = "串流分塊大小", example = "250") int chunkSize
    ) {
        return projectQueryService.streamProjectsChunked(chunkSize);
    }

    @PutMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "更新專案", description = "更新指定 ID 之既有專案。")
    public ResponseType<String> updateProject(
            @ApiPath(description = "專案唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id,
            @ApiBody(description = "專案更新請求") UpdateProjectRequest request) {
        projectCommandService.updateProject(id, request);
        return ResponseType.Success("專案更新成功");
    }

    @DeleteMapping("/{id}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "刪除專案", description = "刪除指定 ID 之專案。")
    public ResponseType<String> deleteProject(
            @ApiPath(description = "專案唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        projectCommandService.deleteProject(id);
        return ResponseType.Success("專案刪除成功");
    }

    @GetMapping("/{id}")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得專案詳情", description = "根據專案 ID 取得專案詳細資訊。")
    public ResponseType<ProjectVo> getProjectById(
            @ApiPath(description = "專案唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID id) {
        ProjectVo project = projectQueryService.getProjectById(id);
        return ResponseType.Success(project, "專案查詢成功");
    }

    @PostMapping("/batch-query")
    @RequirePermission("View")
    @ApiOperationOk(summary = "批次依 ID 取得專案清單", description = "傳入專案 ID 清單（最多 100 筆），優先命中細粒度快取，未命中批次查庫並回填快取。")
    public ResponseType<BatchResultVo<ProjectVo>> getProjectsByIds(
            @ApiBody(description = "批次專案 ID 請求") BatchIdsRequest request) {
        return ResponseType.Success(projectQueryService.getProjectsByIds(request.getIds()), "批次專案查詢成功");
    }

    @GetMapping("/{projectId}/skills")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得專案技能", description = "獲取指定專案綁定的所有技能與等級詳細資訊")
    public ResponseType<List<ProjectSkillVo>> getProjectSkills(
            @ApiPath(description = "專案唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid") UUID projectId) {
        List<ProjectSkillVo> skills = projectSkillService.getProjectSkills(projectId);
        return ResponseType.Success(skills, "專案技能查詢成功");
    }

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationOk(summary = "分頁搜尋專案", description = "搜尋專案並回傳分頁結果，支援多種查詢條件與排序")
    public ResponseType<PageResult<ProjectVo>> searchProjects(
            @ApiBody(description = "分頁搜尋條件") ProjectSearchQuery query) {
        PageResult<ProjectVo> result = projectQueryService.searchProjects(query);
        return ResponseType.Success(result, "專案查詢成功");
    }

    @GetMapping("/current")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得當前使用者專案", description = "回傳當前使用者所屬的所有專案")
    public ResponseType<List<ProjectVo>> getCurrentUserProjects() {
        List<ProjectVo> projects = projectCurrentUserService.getCurrentUserProjects();
        return ResponseType.Success(projects, "當前使用者專案查詢成功");
    }

    @PostMapping("/current/search")
    @RequirePermission("View")
    @ApiOperationOk(summary = "分頁搜尋當前使用者專案", description = "搜尋當前使用者的專案並回傳分頁結果，支援多種查詢條件與排序")
    public ResponseType<PageResult<ProjectVo>> searchCurrentUserProjects(
            @ApiBody(description = "分頁搜尋條件") ProjectSearchQuery query) {
        PageResult<ProjectVo> result = projectCurrentUserService.searchCurrentUserProjects(query);
        return ResponseType.Success(result, "當前使用者專案查詢成功");
    }
}