package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Vo.ProjectVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Dto.Query.ProjectSearchQuery;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

/**
 * IProjectQueryService - 專案查詢操作
 */
public interface IProjectQueryService {

    /**
     * 以響應式分塊 SSE 串流方式取得專案列表
     * @param chunkSize 每次推送筆數
     * @return Server-Sent Events 串流
     */
    Flux<ServerSentEvent<List<ProjectVo>>> streamProjectsChunked(int chunkSize);

    /**
     * 分頁搜尋專案
     *
     * @param query 搜尋查詢參數
     * @return 分頁結果
     */
    PageResult<ProjectVo> searchProjects(ProjectSearchQuery query);

    /**
     * 取得指定使用者的專案列表
     *
     * @param userId 使用者 ID
     * @return 指定使用者的專案列表
     */
    List<ProjectVo> getCurrentUserProjects(UUID userId);

    /**
     * 分頁搜尋指定使用者的專案
     *
     * @param userId 使用者 ID
     * @param query 搜尋查詢參數
     * @return 分頁結果
     */
    PageResult<ProjectVo> searchCurrentUserProjects(UUID userId, ProjectSearchQuery query);

    ProjectVo getProjectById(UUID id);

    BatchResultVo<ProjectVo> getProjectsByIds(List<UUID> ids);
}
