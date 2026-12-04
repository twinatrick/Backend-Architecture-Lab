package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.ProjectSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.PersonalProjectRequest;
import com.example.BackendArchitectureLab.Service.IProjectCommandService;
import com.example.BackendArchitectureLab.Service.IProjectCurrentUserService;
import com.example.BackendArchitectureLab.Service.IProjectQueryService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ProjectVo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * 專案當前登入使用者外層包裝服務實作。
 */
@Service
@RequiredArgsConstructor
public class ProjectCurrentUserService implements IProjectCurrentUserService {

    private final SecurityUtil securityUtil;
    private final IProjectCommandService projectCommandService;
    private final IProjectQueryService projectQueryService;

    @Override
    public List<ProjectVo> getCurrentUserProjects() {
        return projectQueryService.getCurrentUserProjects(securityUtil.requireCurrentUserId());
    }

    @Override
    public PageResult<ProjectVo> searchCurrentUserProjects(ProjectSearchQuery query) {
        return projectQueryService.searchCurrentUserProjects(securityUtil.requireCurrentUserId(), query);
    }

    @Override
    public ProjectVo addPersonalProject(PersonalProjectRequest request) {
        return projectCommandService.addPersonalProject(securityUtil.requireCurrentUserId(), request);
    }

    @Override
    public void updatePersonalProject(UUID projectId, PersonalProjectRequest request) {
        projectCommandService.updatePersonalProject(securityUtil.requireCurrentUserId(), projectId, request);
    }

    @Override
    public void deletePersonalProject(UUID projectId) {
        projectCommandService.deletePersonalProject(securityUtil.requireCurrentUserId(), projectId);
    }
}
