package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.ProjectSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.PersonalProjectRequest;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ProjectVo;

import java.util.List;
import java.util.UUID;

/**
 * 專案當前登入使用者外層包裝服務介面。
 * 專責從認證上下文解析當前使用者識別碼並委派底層共通專案服務。
 */
public interface IProjectCurrentUserService {

    List<ProjectVo> getCurrentUserProjects();

    PageResult<ProjectVo> searchCurrentUserProjects(ProjectSearchQuery query);

    ProjectVo addPersonalProject(PersonalProjectRequest request);

    void updatePersonalProject(UUID projectId, PersonalProjectRequest request);

    void deletePersonalProject(UUID projectId);
}
