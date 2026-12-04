package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IProjectSkillCurrentUserService;
import com.example.BackendArchitectureLab.Service.IProjectSkillService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.ProjectSkillVo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 專案技能當前登入使用者外層包裝服務實作。
 */
@Service
@RequiredArgsConstructor
public class ProjectSkillCurrentUserService implements IProjectSkillCurrentUserService {

    private final SecurityUtil securityUtil;
    private final IProjectSkillService projectSkillService;

    @Override
    public List<ProjectSkillVo> getPersonalProjectSkills(UUID projectId) {
        return projectSkillService.getPersonalProjectSkills(securityUtil.requireCurrentUserId(), projectId);
    }

    @Override
    public void bindPersonalProjectSkill(UUID projectId, UUID skillId, UUID skillLevelId) {
        projectSkillService.bindPersonalProjectSkill(securityUtil.requireCurrentUserId(), projectId, skillId, skillLevelId);
    }

    @Override
    public void updatePersonalProjectSkillLevel(UUID projectId, UUID skillId, UUID skillLevelId) {
        projectSkillService.updatePersonalProjectSkillLevel(securityUtil.requireCurrentUserId(), projectId, skillId, skillLevelId);
    }

    @Override
    public void unbindPersonalProjectSkill(UUID projectId, UUID skillId) {
        projectSkillService.unbindPersonalProjectSkill(securityUtil.requireCurrentUserId(), projectId, skillId);
    }

    @Override
    public void rebindPersonalProjectSkills(UUID projectId, Map<UUID, UUID> skillLevelMapping) {
        projectSkillService.rebindPersonalProjectSkills(securityUtil.requireCurrentUserId(), projectId, skillLevelMapping);
    }
}
