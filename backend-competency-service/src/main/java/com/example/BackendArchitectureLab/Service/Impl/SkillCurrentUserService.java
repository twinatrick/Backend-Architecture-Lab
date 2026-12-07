package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.SkillSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.PersonalSkillRequest;
import com.example.BackendArchitectureLab.Service.ISkillCurrentUserService;
import com.example.BackendArchitectureLab.Service.ISkillService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.CurrentUserSkillVo;
import com.example.BackendArchitectureLab.Vo.SkillVo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 技能當前登入使用者外層包裝服務實作。
 */
@Service
@RequiredArgsConstructor
public class SkillCurrentUserService implements ISkillCurrentUserService {

    private final SecurityUtil securityUtil;
    private final ISkillService skillService;

    @Override
    public List<CurrentUserSkillVo> getCurrentUserSkills() {
        return skillService.getCurrentUserSkills(securityUtil.requireCurrentUserId());
    }

    @Override
    public PageResult<CurrentUserSkillVo> searchCurrentUserSkills(SkillSearchQuery query) {
        return skillService.searchCurrentUserSkills(securityUtil.requireCurrentUserId(), query);
    }

    @Override
    public SkillVo addPersonalSkill(PersonalSkillRequest request) {
        return skillService.addPersonalSkill(securityUtil.requireCurrentUserId(), request);
    }

    @Override
    public void updatePersonalSkill(UUID skillId, PersonalSkillRequest request) {
        skillService.updatePersonalSkill(securityUtil.requireCurrentUserId(), skillId, request);
    }

    @Override
    public void updatePersonalSkillLevel(UUID skillId, UUID skillLevelId) {
        skillService.updatePersonalSkillLevel(securityUtil.requireCurrentUserId(), skillId, skillLevelId);
    }

    @Override
    public void deletePersonalSkill(UUID skillId) {
        skillService.deletePersonalSkill(securityUtil.requireCurrentUserId(), skillId);
    }

    @Override
    public void rebindCurrentUserSkills(Map<UUID, UUID> skillLevelMapping) {
        skillService.rebindUserSkills(securityUtil.requireCurrentUserId(), skillLevelMapping);
    }
}
