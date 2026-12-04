package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.SkillSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.PersonalSkillRequest;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.CurrentUserSkillVo;
import com.example.BackendArchitectureLab.Vo.SkillVo;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 技能當前登入使用者外層包裝服務介面。
 * 專責從認證上下文解析當前使用者識別碼並委派底層共通技能服務。
 */
public interface ISkillCurrentUserService {

    List<CurrentUserSkillVo> getCurrentUserSkills();

    PageResult<CurrentUserSkillVo> searchCurrentUserSkills(SkillSearchQuery query);

    SkillVo addPersonalSkill(PersonalSkillRequest request);

    void updatePersonalSkill(UUID skillId, PersonalSkillRequest request);

    void updatePersonalSkillLevel(UUID skillId, UUID skillLevelId);

    void deletePersonalSkill(UUID skillId);

    void rebindCurrentUserSkills(Map<UUID, UUID> skillLevelMapping);
}
