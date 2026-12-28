package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IProjectSkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserProjectDataAccess;
import com.example.BackendArchitectureLab.Entity.Project;
import com.example.BackendArchitectureLab.Entity.UserProject;
import com.example.BackendArchitectureLab.Exception.ResourceConflictException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Mapper.ProjectMapper;
import com.example.BackendArchitectureLab.Service.IProjectCommandService;
import com.example.BackendArchitectureLab.Service.IProjectUserBindingService;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Dto.Request.CreateProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.PersonalProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateProjectRequest;
import com.example.BackendArchitectureLab.Vo.ProjectVo;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * ProjectCommandService - 專案寫入業務邏輯服務
 */
@Service
@RequiredArgsConstructor
public class ProjectCommandService implements IProjectCommandService {

    private final IProjectDataAccess projectDataAccess;
    private final IProjectSkillDataAccess projectSkillDataAccess;
    private final IUserProjectDataAccess userProjectDataAccess;
    private final ProjectMapper projectMapper;
    private final IProjectUserBindingService projectUserBindingService;
    private final TransactionExecutor transactionExecutor;

    /**
     * 新增專案
     * @param request 新增專案請求
     * @return 保存後的專案 VO
     * @throws IllegalArgumentException 當參數驗證失敗時拋出
     */
    @Override
    public ProjectVo addProject(CreateProjectRequest request) {
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        List<UUID> requestedUserIds = request.getUserIds();
        if (requestedUserIds != null) {
            if (requestedUserIds.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("User ID must not be null");
            }
            projectUserBindingService.validateUsersExist(requestedUserIds);
        }
        Supplier<ProjectVo> addTask = () -> {
            if (!projectDataAccess.findByName(request.getName()).isEmpty()) {
                throw ResourceConflictException.duplicateName("Name already exists");
            }

            Project project = new Project();
            project.setName(request.getName());
            project.setDescription(request.getDescription());
            Project savedProject = projectDataAccess.save(project);

            List<String> userIdStrings = requestedUserIds == null
                    ? null
                    : requestedUserIds.stream().map(UUID::toString).toList();
            if (requestedUserIds != null && !requestedUserIds.isEmpty()) {
                projectUserBindingService.bindUsersToProject(savedProject.getId(), userIdStrings);
                for (UUID uid : new LinkedHashSet<>(requestedUserIds)) {
                    projectUserBindingService.evictUserProjectsCache(uid);
                }
            }

            ProjectVo result = projectMapper.toVo(savedProject);
            if (userIdStrings != null && !userIdStrings.isEmpty()) {
                result.setUserIds(userIdStrings);
            }
            return result;
        };
        return transactionExecutor.executeWritable(addTask);
    }

    /**
     * 更新專案
     * @param id 專案唯一識別碼
     * @param request 更新專案請求
     * @throws IllegalArgumentException 當參數驗證失敗時拋出
     */
    @Override
    @Caching(evict = {
            @CacheEvict(value = "projects", key = "#id"),
            @CacheEvict(value = "projectMemberSkills", key = "#id")
    })
    public void updateProject(UUID id, UpdateProjectRequest request) {
        if (id == null) {
            throw new IllegalArgumentException("Key must not be null");
        }
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        List<UUID> requestedUserIds = request.getUserIds();
        if (requestedUserIds != null) {
            if (requestedUserIds.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("User ID must not be null");
            }
            projectUserBindingService.validateUsersExist(requestedUserIds);
        }
        Runnable updateTask = () -> {
            Project project = projectDataAccess.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
            project.setName(request.getName());
            project.setDescription(request.getDescription());
            projectDataAccess.save(project);

            if (requestedUserIds != null) {
                Set<UUID> affectedUsers = new LinkedHashSet<>();
                List<UserProject> existingBindings = userProjectDataAccess.findByProjectId(id);
                if (existingBindings != null) {
                    for (UserProject binding : existingBindings) {
                        if (binding.getUserId() != null) {
                            affectedUsers.add(binding.getUserId());
                        }
                    }
                }
                userProjectDataAccess.deleteByProjectId(id);

                if (!requestedUserIds.isEmpty()) {
                    List<String> userIdStrings = requestedUserIds.stream().map(UUID::toString).toList();
                    projectUserBindingService.bindUsersToProject(id, userIdStrings);
                    affectedUsers.addAll(requestedUserIds);
                }
                for (UUID uid : affectedUsers) {
                    projectUserBindingService.evictUserProjectsCache(uid);
                }
            }
        };
        transactionExecutor.runWritable(updateTask);
    }

