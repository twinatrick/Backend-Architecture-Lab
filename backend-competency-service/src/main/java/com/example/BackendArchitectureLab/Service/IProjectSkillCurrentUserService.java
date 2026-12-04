package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Vo.ProjectSkillVo;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 專案技能當前登入使用者外層包裝服務介面。
 * 專責從認證上下文解析當前使用者識別碼並委派底層共通專案技能服務。
 */
public interface IProjectSkillCurrentUserService {

    List<ProjectSkillVo> getPersonalProjectSkills(UUID projectId);

    void bindPersonalProjectSkill(UUID projectId, UUID skillId, UUID skillLevelId);

    void updatePersonalProjectSkillLevel(UUID projectId, UUID skillId, UUID skillLevelId);

    void unbindPersonalProjectSkill(UUID projectId, UUID skillId);

    void rebindPersonalProjectSkills(UUID projectId, Map<UUID, UUID> skillLevelMapping);
}
