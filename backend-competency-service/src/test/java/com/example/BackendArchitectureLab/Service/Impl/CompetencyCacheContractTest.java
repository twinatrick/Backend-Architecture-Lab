package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IProjectSkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ISkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ISkillLevelDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserSkillDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.UpdateProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateSkillLevelRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateSkillRequest;
import com.example.BackendArchitectureLab.Entity.Project;
import com.example.BackendArchitectureLab.Entity.Skill;
import com.example.BackendArchitectureLab.Entity.SkillLevel;
import com.example.BackendArchitectureLab.Entity.UserProject;
import com.example.BackendArchitectureLab.Entity.UserSkill;
import com.example.BackendArchitectureLab.Mapper.ProjectMapper;
import com.example.BackendArchitectureLab.Mapper.SkillMapper;
import com.example.BackendArchitectureLab.Service.IProjectCommandService;
import com.example.BackendArchitectureLab.Service.IProjectUserBindingService;
import com.example.BackendArchitectureLab.Service.ISkillService;
import com.example.BackendArchitectureLab.Service.IUserGateway;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CompetencyCacheContractTest {

    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    @Import({SkillService.class, ProjectCommandService.class})
    static class CacheTestConfiguration {
    }

    @Test
    void skillLevelSkillAndProjectMutationsEvictParentAndFormerMemberCaches() {
        ISkillDataAccess skillDataAccess = mock(ISkillDataAccess.class);
        ISkillLevelDataAccess skillLevelDataAccess = mock(ISkillLevelDataAccess.class);
        IUserSkillDataAccess userSkillDataAccess = mock(IUserSkillDataAccess.class);
        IProjectDataAccess projectDataAccess = mock(IProjectDataAccess.class);
        IProjectSkillDataAccess projectSkillDataAccess = mock(IProjectSkillDataAccess.class);
        IUserProjectDataAccess userProjectDataAccess = mock(IUserProjectDataAccess.class);
        IUserGateway userGateway = mock(IUserGateway.class);
        IProjectUserBindingService projectUserBindingService = mock(IProjectUserBindingService.class);
        TransactionExecutor transactionExecutor = mock(TransactionExecutor.class);

        when(transactionExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(transactionExecutor).runWritable(any());

        UUID skillId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd811");
        UUID otherSkillId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd812");
        UUID levelId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd813");
        UUID projectId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd814");
        UUID otherProjectId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd815");
        UUID removedUserId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd816");
        UUID addedUserId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd817");

        Skill storedSkill = new Skill();
        storedSkill.setId(skillId);
        storedSkill.setName("Java");

        SkillLevel storedLevel = new SkillLevel();
        storedLevel.setId(levelId);
        storedLevel.setSkill(storedSkill);
        storedLevel.setLevelValue(1);
        storedLevel.setTitle("初階");

        UserSkill oldSkillMember = new UserSkill();
        oldSkillMember.setUserId(removedUserId);
        oldSkillMember.setSkill(storedSkill);

        Project storedProject = new Project();
        storedProject.setId(projectId);
        storedProject.setName("舊專案");
        storedProject.setVersion(2L);

        UserProject oldProjectMember = new UserProject();
        oldProjectMember.setUserId(removedUserId);
        oldProjectMember.setProject(storedProject);

        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(storedSkill));
        when(skillDataAccess.save(any(Skill.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(storedLevel));
        when(skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(skillId)).thenReturn(List.of(storedLevel));
        when(skillLevelDataAccess.save(any(SkillLevel.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userSkillDataAccess.findBySkillId(skillId)).thenReturn(List.of(oldSkillMember));
        when(userGateway.existsUserById(addedUserId)).thenReturn(true);
        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(storedProject));
        when(projectDataAccess.save(any(Project.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(oldProjectMember));

        CacheManager cacheManager = new ConcurrentMapCacheManager(
                "skills", "skillLevels", "currentUserSkills", "projects", "projectSearch", "projectMemberSkills"
        );
        new ApplicationContextRunner()
                .withUserConfiguration(CacheTestConfiguration.class)
                .withBean(CacheManager.class, () -> cacheManager)
                .withBean(CacheExecutor.class, () -> new CacheExecutor(cacheManager))
                .withBean(TransactionExecutor.class, () -> transactionExecutor)
                .withBean(ISkillDataAccess.class, () -> skillDataAccess)
                .withBean(ISkillLevelDataAccess.class, () -> skillLevelDataAccess)
                .withBean(IUserSkillDataAccess.class, () -> userSkillDataAccess)
                .withBean(IProjectDataAccess.class, () -> projectDataAccess)
                .withBean(IProjectSkillDataAccess.class, () -> projectSkillDataAccess)
                .withBean(IUserProjectDataAccess.class, () -> userProjectDataAccess)
                .withBean(IUserGateway.class, () -> userGateway)
                .withBean(IProjectUserBindingService.class, () -> projectUserBindingService)
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean(SkillMapper.class, () -> Mappers.getMapper(SkillMapper.class))
                .withBean(ProjectMapper.class, () -> Mappers.getMapper(ProjectMapper.class))
                .run(context -> {
                    ISkillService skillService = context.getBean(ISkillService.class);
                    IProjectCommandService projectService = context.getBean(IProjectCommandService.class);

                    Cache skillLevelsCache = cacheManager.getCache("skillLevels");
                    Cache skillsCache = cacheManager.getCache("skills");
                    Cache currentUserSkillsCache = cacheManager.getCache("currentUserSkills");
                    Cache projectsCache = cacheManager.getCache("projects");
                    Cache projectMemberSkillsCache = cacheManager.getCache("projectMemberSkills");
                    assertThat(skillLevelsCache).isNotNull();
                    assertThat(skillsCache).isNotNull();
                    assertThat(currentUserSkillsCache).isNotNull();
                    assertThat(projectsCache).isNotNull();
                    assertThat(projectMemberSkillsCache).isNotNull();

                    skillLevelsCache.put(skillId.toString(), "cached-levels");
                    skillLevelsCache.put(levelId, "cached-level-uuid");
                    skillLevelsCache.put(levelId.toString(), "cached-level-str");
                    skillLevelsCache.put(otherSkillId.toString(), "other-skill-levels");

                    UpdateSkillLevelRequest updateLevel = new UpdateSkillLevelRequest();
                    updateLevel.setLevelValue(2);
                    updateLevel.setTitle("中階");
                    skillService.updateSkillLevel(levelId, updateLevel);

                    assertThat(skillLevelsCache.get(skillId.toString())).isNull();
                    assertThat(skillLevelsCache.get(levelId)).isNull();
                    assertThat(skillLevelsCache.get(levelId.toString())).isNull();
                    assertThat(skillLevelsCache.get(otherSkillId.toString())).isNotNull();

                    skillsCache.put(skillId, "cached-skill");
                    skillsCache.put("all", "cached-all-skills");
                    skillsCache.put(otherSkillId, "other-skill");
                    currentUserSkillsCache.put("byuser:" + removedUserId, "old-member-skills");
                    currentUserSkillsCache.put("byuser:" + addedUserId, "new-member-skills");

                    UpdateSkillRequest updateSkill = new UpdateSkillRequest();
                    updateSkill.setName("Java 21");
                    updateSkill.setUserIds(List.of(addedUserId));
                    skillService.updateSkill(skillId, updateSkill);

                    assertThat(skillsCache.get(skillId)).isNull();
                    assertThat(skillsCache.get("all")).isNull();
                    assertThat(skillsCache.get(otherSkillId)).isNotNull();
                    assertThat(currentUserSkillsCache.get("byuser:" + removedUserId)).isNull();
                    assertThat(currentUserSkillsCache.get("byuser:" + addedUserId)).isNull();

                    projectsCache.put(projectId, "cached-project");
                    projectsCache.put(otherProjectId, "other-project");
                    projectMemberSkillsCache.put(projectId, "cached-member-skills");
                    projectMemberSkillsCache.put(otherProjectId, "other-member-skills");

                    UpdateProjectRequest updateProject = new UpdateProjectRequest();
                    updateProject.setName("新專案");
                    updateProject.setUserIds(List.of(addedUserId));
                    projectService.updateProject(projectId, updateProject);

                    assertThat(projectsCache.get(projectId)).isNull();
                    assertThat(projectsCache.get(otherProjectId)).isNotNull();
                    assertThat(projectMemberSkillsCache.get(projectId)).isNull();
                    assertThat(projectMemberSkillsCache.get(otherProjectId)).isNotNull();
                    verify(projectUserBindingService).evictUserProjectsCache(removedUserId);
                    verify(projectUserBindingService).evictUserProjectsCache(addedUserId);
                });
    }
}