    /**
     * 刪除專案及其關聯的技能映射
     * @param projectId 專案唯一識別碼
     * @throws IllegalArgumentException 當參數驗證失敗或專案不存在時拋出
     */
    @Transactional
    @Override
    @Caching(evict = {
            @CacheEvict(value = "projects", key = "#projectId"),
            @CacheEvict(value = "projectSkills", key = "#projectId"),
            @CacheEvict(value = "projectMemberSkills", key = "#projectId")
    })
    public void deleteProject(UUID projectId) {
        if (projectId == null) {
            throw new IllegalArgumentException("Key must not be null");
        }

        Project existingProject = projectDataAccess.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        List<UserProject> existingBindings = userProjectDataAccess.findByProjectId(existingProject.getId());
        projectSkillDataAccess.deleteByProjectId(existingProject.getId());
        userProjectDataAccess.deleteByProjectId(existingProject.getId());
        projectDataAccess.deleteById(existingProject.getId());

        if (existingBindings != null) {
            Set<UUID> affectedUsers = new LinkedHashSet<>();
            for (UserProject binding : existingBindings) {
                if (binding.getUserId() != null) {
                    affectedUsers.add(binding.getUserId());
                }
            }
            for (UUID uid : affectedUsers) {
                projectUserBindingService.evictUserProjectsCache(uid);
            }
        }
    }

    @Transactional
    @Override
    public ProjectVo addPersonalProject(UUID userId, PersonalProjectRequest request) {
        // 驗證輸入
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Name must not be null");
        }

        // 檢查名稱是否已存在
        if (!projectDataAccess.findByName(request.getName()).isEmpty()) {
            throw ResourceConflictException.duplicateName("Name already exists");
        }

        // 建立專案
        Project project = new Project();
        project.setName(request.getName());
        project.setDescription(request.getDescription());
        Project savedProject = projectDataAccess.save(project);

        // 自動綁定當前使用者
        UserProject userProject = new UserProject();
        userProject.setUserId(userId);
        userProject.setProject(savedProject);
        userProjectDataAccess.save(userProject);

        projectUserBindingService.evictUserProjectsCache(userId);

        return projectMapper.toVo(savedProject);
    }

    @Transactional
    @Override
    @Caching(evict = {
            @CacheEvict(value = "projectSkills", key = "#projectId"),
            @CacheEvict(value = "projectMemberSkills", key = "#projectId")
    })
    public void updatePersonalProject(UUID userId, UUID projectId, PersonalProjectRequest request) {
        // 驗證輸入
        if (projectId == null) {
            throw new IllegalArgumentException("Project ID must not be null");
        }
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Name must not be null");
        }

        // 查找專案
        Project project = projectDataAccess.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        // 驗證是否為擁有者
        if (!userProjectDataAccess.existsByUserIdAndProjectId(userId, projectId)) {
            throw new AccessDeniedException("You are not the owner of this project");
        }

        if (!canEditContent(project.getCreatedBy(), userId)) {
            throw new AccessDeniedException("Project assigned by admin is read-only");
        }

        // 更新專案資訊
        project.setName(request.getName());
        project.setDescription(request.getDescription());
        projectDataAccess.save(project);

        projectUserBindingService.evictUserProjectsCache(userId);
    }

    @Transactional
    @Override
    @Caching(evict = {
            @CacheEvict(value = "projectSkills", key = "#projectId"),
            @CacheEvict(value = "projectMemberSkills", key = "#projectId")
    })
    public void deletePersonalProject(UUID userId, UUID projectId) {
        // 驗證輸入
        if (projectId == null) {
            throw new IllegalArgumentException("Project ID must not be null");
        }

        // 查找專案
        Project project = projectDataAccess.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        // 驗證是否為擁有者
        if (!userProjectDataAccess.existsByUserIdAndProjectId(userId, projectId)) {
            throw new AccessDeniedException("You are not the owner of this project");
        }

        if (!canEditContent(project.getCreatedBy(), userId)) {
            throw new AccessDeniedException("Project assigned by admin is read-only");
        }

        // 刪除當前使用者與專案的綁定
        userProjectDataAccess.deleteByUserIdAndProjectId(userId, projectId);

        projectUserBindingService.evictUserProjectsCache(userId);

        // 檢查是否還有其他使用者綁定此專案
        boolean hasOtherBindings = userProjectDataAccess.existsByProjectId(projectId);

        // 如果沒有其他綁定，刪除專案本身及其技能綁定
        if (!hasOtherBindings) {
            projectSkillDataAccess.deleteByProjectId(projectId);
            projectDataAccess.deleteById(projectId);
        }
    }

    private boolean canEditContent(String createdBy, UUID currentUserId) {
        if (createdBy == null || createdBy.isBlank()) {
            return true;
        }
        return createdBy.equals(currentUserId.toString());
    }
}
