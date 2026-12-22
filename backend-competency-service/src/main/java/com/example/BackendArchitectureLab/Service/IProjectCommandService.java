package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Request.CreateProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.PersonalProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateProjectRequest;
import com.example.BackendArchitectureLab.Vo.ProjectVo;

import java.util.UUID;

/**
 * IProjectCommandService - 專案寫入操作（新增/更新/刪除/個人專案）
 */
public interface IProjectCommandService {

    /**
     * 新增專案
     * @param request 新增專案請求
     * @return 保存後的專案 VO
     * @throws IllegalArgumentException 當參數驗證失敗時拋出
     */
    ProjectVo addProject(CreateProjectRequest request);

    /**
     * 更新專案
     * @param id 專案唯一識別碼
     * @param request 更新專案請求
     * @throws IllegalArgumentException 當參數驗證失敗時拋出
     */
    void updateProject(UUID id, UpdateProjectRequest request);

    /**
     * 刪除專案及其關聯的技能映射
     * @param projectId 專案唯一識別碼
     * @throws IllegalArgumentException 當參數驗證失敗或專案不存在時拋出
     */
    void deleteProject(UUID projectId);

    /**
     * 新增個人專案（自動綁定指定使用者）
     *
     * @param userId 使用者 ID
     * @param request 個人專案請求
     * @return 新增的專案 VO
     */
    ProjectVo addPersonalProject(UUID userId, PersonalProjectRequest request);

    /**
     * 修改個人專案（僅限擁有者）
     *
     * @param userId 使用者 ID
     * @param projectId 專案 ID
     * @param request 個人專案請求
     */
    void updatePersonalProject(UUID userId, UUID projectId, PersonalProjectRequest request);

    /**
     * 刪除個人專案（僅限擁有者）
     *
     * @param userId 使用者 ID
     * @param projectId 專案 ID
     */
    void deletePersonalProject(UUID userId, UUID projectId);
}
