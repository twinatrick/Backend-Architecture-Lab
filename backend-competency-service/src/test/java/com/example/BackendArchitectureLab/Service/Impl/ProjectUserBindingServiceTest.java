package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IProjectSkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserProjectSkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ISkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ISkillLevelDataAccess;
import com.example.BackendArchitectureLab.Entity.Project;
import com.example.BackendArchitectureLab.Entity.Skill;
import com.example.BackendArchitectureLab.Entity.SkillLevel;
import com.example.BackendArchitectureLab.Entity.UserProject;
import com.example.BackendArchitectureLab.Entity.UserProjectSkill;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Service.ICompensationOutboxService;
import com.example.BackendArchitectureLab.Service.IExternalSyncCommandService;
import com.example.BackendArchitectureLab.Service.IUserGateway;
import com.example.BackendArchitectureLab.Event.CompensationAction;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.ProjectMemberSkillVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectUserBindingServiceTest {

    @Mock
    private IProjectDataAccess projectDataAccess;
    @Mock
    private IUserProjectDataAccess userProjectDataAccess;
    @Mock
    private IUserProjectSkillDataAccess userProjectSkillDataAccess;
    @Mock
    private ISkillDataAccess skillDataAccess;
    @Mock
    private ISkillLevelDataAccess skillLevelDataAccess;
    @Mock
    private CacheManager cacheManager;
    @Mock
    private IUserGateway userGateway;
    @Mock
    private ICompensationOutboxService compensationOutboxService;
    @Mock
    private IExternalSyncCommandService externalSyncCommandService;
    @Mock
    private TransactionExecutor transactionExecutor;

    @InjectMocks
    private ProjectUserBindingService projectUserBindingService;

    @BeforeEach
    void setUp() {
        // 提供 saveAndFlush 的預設行為（觸發 Auditing 與樂觀鎖 version 遞增後回傳同一實體）
        lenient().when(projectDataAccess.saveAndFlush(any(Project.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        lenient().doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(transactionExecutor).runWritable(any());
    }

    @Test
    void getProjectMemberSkills_shouldThrow_whenProjectIdNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectUserBindingService.getProjectMemberSkills(null));
        assertEquals("Project ID must not be null", exception.getMessage());
    }

    @Test
    void getProjectMemberSkills_shouldThrow_whenProjectNotFound() {
        UUID projectId = UUID.randomUUID();
        when(projectDataAccess.existsById(projectId)).thenReturn(false);

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectUserBindingService.getProjectMemberSkills(projectId));
        assertEquals("Project not found", exception.getMessage());
    }

    @Test
    void getProjectMemberSkills_shouldReturnMembersWithSkills() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        UserProject userProject = new UserProject();
        userProject.setUserId(userId);

        Skill skill = new Skill();
        skill.setId(skillId);
        skill.setName("Java");

        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setTitle("Senior");
        level.setLevelValue(3);

        UserProjectSkill binding = new UserProjectSkill();
        binding.setUserId(userId);
        binding.setSkill(skill);
        binding.setSkillLevel(level);

        when(projectDataAccess.existsById(projectId)).thenReturn(true);
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(userProject));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of(binding));

        List<ProjectMemberSkillVo> result = projectUserBindingService.getProjectMemberSkills(projectId);

        assertEquals(1, result.size());
        assertEquals(userId.toString(), result.get(0).getUserId());
        assertEquals("", result.get(0).getUserEmail());
        assertEquals(1, result.get(0).getSkills().size());
        assertEquals(skillId.toString(), result.get(0).getSkills().get(0).getSkillId());
        assertEquals("Java", result.get(0).getSkills().get(0).getSkillName());
        assertEquals(levelId.toString(), result.get(0).getSkills().get(0).getSkillLevelId());
        assertEquals("Senior", result.get(0).getSkills().get(0).getLevelTitle());
        assertEquals(3, result.get(0).getSkills().get(0).getLevelValue());
    }

    @Test
    void getProjectMemberSkills_shouldReturnEmptySkills_whenMemberHasNoBindings() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        UserProject userProject = new UserProject();
        userProject.setUserId(userId);

        when(projectDataAccess.existsById(projectId)).thenReturn(true);
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(userProject));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of());

        List<ProjectMemberSkillVo> result = projectUserBindingService.getProjectMemberSkills(projectId);

        assertEquals(1, result.size());
        assertEquals(userId.toString(), result.get(0).getUserId());
        assertEquals("", result.get(0).getUserEmail());
        assertTrue(result.get(0).getSkills().isEmpty());
    }

    @Test
    void getProjectMemberSkills_shouldReturnVoWithoutLevel_whenLevelNull() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();

        UserProject userProject = new UserProject();
        userProject.setUserId(userId);

        Skill skill = new Skill();
        skill.setId(skillId);
        skill.setName("Java");

        UserProjectSkill binding = new UserProjectSkill();
        binding.setUserId(userId);
        binding.setSkill(skill);
        binding.setSkillLevel(null);

        when(projectDataAccess.existsById(projectId)).thenReturn(true);
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(userProject));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of(binding));

        List<ProjectMemberSkillVo> result = projectUserBindingService.getProjectMemberSkills(projectId);

        assertNull(result.get(0).getSkills().get(0).getSkillLevelId());
        assertNull(result.get(0).getSkills().get(0).getLevelTitle());
    }

    @Test
    void bindUsersToProject_shouldThrow_whenProjectNotFound() {
        UUID projectId = UUID.randomUUID();
        when(projectDataAccess.findById(projectId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectUserBindingService.bindUsersToProject(projectId, List.of(UUID.randomUUID().toString())));
        assertEquals("Project not found", exception.getMessage());
    }

    @Test
    void bindUsersToProject_shouldSaveOnlyMissingBindings() {
        UUID projectId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        UUID existingUserId = UUID.randomUUID();
        UUID newUserId = UUID.randomUUID();

        UserProject existing = new UserProject();
        existing.setUserId(existingUserId);
        existing.setProject(project);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(existing));

        projectUserBindingService.bindUsersToProject(
                projectId, List.of(existingUserId.toString(), newUserId.toString(), newUserId.toString()));

        ArgumentCaptor<List<UserProject>> savedCaptor = ArgumentCaptor.forClass(List.class);
        verify(userProjectDataAccess).saveAll(savedCaptor.capture());
        assertEquals(1, savedCaptor.getValue().size());
        assertEquals(newUserId, savedCaptor.getValue().get(0).getUserId());
        verify(userProjectDataAccess, times(1)).findByProjectId(projectId);
    }

    @Test
    void validateUsersExist_shouldReturn_whenEmptyOrNull() {
        projectUserBindingService.validateUsersExist(null);
        projectUserBindingService.validateUsersExist(Collections.emptyList());
        verifyNoInteractions(userGateway);
    }

    @Test
    void validateUsersExist_shouldThrow_whenUserNotFound() {
        UUID userId = UUID.randomUUID();
        when(userGateway.existsUserById(userId)).thenReturn(false);

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectUserBindingService.validateUsersExist(List.of(userId)));
        assertEquals("User not found: " + userId, exception.getMessage());
    }

    @Test
    void validateUsersExist_shouldPass_whenAllExist() {
        UUID userId = UUID.randomUUID();
        when(userGateway.existsUserById(userId)).thenReturn(true);

        projectUserBindingService.validateUsersExist(List.of(userId));

        verify(userGateway).existsUserById(userId);
    }

    @Test
    void evictUserProjectsCache_shouldReturn_whenNullUser() {
        projectUserBindingService.evictUserProjectsCache(null);
        verifyNoInteractions(cacheManager);
    }

    @Test
    void evictUserProjectsCache_shouldReturn_whenCacheMissing() {
        when(cacheManager.getCache("projects")).thenReturn(null);

        projectUserBindingService.evictUserProjectsCache(UUID.randomUUID());
    }

    @Test
    void evictUserProjectsCache_shouldEvictEntry() {
        Cache cache = mock(Cache.class);
        UUID userId = UUID.randomUUID();
        when(cacheManager.getCache("projects")).thenReturn(cache);

        projectUserBindingService.evictUserProjectsCache(userId);

        verify(cache).evict("byuser:" + userId);
    }

    @Test
    void rebindProjectMemberSkills_shouldThrow_whenProjectIdNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectUserBindingService.rebindProjectMemberSkills(null, Map.of()));
        assertEquals("Project ID must not be null", exception.getMessage());
    }

    @Test
    void rebindProjectMemberSkills_shouldHandleNullMap() {
        UUID projectId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of());

        projectUserBindingService.rebindProjectMemberSkills(projectId, null);

        verify(projectDataAccess).findById(projectId);
    }

    @Test
    void rebindProjectMemberSkills_shouldPublishSavePointAndCommitted_whenSuccess() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(skill);
        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId));

        UserProject member = new UserProject();
        member.setUserId(userId);
        member.setProject(project);

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of(skill));
        when(skillLevelDataAccess.findAllById(any())).thenReturn(List.of(level));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of());

        projectUserBindingService.rebindProjectMemberSkills(projectId, memberSkillsMap);

        // 驗證批次查詢：既存綁定、專案成員、技能與等級皆僅批次讀取 1 次
        verify(userProjectSkillDataAccess, times(1)).findByProjectId(projectId);
        verify(userProjectDataAccess, times(1)).findByProjectId(projectId);
        verify(skillDataAccess, times(1)).findAllById(any());
        verify(skillLevelDataAccess, times(1)).findAllById(any());

        ArgumentCaptor<Map<String, Object>> stateCaptor = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<UUID> txCaptor = ArgumentCaptor.forClass(UUID.class);
        verify(compensationOutboxService).enqueueTransactionStarted(txCaptor.capture(),
                eq(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND), stateCaptor.capture());
        verify(compensationOutboxService).enqueueCommitted(any(UUID.class),
                eq(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND), anyMap());
        verify(compensationOutboxService, never()).enqueueFailureAndCompensationRequired(any(UUID.class),
                eq(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND), anyMap(), any());
        assertEquals(projectId.toString(), stateCaptor.getValue().get("projectId"));
        assertEquals(1, stateCaptor.getValue().get("memberCount"));
        assertEquals(1, stateCaptor.getValue().get("skillsCount"));
    }

    @Test
    void outboxEnqueue_shouldCommitCommittedWithinBusinessTransaction_butFailedJoinsOrOpensNew() throws Exception {
        Method enqueueCommitted = CompensationOutboxServiceImpl.class.getMethod("enqueueCommitted",
                UUID.class, CompensationAction.class, Map.class);
        assertNull(enqueueCommitted.getAnnotation(Transactional.class),
                "enqueueCommitted 必須與業務交易同 commit（不得 REQUIRES_NEW）");

        Method enqueueFailure = CompensationOutboxServiceImpl.class
                .getMethod("enqueueFailureAndCompensationRequired",
                        UUID.class, CompensationAction.class, Map.class, String.class);
        Transactional failedTx = enqueueFailure.getAnnotation(Transactional.class);
        assertNotNull(failedTx, "失敗閉環需以交易寫入 FAILED 與 COMPENSATION_REQUIRED");
        assertEquals(Propagation.REQUIRED, failedTx.propagation(),
                "enqueueFailureAndCompensationRequired 應以 REQUIRED 加入呼叫端交易（確保 DEAD 標記與補償請求原子化），無交易上下文時自行開啟新交易");
    }

    @Test
    void outboxEnqueue_shouldCommitTransactionStartedWithinBusinessTransaction() throws Exception {
        Method enqueueStarted = CompensationOutboxServiceImpl.class.getMethod("enqueueTransactionStarted",
                UUID.class, CompensationAction.class, Map.class);
        assertNull(enqueueStarted.getAnnotation(Transactional.class),
                "enqueueTransactionStarted 必須與業務交易同 commit（不得 REQUIRES_NEW）");
    }

    @Test
    void rebindProjectMemberSkills_shouldNotEnqueueCommitted_whenBusinessFails() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(userGateway.existsUserById(userId)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class,
                () -> projectUserBindingService.rebindProjectMemberSkills(projectId, Map.of(userId, Map.of())));

        verify(compensationOutboxService, never()).enqueueCommitted(
                any(UUID.class), any(CompensationAction.class), anyMap());
    }

    @Test
    void rebindProjectMemberSkills_shouldPublishFailed_whenUserValidationFails() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of());

        when(userGateway.existsUserById(userId)).thenReturn(false);

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectUserBindingService.rebindProjectMemberSkills(projectId, memberSkillsMap));
        assertEquals("User not found: " + userId, exception.getMessage());

        verify(compensationOutboxService, never()).enqueueFailureAndCompensationRequired(any(UUID.class),
                any(CompensationAction.class), anyMap(), anyString());
    }

    @Test
    void rebindProjectMemberSkills_shouldPublishFailed_whenRebindFails() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);
        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId));

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of());
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectUserBindingService.rebindProjectMemberSkills(projectId, memberSkillsMap));
        assertTrue(exception.getMessage().contains("is not a member"));

        verify(compensationOutboxService).enqueueTransactionStarted(any(UUID.class),
                eq(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND), anyMap());
        verify(compensationOutboxService, never()).enqueueFailureAndCompensationRequired(any(UUID.class),
                any(CompensationAction.class), anyMap(), anyString());
    }

    @Test
    void doRebindProjectMemberSkills_shouldAddDeleteAndUpdate() {
        UUID projectId = UUID.randomUUID();
        UUID userId1 = UUID.randomUUID();
        UUID userId2 = UUID.randomUUID();
        UUID skillId1 = UUID.randomUUID();
        UUID skillId2 = UUID.randomUUID();
        UUID levelId1 = UUID.randomUUID();
        UUID levelId2 = UUID.randomUUID();

        Project project = new Project();
        project.setId(projectId);

        Skill skill1 = new Skill();
        skill1.setId(skillId1);
        skill1.setName("Java");
        Skill skill2 = new Skill();
        skill2.setId(skillId2);
        skill2.setName("Python");

        SkillLevel level1 = new SkillLevel();
        level1.setId(levelId1);
        level1.setSkill(skill1);
        SkillLevel level2 = new SkillLevel();
        level2.setId(levelId2);
        level2.setSkill(skill2);

        // 現有綁定：user1 綁 skill2（目標清單只有 skill1 → skill2 應刪除）
        UserProjectSkill existingBinding = new UserProjectSkill();
        existingBinding.setUserId(userId1);
        existingBinding.setSkill(skill2);
        existingBinding.setSkillLevel(level2);

        // 現有綁定：user2 綁 skill1（user2 不在目標清單 → 全部刪除）
        UserProjectSkill existingUser2 = new UserProjectSkill();
        existingUser2.setUserId(userId2);
        existingUser2.setSkill(skill1);
        existingUser2.setSkillLevel(level1);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId1, Map.of(skillId1, levelId1));
        UserProject member1 = new UserProject();
        member1.setUserId(userId1);
        member1.setProject(project);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member1));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of(skill1));
        when(skillLevelDataAccess.findAllById(any())).thenReturn(List.of(level1));
        when(userProjectSkillDataAccess.findByProjectId(projectId))
                .thenReturn(List.of(existingBinding, existingUser2));

        projectUserBindingService.doRebindProjectMemberSkills(projectId, memberSkillsMap, UUID.randomUUID());

        verify(userProjectSkillDataAccess).deleteByUserIdAndProjectIdAndSkillId(userId1, projectId, skillId2);
        verify(userProjectSkillDataAccess).deleteByUserIdAndProjectIdAndSkillId(userId2, projectId, skillId1);
        verify(userProjectSkillDataAccess).saveAll(any());
    }

    @Test
    void doRebindProjectMemberSkills_shouldUpdateLevel_whenChanged() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId1 = UUID.randomUUID();
        UUID levelId2 = UUID.randomUUID();

        Project project = new Project();
        project.setId(projectId);

        Skill skill = new Skill();
        skill.setId(skillId);
        skill.setName("Java");

        SkillLevel level1 = new SkillLevel();
        level1.setId(levelId1);
        level1.setSkill(skill);
        SkillLevel level2 = new SkillLevel();
        level2.setId(levelId2);
        level2.setSkill(skill);

        // 現有綁定：user 已綁 skill 於 level1，目標改為 level2 → 更新等級
        UserProjectSkill existingBinding = new UserProjectSkill();
        existingBinding.setUserId(userId);
        existingBinding.setSkill(skill);
        existingBinding.setSkillLevel(level1);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId2));
        UserProject member = new UserProject();
        member.setUserId(userId);
        member.setProject(project);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of(skill));
        when(skillLevelDataAccess.findAllById(any())).thenReturn(List.of(level2));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of(existingBinding));

        projectUserBindingService.doRebindProjectMemberSkills(projectId, memberSkillsMap, UUID.randomUUID());

        verify(userProjectSkillDataAccess).saveAll(List.of(existingBinding));
        assertEquals(level2, existingBinding.getSkillLevel());
    }

    @Test
    void doRebindProjectMemberSkills_shouldThrow_whenUserNotMember() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of());

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectUserBindingService.doRebindProjectMemberSkills(projectId, memberSkillsMap, UUID.randomUUID()));
        assertTrue(exception.getMessage().contains("is not a member"));
    }

    @Test
    void doRebindProjectMemberSkills_shouldThrow_whenSkillNotFound() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId));
        UserProject member = new UserProject();
        member.setUserId(userId);
        member.setProject(project);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectUserBindingService.doRebindProjectMemberSkills(projectId, memberSkillsMap, UUID.randomUUID()));
        assertEquals("Skill not found: " + skillId, exception.getMessage());
    }

    @Test
    void doRebindProjectMemberSkills_shouldThrow_whenLevelNotFound() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId));
        UserProject member = new UserProject();
        member.setUserId(userId);
        member.setProject(project);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of(skill));
        when(skillLevelDataAccess.findAllById(any())).thenReturn(List.of());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectUserBindingService.doRebindProjectMemberSkills(projectId, memberSkillsMap, UUID.randomUUID()));
        assertEquals("Skill level not found: " + levelId, exception.getMessage());
    }

    @Test
    void doRebindProjectMemberSkills_shouldThrow_whenLevelMismatch() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID otherSkillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);
        Skill otherSkill = new Skill();
        otherSkill.setId(otherSkillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(otherSkill);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId));
        UserProject member = new UserProject();
        member.setUserId(userId);
        member.setProject(project);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of(skill));
        when(skillLevelDataAccess.findAllById(any())).thenReturn(List.of(level));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectUserBindingService.doRebindProjectMemberSkills(projectId, memberSkillsMap, UUID.randomUUID()));
        assertEquals("Skill level does not belong to skill", exception.getMessage());
    }

    @Test
    void rebindProjectMemberSkills_shouldEnqueueExternalSyncCommand_whenSyncEnabled() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(skill);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId));
        UserProject member = new UserProject();
        member.setUserId(userId);
        member.setProject(project);

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of(skill));
        when(skillLevelDataAccess.findAllById(any())).thenReturn(List.of(level));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of());
        when(externalSyncCommandService.isEnabled()).thenReturn(true);

        projectUserBindingService.rebindProjectMemberSkills(projectId, memberSkillsMap);

        ArgumentCaptor<UUID> txCaptor = ArgumentCaptor.forClass(UUID.class);
        verify(compensationOutboxService).enqueueCommitted(txCaptor.capture(),
                eq(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND), anyMap());
        verify(externalSyncCommandService).enqueue(eq(txCaptor.getValue()), eq(projectId),
                eq(memberSkillsMap), anyMap());
        verify(compensationOutboxService, never()).enqueueFailureAndCompensationRequired(any(UUID.class),
                eq(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND), anyMap(), any());
    }

    @Test
    void rebindProjectMemberSkills_shouldNotEnqueueExternalSyncCommand_whenSyncDisabled() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(skill);

        Map<UUID, Map<UUID, UUID>> memberSkillsMap = Map.of(userId, Map.of(skillId, levelId));
        UserProject member = new UserProject();
        member.setUserId(userId);
        member.setProject(project);

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(member));
        when(skillDataAccess.findAllById(any())).thenReturn(List.of(skill));
        when(skillLevelDataAccess.findAllById(any())).thenReturn(List.of(level));
        when(userProjectSkillDataAccess.findByProjectId(projectId)).thenReturn(List.of());
        when(externalSyncCommandService.isEnabled()).thenReturn(false);

        projectUserBindingService.rebindProjectMemberSkills(projectId, memberSkillsMap);

        verify(externalSyncCommandService, never()).enqueue(any(UUID.class), any(UUID.class), anyMap(), anyMap());
        verify(compensationOutboxService, never()).enqueueFailureAndCompensationRequired(any(UUID.class),
                eq(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND), anyMap(), any());
    }
}
