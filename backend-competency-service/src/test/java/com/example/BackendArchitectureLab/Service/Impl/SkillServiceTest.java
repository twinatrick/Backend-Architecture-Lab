package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Vo.CurrentUserSkillVo;
import com.example.BackendArchitectureLab.Dto.Request.CreateSkillLevelRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateSkillRequest;
import com.example.BackendArchitectureLab.Dto.Request.PersonalSkillRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateSkillLevelRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateSkillRequest;
import com.example.BackendArchitectureLab.Dto.Query.SkillLevelSearchQuery;
import com.example.BackendArchitectureLab.Dto.Query.SkillSearchQuery;
import com.example.BackendArchitectureLab.Vo.SkillLevelVo;
import com.example.BackendArchitectureLab.Vo.SkillVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Entity.*;
import com.example.BackendArchitectureLab.Service.Impl.SkillService;
import com.example.BackendArchitectureLab.DataAccess.*;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Exception.ResourceConflictException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Service.ISkillService;
import com.example.BackendArchitectureLab.Service.IUserGateway;
import com.example.BackendArchitectureLab.Mapper.SkillMapper;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SkillServiceTest {

    @Mock
    private ISkillDataAccess skillDataAccess;
    @Mock
    private IProjectDataAccess projectDataAccess;
    @Mock
    private ISkillLevelDataAccess skillLevelDataAccess;
    @Mock
    private IUserSkillDataAccess userSkillDataAccess;
    @Mock
    private IProjectSkillDataAccess projectSkillDataAccess;
    @Mock
    private IUserProjectDataAccess userProjectDataAccess;
    @Mock
    private SkillMapper skillMapper;
    @Mock
    private IUserGateway userGateway;
    @Mock
    private SecurityUtil securityUtil;
    @Mock
    private CacheManager cacheManager;
    @Mock
    private TransactionExecutor transactionExecutor;
    @Mock
    private CacheExecutor cacheExecutor;

    @InjectMocks
    private SkillService skillService;

    private Skill testSkill;
    private SkillVo testSkillVo;
    private SkillLevel testSkillLevel;
    private SkillLevelVo testSkillLevelVo;
    private UUID testSkillId;
    private UUID testUserId;

    @BeforeEach
    void setUp() {
        testSkillId = UUID.randomUUID();
        testUserId = UUID.randomUUID();

        testSkill = new Skill();
        testSkill.setId(testSkillId);
        testSkill.setName("Java");
        testSkill.setDescription("Java Programming");

        testSkillVo = new SkillVo();
        testSkillVo.setId(testSkillId);
        testSkillVo.setName("Java");
        testSkillVo.setDescription("Java Programming");

        testSkillLevel = new SkillLevel();
        testSkillLevel.setId(UUID.randomUUID());
        testSkillLevel.setSkill(testSkill);
        testSkillLevel.setLevelValue(1);
        testSkillLevel.setTitle("Beginner");

        testSkillLevelVo = new SkillLevelVo();
        testSkillLevelVo.setId(testSkillLevel.getId().toString());
        testSkillLevelVo.setSkillId(testSkillId.toString());
        testSkillLevelVo.setLevelValue(1);
        testSkillLevelVo.setTitle("Beginner");

        when(skillMapper.toVo(any(Skill.class))).thenReturn(testSkillVo);

        lenient().when(transactionExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        lenient().when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        lenient().doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(transactionExecutor).runWritable(any());
        lenient().when(cacheExecutor.executeCacheable(anyString(), any(), any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(2);
            return supplier.get();
        });
        lenient().when(cacheExecutor.executeCacheableList(anyString(), any(), any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(2);
            return supplier.get();
        });
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void setupSecurityContext(UUID userId, String email) {
        lenient().when(securityUtil.requireCurrentUserId()).thenReturn(userId);
    }

    @Test
    void bindUserSkill_shouldSave_whenValid() {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        Skill skill = new Skill();
        skill.setId(skillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(skill);

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(level));
        when(userSkillDataAccess.existsByUserIdAndSkillId(userId, skillId)).thenReturn(false);
        when(userSkillDataAccess.findByUserId(userId)).thenReturn(List.of());

        skillService.bindUserSkill(userId.toString(), skillId.toString(), levelId.toString());

        verify(userSkillDataAccess).save(any());
    }

    @Test
    void bindProjectSkill_shouldThrow_whenLevelNotBelongToSkill() {
        UUID projectId = UUID.randomUUID();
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

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(level));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.bindProjectSkill(projectId.toString(), skillId.toString(), levelId.toString())
        );

        assertEquals("Skill level does not belong to skill", exception.getMessage());
        verify(projectSkillDataAccess, never()).save(any());
    }

    @Test
    void addSkillLevel_shouldSaveAndEvictCaches_whenValid() {
        UUID skillId = UUID.randomUUID();

        Skill skill = new Skill();
        skill.setId(skillId);

        CreateSkillLevelRequest request = new CreateSkillLevelRequest();
        request.setSkillId(skillId);
        request.setLevelValue(1);
        request.setTitle("Beginner");
        request.setDescription("Basic understanding");

        SkillLevel saved = new SkillLevel();
        saved.setId(UUID.randomUUID());
        saved.setSkill(skill);
        saved.setLevelValue(1);
        saved.setTitle("Beginner");
        saved.setDescription("Basic understanding");

        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.existsBySkillIdAndLevelValue(skillId, 1)).thenReturn(false);
        when(skillLevelDataAccess.save(any(SkillLevel.class))).thenReturn(saved);

        SkillLevelVo result = skillService.addSkillLevel(request);

        assertEquals(skillId.toString(), result.getSkillId());
        assertEquals(1, result.getLevelValue());
        verify(skillLevelDataAccess).save(any(SkillLevel.class));
        verify(cacheExecutor).evict("skillLevels", skillId.toString());
    }

    @Test
    void testSearchSkills_Success() {
        // Arrange
        SkillSearchQuery query = new SkillSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("createdTime");
        query.setSortDir("desc");
        query.setName("Java");

        List<Skill> skills = List.of(testSkill);
        Page<Skill> skillPage = new PageImpl<>(skills, PageRequest.of(0, 20), 1);

        when(skillDataAccess.searchSkills(any(SkillSearchQuery.class))).thenReturn(skillPage);

        // Act
        PageResult<SkillVo> result = skillService.searchSkills(query);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        assertEquals(1L, result.getTotalElements());
        assertEquals("Java", result.getContent().get(0).getName());
        verify(skillDataAccess).searchSkills(any(SkillSearchQuery.class));
    }

    @Test
    void testSearchSkills_InvalidSortField() {
        // Arrange
        SkillSearchQuery query = new SkillSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("invalidField");
        query.setSortDir("desc");

        // Act & Assert
        assertThrows(AppException.class, () -> skillService.searchSkills(query));
    }

    @Test
    void testGetCurrentUserSkills_Success() {
        // Arrange
        setupSecurityContext(testUserId, "test@example.com");

        UserSkill userSkill = new UserSkill();
        userSkill.setUserId(testUserId);
        userSkill.setSkill(testSkill);
        userSkill.setSkillLevel(testSkillLevel);

        when(userSkillDataAccess.findByUserId(testUserId)).thenReturn(List.of(userSkill));
        when(userProjectDataAccess.findByUserId(testUserId)).thenReturn(Collections.emptyList());

        // Act
        List<CurrentUserSkillVo> result = skillService.getCurrentUserSkills(testUserId);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Java", result.get(0).getName());
        assertEquals("USER", result.get(0).getSourceType());
        assertNull(result.get(0).getProjectId());
        verify(userSkillDataAccess).findByUserId(testUserId);
    }

    @Test
    void testGetCurrentUserSkills_WithProjectSkills() {
        // Arrange
        setupSecurityContext(testUserId, "test@example.com");

        UUID projectId = UUID.randomUUID();
        Project project = new Project();
        project.setId(projectId);
        project.setName("Test Project");

        Skill projectSkill = new Skill();
        projectSkill.setId(UUID.randomUUID());
        projectSkill.setName("Python");

        SkillLevel projectSkillLevel = new SkillLevel();
        projectSkillLevel.setSkill(projectSkill);
        projectSkillLevel.setLevelValue(2);

        ProjectSkill projSkill = new ProjectSkill();
        projSkill.setProject(project);
        projSkill.setSkill(projectSkill);
        projSkill.setSkillLevel(projectSkillLevel);

        // 設置 project 的 projectSkills 列表
        project.setProjectSkills(List.of(projSkill));

        UserProject userProject = new UserProject();
        userProject.setUserId(testUserId);
        userProject.setProject(project);

        SkillVo pythonVo = new SkillVo();
        pythonVo.setId(projectSkill.getId());
        pythonVo.setName("Python");

        when(userSkillDataAccess.findByUserId(testUserId)).thenReturn(Collections.emptyList());
        when(userProjectDataAccess.findByUserId(testUserId)).thenReturn(List.of(userProject));
        when(projectSkillDataAccess.findByProjectIdIn(anyList())).thenReturn(List.of(projSkill));
        when(skillMapper.toVo(projectSkill)).thenReturn(pythonVo);

        // Act
        List<CurrentUserSkillVo> result = skillService.getCurrentUserSkills(testUserId);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Python", result.get(0).getName());
        assertEquals("PROJECT", result.get(0).getSourceType());
        assertEquals(projectId, result.get(0).getProjectId());
        assertEquals("Test Project", result.get(0).getProjectName());
    }

    @Test
    void testSearchCurrentUserSkills_Success() {
        // Arrange
        setupSecurityContext(testUserId, "test@example.com");

        SkillSearchQuery query = new SkillSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("name");
        query.setSortDir("asc");
        query.setName("Java");

        UserSkill userSkill = new UserSkill();
        userSkill.setUserId(testUserId);
        userSkill.setSkill(testSkill);
        userSkill.setSkillLevel(testSkillLevel);

        when(userSkillDataAccess.findByUserId(testUserId)).thenReturn(List.of(userSkill));
        when(userProjectDataAccess.findByUserId(testUserId)).thenReturn(Collections.emptyList());

        // Act
        PageResult<CurrentUserSkillVo> result = skillService.searchCurrentUserSkills(testUserId, query);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        assertEquals("Java", result.getContent().get(0).getName());
        assertEquals(0, result.getCurrentPage());
    }

    @Test
    void testSearchCurrentUserSkills_Pagination() {
        // Arrange
        setupSecurityContext(testUserId, "test@example.com");

        SkillSearchQuery query = new SkillSearchQuery();
        query.setPage(0);
        query.setSize(1);
        query.setSortBy("name");
        query.setSortDir("asc");

        Skill skill2 = new Skill();
        skill2.setId(UUID.randomUUID());
        skill2.setName("Python");

        SkillLevel level2 = new SkillLevel();
        level2.setSkill(skill2);
        level2.setLevelValue(2);

        UserSkill userSkill1 = new UserSkill();
        userSkill1.setSkill(testSkill);
        userSkill1.setSkillLevel(testSkillLevel);

        UserSkill userSkill2 = new UserSkill();
        userSkill2.setSkill(skill2);
        userSkill2.setSkillLevel(level2);

        SkillVo skillVo2 = new SkillVo();
        skillVo2.setId(skill2.getId());
        skillVo2.setName("Python");

        when(userSkillDataAccess.findByUserId(testUserId)).thenReturn(List.of(userSkill1, userSkill2));
        when(userProjectDataAccess.findByUserId(testUserId)).thenReturn(Collections.emptyList());
        when(skillMapper.toVo(skill2)).thenReturn(skillVo2);

        // Act
        PageResult<CurrentUserSkillVo> result = skillService.searchCurrentUserSkills(testUserId, query);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getContent().size()); // Only 1 per page
        assertEquals(2L, result.getTotalElements()); // Total 2 skills
        assertEquals(2, result.getTotalPages()); // 2 pages
    }

    @Test
    void testSearchSkillLevels_Success() {
        // Arrange
        SkillLevelSearchQuery query = new SkillLevelSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("levelValue");
        query.setSortDir("asc");
        query.setSkillId(testSkillId);

        List<SkillLevel> levels = List.of(testSkillLevel);
        Page<SkillLevel> levelPage = new PageImpl<>(levels, PageRequest.of(0, 20), 1);

        when(skillLevelDataAccess.searchSkillLevels(any(SkillLevelSearchQuery.class))).thenReturn(levelPage);

        // Act
        PageResult<SkillLevelVo> result = skillService.searchSkillLevels(query);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        assertEquals(1L, result.getTotalElements());
        verify(skillLevelDataAccess).searchSkillLevels(any(SkillLevelSearchQuery.class));
    }

    @Test
    void testSearchSkillLevels_InvalidSortField() {
        // Arrange
        SkillLevelSearchQuery query = new SkillLevelSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("invalidField");
        query.setSortDir("asc");

        // Act & Assert
        assertThrows(AppException.class, () -> skillService.searchSkillLevels(query));
    }

    @Test
    void addSkill_shouldSave_whenValid() {
        CreateSkillRequest request = new CreateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");

        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);

        SkillVo result = skillService.addSkill(request);

        assertNotNull(result);
        verify(skillDataAccess).save(any(Skill.class));
    }

    @Test
    void addSkill_shouldThrow_whenRequestNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addSkill(null)
        );
        assertEquals("Name must not be null", exception.getMessage());
    }

    @Test
    void addSkill_shouldThrow_whenNameNull() {
        CreateSkillRequest request = new CreateSkillRequest();

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addSkill(request)
        );
        assertEquals("Name must not be null", exception.getMessage());
    }

    @Test
    void addSkill_shouldThrow_whenNameAlreadyExists() {
        CreateSkillRequest request = new CreateSkillRequest();
        request.setName("Java");

        when(skillDataAccess.exists(any())).thenReturn(true);

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.addSkill(request)
        );
        assertEquals("Name already exists", exception.getMessage());
    }

    @Test
    void updateSkill_shouldSaveManagedEntityAndPreserveAudit_whenValid() {
        Skill existing = new Skill();
        existing.setId(testSkillId);
        existing.setName("Java");
        existing.setCreatedBy("admin");

        UpdateSkillRequest request = new UpdateSkillRequest();
        request.setName("Java Updated");
        request.setDescription("New Desc");

        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(existing));

        skillService.updateSkill(testSkillId, request);

        assertEquals("Java Updated", existing.getName());
        assertEquals("New Desc", existing.getDescription());
        assertEquals("admin", existing.getCreatedBy());
        verify(skillDataAccess).save(existing);
    }

    @Test
    void updateSkill_shouldThrow_whenIdNull() {
        UpdateSkillRequest request = new UpdateSkillRequest();
        request.setName("Java");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.updateSkill(null, request)
        );
        assertEquals("Key must not be null", exception.getMessage());
    }

    @Test
    void updateSkill_shouldThrow_whenSkillNotFound() {
        UpdateSkillRequest request = new UpdateSkillRequest();
        request.setName("Java");

        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.updateSkill(testSkillId, request)
        );
        assertEquals("Skill not found", exception.getMessage());
    }

    @Test
    void updateSkill_shouldThrow_whenNameNull() {
        UpdateSkillRequest request = new UpdateSkillRequest();

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.updateSkill(testSkillId, request)
        );
        assertEquals("Name must not be null", exception.getMessage());
    }

    @Test
    void addSkillLevel_shouldThrow_whenRequestNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addSkillLevel(null)
        );
        assertEquals("Skill key must not be null", exception.getMessage());
    }

    @Test
    void addSkillLevel_shouldThrow_whenSkillIdNull() {
        CreateSkillLevelRequest request = new CreateSkillLevelRequest();
        request.setLevelValue(1);
        request.setTitle("Beginner");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addSkillLevel(request)
        );
        assertEquals("Skill key must not be null", exception.getMessage());
    }

    @Test
    void addSkillLevel_shouldThrow_whenSkillNotFound() {
        UUID skillId = UUID.randomUUID();
        CreateSkillLevelRequest request = new CreateSkillLevelRequest();
        request.setSkillId(skillId);
        request.setLevelValue(1);
        request.setTitle("Beginner");

        when(skillDataAccess.findById(skillId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.addSkillLevel(request)
        );
        assertEquals("Skill not found", exception.getMessage());
    }

    @Test
    void addSkillLevel_shouldThrow_whenLevelValueAlreadyExists() {
        UUID skillId = UUID.randomUUID();
        Skill skill = new Skill();
        skill.setId(skillId);

        CreateSkillLevelRequest request = new CreateSkillLevelRequest();
        request.setSkillId(skillId);
        request.setLevelValue(1);
        request.setTitle("Beginner");

        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.existsBySkillIdAndLevelValue(skillId, 1)).thenReturn(true);

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.addSkillLevel(request)
        );
        assertEquals("Skill level value already exists", exception.getMessage());
    }

    @Test
    void addSkillLevel_shouldThrow_whenLevelValueInvalid() {
        UUID skillId = UUID.randomUUID();
        CreateSkillLevelRequest request = new CreateSkillLevelRequest();
        request.setSkillId(skillId);
        request.setLevelValue(0);
        request.setTitle("Beginner");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addSkillLevel(request)
        );
        assertEquals("Level value must be greater than 0", exception.getMessage());
    }

    @Test
    void addSkillLevel_shouldThrow_whenTitleNull() {
        UUID skillId = UUID.randomUUID();
        CreateSkillLevelRequest request = new CreateSkillLevelRequest();
        request.setSkillId(skillId);
        request.setLevelValue(1);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addSkillLevel(request)
        );
        assertEquals("Title must not be null", exception.getMessage());
    }

    @Test
    void updateSkillLevel_shouldSaveAndEvictParentSkillCache_whenValid() {
        UUID levelId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        
        Skill skill = new Skill();
        skill.setId(skillId);
        
        SkillLevel existingLevel = new SkillLevel();
        existingLevel.setId(levelId);
        existingLevel.setSkill(skill);
        existingLevel.setLevelValue(1);

        UpdateSkillLevelRequest request = new UpdateSkillLevelRequest();
        request.setLevelValue(2);
        request.setTitle("Intermediate");

        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(existingLevel));
        when(skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(skillId)).thenReturn(List.of(existingLevel));

        skillService.updateSkillLevel(levelId, request);

        verify(skillLevelDataAccess).save(existingLevel);
        assertEquals(2, existingLevel.getLevelValue());
        assertEquals("Intermediate", existingLevel.getTitle());
        verify(cacheExecutor).evict("skillLevels", skillId.toString(), levelId, levelId.toString());
    }

    @Test
    void updateSkillLevel_shouldThrow_whenIdNull() {
        UpdateSkillLevelRequest request = new UpdateSkillLevelRequest();
        request.setLevelValue(1);
        request.setTitle("Beginner");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.updateSkillLevel(null, request)
        );
        assertEquals("Key must not be null", exception.getMessage());
    }

    @Test
    void updateSkillLevel_shouldThrow_whenNotFound() {
        UUID levelId = UUID.randomUUID();
        UpdateSkillLevelRequest request = new UpdateSkillLevelRequest();
        request.setLevelValue(1);
        request.setTitle("Beginner");

        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.updateSkillLevel(levelId, request)
        );
        assertEquals("Skill level not found", exception.getMessage());
    }

    @Test
    void updateSkillLevel_shouldThrow_whenLevelValueUsedByOther() {
        UUID levelId1 = UUID.randomUUID();
        UUID levelId2 = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        
        Skill skill = new Skill();
        skill.setId(skillId);
        
        SkillLevel level1 = new SkillLevel();
        level1.setId(levelId1);
        level1.setSkill(skill);
        level1.setLevelValue(1);

        SkillLevel level2 = new SkillLevel();
        level2.setId(levelId2);
        level2.setSkill(skill);
        level2.setLevelValue(2);

        UpdateSkillLevelRequest request = new UpdateSkillLevelRequest();
        request.setLevelValue(2); // Trying to use level2's value
        request.setTitle("Updated");

        when(skillLevelDataAccess.findById(levelId1)).thenReturn(Optional.of(level1));
        when(skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(skillId)).thenReturn(List.of(level1, level2));

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.updateSkillLevel(levelId1, request)
        );
        assertEquals("Skill level value already exists", exception.getMessage());
    }

    @Test
    void getSkillLevels_shouldReturnLevels() {
        UUID skillId = UUID.randomUUID();
        Skill skill = new Skill();
        skill.setId(skillId);

        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(skillId)).thenReturn(List.of(testSkillLevel));

        List<SkillLevelVo> result = skillService.getSkillLevels(skillId.toString());

        assertNotNull(result);
        assertEquals(1, result.size());
        verify(skillLevelDataAccess).findBySkillIdOrderByLevelValueAsc(skillId);
    }

    @Test
    void getSkillLevels_shouldThrow_whenSkillIdNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.getSkillLevels(null)
        );
        assertEquals("Skill key must not be null", exception.getMessage());
    }

    @Test
    void getSkillLevels_shouldThrow_whenSkillNotFound() {
        UUID skillId = UUID.randomUUID();
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.getSkillLevels(skillId.toString())
        );
        assertEquals("Skill not found", exception.getMessage());
    }

    @Test
    void deleteSkillLevel_shouldDelete_whenValid() {
        UUID levelId = UUID.randomUUID();
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(testSkill);

        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(level));
        when(userSkillDataAccess.existsBySkillLevelId(levelId)).thenReturn(false);
        when(projectSkillDataAccess.existsBySkillLevelId(levelId)).thenReturn(false);

        skillService.deleteSkillLevel(levelId.toString());

        verify(skillLevelDataAccess).delete(level);
    }

    @Test
    void deleteSkillLevel_shouldThrow_whenIdNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.deleteSkillLevel(null)
        );
        assertEquals("Skill level key must not be null", exception.getMessage());
    }

    @Test
    void deleteSkillLevel_shouldThrow_whenInUseByUser() {
        UUID levelId = UUID.randomUUID();
        when(userSkillDataAccess.existsBySkillLevelId(levelId)).thenReturn(true);

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.deleteSkillLevel(levelId.toString())
        );
        assertEquals("Skill level is already in use", exception.getMessage());
    }

    @Test
    void deleteSkillLevel_shouldThrow_whenInUseByProject() {
        UUID levelId = UUID.randomUUID();
        when(userSkillDataAccess.existsBySkillLevelId(levelId)).thenReturn(false);
        when(projectSkillDataAccess.existsBySkillLevelId(levelId)).thenReturn(true);

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.deleteSkillLevel(levelId.toString())
        );
        assertEquals("Skill level is already in use", exception.getMessage());
    }

    @Test
    void deleteSkillLevel_shouldThrow_whenNotFound() {
        UUID levelId = UUID.randomUUID();
        when(userSkillDataAccess.existsBySkillLevelId(levelId)).thenReturn(false);
        when(projectSkillDataAccess.existsBySkillLevelId(levelId)).thenReturn(false);
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.deleteSkillLevel(levelId.toString())
        );
        assertEquals("Skill level not found", exception.getMessage());
    }

    @Test
    void bindUserSkill_shouldThrow_whenUserIdNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.bindUserSkill(null, UUID.randomUUID().toString(), UUID.randomUUID().toString())
        );
        assertEquals("Key must not be null", exception.getMessage());
    }

    @Test
    void bindUserSkill_shouldThrow_whenUserNotFound() {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        when(userGateway.existsUserById(userId)).thenReturn(false);

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.bindUserSkill(userId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("User not found", exception.getMessage());
    }

    @Test
    void bindUserSkill_shouldThrow_whenSkillNotFound() {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.bindUserSkill(userId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("Skill not found", exception.getMessage());
    }

    @Test
    void bindUserSkill_shouldThrow_whenSkillLevelNotFound() {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        Skill skill = new Skill();
        skill.setId(skillId);

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.bindUserSkill(userId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("Skill level not found", exception.getMessage());
    }

    @Test
    void bindUserSkill_shouldThrow_whenAlreadyBound() {
        UUID userId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        Skill skill = new Skill();
        skill.setId(skillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(skill);

        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(level));
        when(userSkillDataAccess.existsByUserIdAndSkillId(userId, skillId)).thenReturn(true);

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.bindUserSkill(userId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("Skill already bind to user", exception.getMessage());
    }

    @Test
    void bindProjectSkill_shouldSave_whenValid() {
        UUID projectId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(skill);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(level));
        when(projectSkillDataAccess.existsByProjectIdAndSkillId(projectId, skillId)).thenReturn(false);

        skillService.bindProjectSkill(projectId.toString(), skillId.toString(), levelId.toString());

        verify(projectSkillDataAccess).save(any(ProjectSkill.class));
    }

    @Test
    void bindProjectSkill_shouldThrow_whenProjectIdNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.bindProjectSkill(null, UUID.randomUUID().toString(), UUID.randomUUID().toString())
        );
        assertEquals("Key must not be null", exception.getMessage());
    }

    @Test
    void bindProjectSkill_shouldThrow_whenProjectNotFound() {
        UUID projectId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.bindProjectSkill(projectId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("Project not found", exception.getMessage());
    }

    @Test
    void bindProjectSkill_shouldThrow_whenSkillNotFound() {
        UUID projectId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        Project project = new Project();
        project.setId(projectId);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.bindProjectSkill(projectId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("Skill not found", exception.getMessage());
    }

    @Test
    void bindProjectSkill_shouldThrow_whenSkillLevelNotFound() {
        UUID projectId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.bindProjectSkill(projectId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("Skill level not found", exception.getMessage());
    }

    @Test
    void bindProjectSkill_shouldThrow_whenAlreadyBound() {
        UUID projectId = UUID.randomUUID();
        UUID skillId = UUID.randomUUID();
        UUID levelId = UUID.randomUUID();

        Project project = new Project();
        project.setId(projectId);
        Skill skill = new Skill();
        skill.setId(skillId);
        SkillLevel level = new SkillLevel();
        level.setId(levelId);
        level.setSkill(skill);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(project));
        when(skillDataAccess.findById(skillId)).thenReturn(Optional.of(skill));
        when(skillLevelDataAccess.findById(levelId)).thenReturn(Optional.of(level));
        when(projectSkillDataAccess.existsByProjectIdAndSkillId(projectId, skillId)).thenReturn(true);

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.bindProjectSkill(projectId.toString(), skillId.toString(), levelId.toString())
        );
        assertEquals("Skill already bind to project", exception.getMessage());
    }

    @Test
    void deleteSkill_shouldDeleteAndEvictRelatedCaches_whenValid() {
        Skill skill = new Skill();
        skill.setId(testSkillId);

        UserSkill binding = new UserSkill();
        binding.setUserId(testUserId);
        binding.setSkill(skill);

        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(skill));
        when(userSkillDataAccess.findBySkillId(testSkillId)).thenReturn(List.of(binding));
        when(skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(testSkillId)).thenReturn(List.of(testSkillLevel));

        Cache currentUserSkillsCache = mock(Cache.class);
        when(cacheManager.getCache("currentUserSkills")).thenReturn(currentUserSkillsCache);

        skillService.deleteSkill(testSkillId);

        verify(userSkillDataAccess).deleteBySkillId(testSkillId);
        verify(projectSkillDataAccess).deleteBySkillId(testSkillId);
        verify(skillLevelDataAccess).deleteBySkillId(testSkillId);
        verify(skillDataAccess).deleteById(testSkillId);
        verify(currentUserSkillsCache).evict("byuser:" + testUserId);
        verify(cacheExecutor).evict("skillLevels", testSkillId, testSkillId.toString());
        verify(cacheExecutor).evict("skillLevels", testSkillLevel.getId(), testSkillLevel.getId().toString());
    }

    @Test
    void deleteSkill_shouldThrow_whenIdNull() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.deleteSkill(null)
        );
        assertEquals("Key must not be null", exception.getMessage());
    }

    @Test
    void deleteSkill_shouldThrow_whenNotFound() {
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.deleteSkill(testSkillId)
        );
        assertEquals("Skill not found", exception.getMessage());
    }

    @Test
    void testSearchCurrentUserSkills_WithDescriptionFilter() {
        setupSecurityContext(testUserId, "test@example.com");

        SkillSearchQuery query = new SkillSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("name");
        query.setSortDir("asc");
        query.setDescription("Programming");

        testSkillVo.setDescription("Java Programming");

        UserSkill userSkill = new UserSkill();
        userSkill.setUserId(testUserId);
        userSkill.setSkill(testSkill);
        userSkill.setSkillLevel(testSkillLevel);

        when(userSkillDataAccess.findByUserId(testUserId)).thenReturn(List.of(userSkill));
        when(userProjectDataAccess.findByUserId(testUserId)).thenReturn(Collections.emptyList());

        PageResult<CurrentUserSkillVo> result = skillService.searchCurrentUserSkills(testUserId, query);

        assertNotNull(result);
        assertEquals(1, result.getContent().size());
    }

    @Test
    void testSearchCurrentUserSkills_WithCreatedByFilter() {
        setupSecurityContext(testUserId, "test@example.com");

        SkillSearchQuery query = new SkillSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("name");
        query.setSortDir("asc");
        query.setCreatedBy("admin");

        testSkillVo.setCreatedBy("admin");

        UserSkill userSkill = new UserSkill();
        userSkill.setUserId(testUserId);
        userSkill.setSkill(testSkill);
        userSkill.setSkillLevel(testSkillLevel);

        when(userSkillDataAccess.findByUserId(testUserId)).thenReturn(List.of(userSkill));
        when(userProjectDataAccess.findByUserId(testUserId)).thenReturn(Collections.emptyList());

        PageResult<CurrentUserSkillVo> result = skillService.searchCurrentUserSkills(testUserId, query);

        assertNotNull(result);
        assertEquals(1, result.getContent().size());
    }
    
    // ========== 個人技能測試 ==========
    
    @Test
    void addPersonalSkill_shouldSave_whenValid() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setSkillLevelId(testSkillLevel.getId().toString());
        
        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillLevelDataAccess.findById(testSkillLevel.getId())).thenReturn(Optional.of(testSkillLevel));
        when(skillMapper.toVo(testSkill)).thenReturn(testSkillVo);
        
        // Act
        SkillVo result = skillService.addPersonalSkill(testUserId, request);
        
        // Assert
        assertNotNull(result);
        assertEquals("Java", result.getName());
        verify(skillDataAccess).save(any(Skill.class));
        verify(userSkillDataAccess).save(any(UserSkill.class));
    }

    @Test
    void addPersonalSkill_shouldCreateLevelFromManualInput_whenNoSkillLevelId() {
        UUID userId = UUID.randomUUID();
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setSkillLevelValue(1);
        request.setSkillLevelTitle("Beginner");
        request.setSkillLevelDescription("Basic");

        SkillLevel createdLevel = new SkillLevel();
        createdLevel.setId(UUID.randomUUID());
        createdLevel.setSkill(testSkill);
        createdLevel.setLevelValue(1);
        createdLevel.setTitle("Beginner");

        setupSecurityContext(userId, "test@example.com");
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillLevelDataAccess.save(any(SkillLevel.class))).thenReturn(createdLevel);
        when(skillMapper.toVo(testSkill)).thenReturn(testSkillVo);

        SkillVo result = skillService.addPersonalSkill(userId, request);

        assertNotNull(result);
        verify(skillLevelDataAccess).save(any(SkillLevel.class));
        verify(userSkillDataAccess).save(argThat(userSkill -> userSkill.getSkillLevel().equals(createdLevel)));
    }

    @Test
    void addPersonalSkill_shouldThrow_whenNoSkillLevelDataProvided() {
        UUID userId = UUID.randomUUID();

        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");

        setupSecurityContext(userId, "test@example.com");
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(testSkill.getId())).thenReturn(List.of());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addPersonalSkill(userId, request)
        );
        assertEquals("Skill level data is required", exception.getMessage());
    }
    
    @Test
    void addPersonalSkill_shouldThrow_whenNameNull() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setDescription("Description");
        
        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                skillService.addPersonalSkill(testUserId, request)
        );
        assertEquals("Name must not be null", exception.getMessage());
    }
    
    @Test
    void addPersonalSkill_shouldThrow_whenNameExists() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        
        when(skillDataAccess.exists(any())).thenReturn(true);
        
        // Act & Assert
        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () ->
                skillService.addPersonalSkill(testUserId, request)
        );
        assertEquals("Name already exists", exception.getMessage());
    }
    
    @Test
    void addPersonalSkill_shouldBindCurrentUser() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        request.setSkillLevelId(testSkillLevel.getId().toString());
        
        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillLevelDataAccess.findById(testSkillLevel.getId())).thenReturn(Optional.of(testSkillLevel));
        when(skillMapper.toVo(testSkill)).thenReturn(testSkillVo);
        
        // Act
        skillService.addPersonalSkill(testUserId, request);
        
        // Assert
        verify(userSkillDataAccess).save(argThat(userSkill ->
                userSkill.getUserId().equals(testUserId) &&
                userSkill.getSkill().equals(testSkill)
        ));
    }
    
    @Test
    void addPersonalSkill_withSkillLevel_shouldBindWithLevel() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        request.setSkillLevelId(testSkillLevel.getId().toString());
        
        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillLevelDataAccess.findById(testSkillLevel.getId())).thenReturn(Optional.of(testSkillLevel));
        when(skillMapper.toVo(testSkill)).thenReturn(testSkillVo);
        
        // Act
        skillService.addPersonalSkill(testUserId, request);
        
        // Assert
        verify(userSkillDataAccess).save(argThat(userSkill ->
                userSkill.getSkillLevel().equals(testSkillLevel)
        ));
    }
    
    @Test
    void updatePersonalSkill_shouldUpdate_whenOwner() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java Updated");
        request.setDescription("Updated Description");
        
        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userSkillDataAccess.existsByUserIdAndSkillId(testUserId, testSkillId)).thenReturn(true);
        
        // Act
        skillService.updatePersonalSkill(testUserId, testSkillId, request);
        
        // Assert
        verify(skillDataAccess).save(argThat(skill ->
                skill.getName().equals("Java Updated") &&
                skill.getDescription().equals("Updated Description")
        ));
    }
    
    @Test
    void updatePersonalSkill_shouldThrow_whenNotOwner() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        
        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userSkillDataAccess.existsByUserIdAndSkillId(testUserId, testSkillId)).thenReturn(false);
        
        // Act & Assert
        AccessDeniedException exception = assertThrows(AccessDeniedException.class, () ->
                skillService.updatePersonalSkill(testUserId, testSkillId, request)
        );
        assertEquals("You are not the owner of this skill", exception.getMessage());
    }

    @Test
    void updatePersonalSkill_shouldThrow_whenAssignedByAdminReadOnly() {
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java Updated");
        request.setDescription("Updated Description");

        testSkill.setCreatedBy(UUID.randomUUID().toString());

        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userSkillDataAccess.existsByUserIdAndSkillId(testUserId, testSkillId)).thenReturn(true);

        AccessDeniedException exception = assertThrows(AccessDeniedException.class, () ->
                skillService.updatePersonalSkill(testUserId, testSkillId, request)
        );
        assertEquals("Skill assigned by admin is read-only", exception.getMessage());
    }

    @Test
    void updatePersonalSkillLevel_shouldUpdateBinding_whenValid() {
        UserSkill userSkill = new UserSkill();
        userSkill.setUserId(testUserId);
        userSkill.setSkill(testSkill);
        userSkill.setSkillLevel(testSkillLevel);

        SkillLevel newLevel = new SkillLevel();
        newLevel.setId(UUID.randomUUID());
        newLevel.setSkill(testSkill);
        newLevel.setLevelValue(2);
        newLevel.setTitle("Intermediate");

        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userSkillDataAccess.existsByUserIdAndSkillId(testUserId, testSkillId)).thenReturn(true);
        when(skillLevelDataAccess.findById(newLevel.getId())).thenReturn(Optional.of(newLevel));
        when(userSkillDataAccess.findByUserIdAndSkillId(testUserId, testSkillId)).thenReturn(List.of(userSkill));

        skillService.updatePersonalSkillLevel(testUserId, testSkillId, newLevel.getId());

        verify(userSkillDataAccess).save(userSkill);
        assertEquals(newLevel, userSkill.getSkillLevel());
    }
    
    @Test
    void updatePersonalSkill_shouldThrow_whenSkillNotFound() {
        // Arrange
        PersonalSkillRequest request = new PersonalSkillRequest();
        request.setName("Java");
        
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.empty());
        
        // Act & Assert
        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.updatePersonalSkill(testUserId, testSkillId, request)
        );
        assertEquals("Skill not found", exception.getMessage());
    }
    
    @Test
    void deletePersonalSkill_shouldOnlyUnbind_whenOwner() {
        // Arrange
        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userSkillDataAccess.existsByUserIdAndSkillId(testUserId, testSkillId)).thenReturn(true);
        
        // Act
        skillService.deletePersonalSkill(testUserId, testSkillId);
        
        // Assert
        verify(userSkillDataAccess).deleteByUserIdAndSkillId(testUserId, testSkillId);
        verify(skillLevelDataAccess, never()).deleteBySkillId(any());
        verify(skillDataAccess, never()).delete(any());
    }
    
    @Test
    void deletePersonalSkill_shouldThrow_whenNotOwner() {
        // Arrange
        setupSecurityContext(testUserId, "test@example.com");
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userSkillDataAccess.existsByUserIdAndSkillId(testUserId, testSkillId)).thenReturn(false);
        
        // Act & Assert
        AccessDeniedException exception = assertThrows(AccessDeniedException.class, () ->
                skillService.deletePersonalSkill(testUserId, testSkillId)
        );
        assertEquals("You are not the owner of this skill", exception.getMessage());
    }
    
    @Test
    void deletePersonalSkill_shouldThrow_whenSkillNotFound() {
        // Arrange
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.empty());
        
        // Act & Assert
        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.deletePersonalSkill(testUserId, testSkillId)
        );
        assertEquals("Skill not found", exception.getMessage());
    }
    
    // ========== 管理者介面測試 ==========
    
    @Test
    void addSkill_shouldBindUsers_whenUserIdsProvided() {
        // Arrange
        UUID userId1 = UUID.randomUUID();
        UUID userId2 = UUID.randomUUID();
        
        CreateSkillRequest request = new CreateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setUserIds(List.of(userId1, userId2));
        request.setSkillLevelId(testSkillLevel.getId());
        
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillDataAccess.findById(testSkill.getId())).thenReturn(Optional.of(testSkill));
        when(userGateway.existsUserById(userId1)).thenReturn(true);
        when(userGateway.existsUserById(userId2)).thenReturn(true);
        when(skillLevelDataAccess.findById(testSkillLevel.getId())).thenReturn(Optional.of(testSkillLevel));
        when(userSkillDataAccess.existsByUserIdAndSkillId(userId1, testSkill.getId())).thenReturn(false);
        when(userSkillDataAccess.existsByUserIdAndSkillId(userId2, testSkill.getId())).thenReturn(false);
        when(skillMapper.toVo(testSkill)).thenReturn(testSkillVo);
        Cache currentUserSkillsCache = mock(Cache.class);
        when(cacheManager.getCache("currentUserSkills")).thenReturn(currentUserSkillsCache);
        
        // Act
        SkillVo result = skillService.addSkill(request);
        
        // Assert
        assertNotNull(result);
        verify(userSkillDataAccess, times(2)).save(any(UserSkill.class));
        verify(currentUserSkillsCache).evict("byuser:" + userId1);
        verify(currentUserSkillsCache).evict("byuser:" + userId2);
    }
    
    @Test
    void addSkill_shouldUseFirstLevel_whenNoSkillLevelIdProvided() {
        // Arrange
        UUID userId = UUID.randomUUID();
        
        CreateSkillRequest request = new CreateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setUserIds(List.of(userId));
        request.setSkillLevelId(null);
        
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillDataAccess.findById(testSkill.getId())).thenReturn(Optional.of(testSkill));
        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(testSkill.getId())).thenReturn(List.of(testSkillLevel));
        when(userSkillDataAccess.existsByUserIdAndSkillId(userId, testSkill.getId())).thenReturn(false);
        when(skillMapper.toVo(testSkill)).thenReturn(testSkillVo);
        
        // Act
        SkillVo result = skillService.addSkill(request);
        
        // Assert
        assertNotNull(result);
        verify(userSkillDataAccess).save(any(UserSkill.class));
    }
    
    @Test
    void addSkill_shouldThrow_whenInvalidUserId() {
        // Arrange
        UUID invalidUserId = UUID.randomUUID();
        
        CreateSkillRequest request = new CreateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setUserIds(List.of(invalidUserId));
        
        when(userGateway.existsUserById(invalidUserId)).thenReturn(false);

        // Act & Assert
        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.addSkill(request)
        );
        assertTrue(exception.getMessage().contains("User not found"));
        verify(skillDataAccess, never()).save(any());
    }

    @Test
    void addSkill_shouldThrow_whenInvalidSkillLevelId() {
        // Arrange
        UUID userId = UUID.randomUUID();
        UUID invalidLevelId = UUID.randomUUID();
        
        CreateSkillRequest request = new CreateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setUserIds(List.of(userId));
        request.setSkillLevelId(invalidLevelId);
        
        when(skillDataAccess.exists(any())).thenReturn(false);
        when(skillDataAccess.save(any(Skill.class))).thenReturn(testSkill);
        when(skillDataAccess.findById(testSkill.getId())).thenReturn(Optional.of(testSkill));
        when(userGateway.existsUserById(userId)).thenReturn(true);
        when(skillLevelDataAccess.findById(invalidLevelId)).thenReturn(Optional.empty());
        
        // Act & Assert
        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class, () ->
                skillService.addSkill(request)
        );
        assertEquals("Skill level not found", exception.getMessage());
    }
    
    @Test
    void updateSkill_shouldRebindUsersAndEvictRemovedMember_whenUserIdsProvided() {
        // Arrange
        UUID userId1 = UUID.randomUUID();
        UUID userId2 = UUID.randomUUID();
        UserSkill existingBinding = new UserSkill();
        existingBinding.setUserId(userId1);
        existingBinding.setSkill(testSkill);
        
        UpdateSkillRequest request = new UpdateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setUserIds(List.of(userId2));
        request.setSkillLevelId(testSkillLevel.getId());
        
        when(userSkillDataAccess.findBySkillId(testSkillId)).thenReturn(List.of(existingBinding));
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userGateway.existsUserById(userId2)).thenReturn(true);
        when(skillLevelDataAccess.findById(testSkillLevel.getId())).thenReturn(Optional.of(testSkillLevel));
        when(userSkillDataAccess.existsByUserIdAndSkillId(userId2, testSkillId)).thenReturn(false);
        
        Cache currentUserSkillsCache = mock(Cache.class);
        when(cacheManager.getCache("currentUserSkills")).thenReturn(currentUserSkillsCache);

        // Act
        skillService.updateSkill(testSkillId, request);
        
        // Assert
        verify(userSkillDataAccess).deleteByUserIdAndSkillId(userId1, testSkillId);
        verify(userSkillDataAccess).save(any(UserSkill.class));
        verify(currentUserSkillsCache).evict("byuser:" + userId1);
        verify(currentUserSkillsCache).evict("byuser:" + userId2);
    }
    
    @Test
    void updateSkill_shouldRemoveAllBindingsAndEvictOldMembers_whenEmptyUserIds() {
        // Arrange
        UUID userId1 = UUID.randomUUID();
        UserSkill existingBinding = new UserSkill();
        existingBinding.setUserId(userId1);
        existingBinding.setSkill(testSkill);
        
        UpdateSkillRequest request = new UpdateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setUserIds(List.of());
        
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        when(userSkillDataAccess.findBySkillId(testSkillId)).thenReturn(List.of(existingBinding));
        Cache currentUserSkillsCache = mock(Cache.class);
        when(cacheManager.getCache("currentUserSkills")).thenReturn(currentUserSkillsCache);
        
        // Act
        skillService.updateSkill(testSkillId, request);
        
        // Assert
        verify(userSkillDataAccess).deleteByUserIdAndSkillId(userId1, testSkillId);
        verify(userSkillDataAccess, never()).save(any(UserSkill.class));
        verify(currentUserSkillsCache).evict("byuser:" + userId1);
    }
    
    @Test
    void updateSkill_shouldNotRebind_whenUserIdsNull() {
        // Arrange
        UpdateSkillRequest request = new UpdateSkillRequest();
        request.setName("Java");
        request.setDescription("Java Programming");
        request.setUserIds(null);
        
        when(skillDataAccess.findById(testSkillId)).thenReturn(Optional.of(testSkill));
        
        // Act
        skillService.updateSkill(testSkillId, request);
        
        // Assert
        verify(userSkillDataAccess, never()).findBySkillId(any());
        verify(userSkillDataAccess, never()).deleteByUserIdAndSkillId(any(), any());
        verify(userSkillDataAccess, never()).save(any(UserSkill.class));
    }

    @Test
    void testStreamSkillsChunked_Success() {
        // Arrange
        Skill skill1 = new Skill();
        skill1.setId(UUID.randomUUID());
        skill1.setName("Skill1");

        Page<Skill> page0 = new PageImpl<>(List.of(skill1), PageRequest.of(0, 10), 1);
        Page<Skill> page1 = new PageImpl<>(List.of(), PageRequest.of(1, 10), 1);

        when(skillDataAccess.findAllPaged(any()))
                .thenReturn(page0)
                .thenReturn(page1);

        // Act
        Flux<ServerSentEvent<List<SkillVo>>> flux = skillService.streamSkillsChunked(10);
        List<ServerSentEvent<List<SkillVo>>> events = flux.collectList().block();

        // Assert
        assertNotNull(events);
        assertFalse(events.isEmpty());
        assertTrue(events.stream().anyMatch(e -> "chunk".equals(e.event())));
        assertTrue(events.stream().anyMatch(e -> "complete".equals(e.event())));
    }

    @Test
    void testStreamSkillsChunked_Empty() {
        // Arrange
        Page<Skill> emptyPage = new PageImpl<>(List.of(), PageRequest.of(0, 10), 0);
        when(skillDataAccess.findAllPaged(any())).thenReturn(emptyPage);

        // Act
        Flux<ServerSentEvent<List<SkillVo>>> flux = skillService.streamSkillsChunked(10);
        List<ServerSentEvent<List<SkillVo>>> events = flux.collectList().block();

        // Assert
        assertNotNull(events);
        assertFalse(events.isEmpty());
        assertTrue(events.stream().anyMatch(e -> "complete".equals(e.event())));
    }

    @Test
    void testStreamSkillsChunked_Error() {
        // Arrange
        when(skillDataAccess.findAllPaged(any())).thenThrow(new RuntimeException("DB error"));

        // Act
        Flux<ServerSentEvent<List<SkillVo>>> flux = skillService.streamSkillsChunked(10);
        List<ServerSentEvent<List<SkillVo>>> events = flux.collectList().block();

        // Assert
        assertNotNull(events);
        assertTrue(events.stream().anyMatch(e -> "error".equals(e.event())));
    }

    @Test
    void skillCurrentUserServiceShouldResolveCurrentUserIdAndDelegate() {
        ISkillService delegate = mock(ISkillService.class);
        when(securityUtil.requireCurrentUserId()).thenReturn(testUserId);
        SkillCurrentUserService wrapper = new SkillCurrentUserService(securityUtil, delegate);

        wrapper.getCurrentUserSkills();
        verify(delegate).getCurrentUserSkills(testUserId);

        SkillSearchQuery query = new SkillSearchQuery();
        wrapper.searchCurrentUserSkills(query);
        verify(delegate).searchCurrentUserSkills(testUserId, query);

        PersonalSkillRequest request = new PersonalSkillRequest();
        wrapper.addPersonalSkill(request);
        verify(delegate).addPersonalSkill(testUserId, request);

        wrapper.updatePersonalSkill(testSkillId, request);
        verify(delegate).updatePersonalSkill(testUserId, testSkillId, request);

        UUID levelId = UUID.randomUUID();
        wrapper.updatePersonalSkillLevel(testSkillId, levelId);
        verify(delegate).updatePersonalSkillLevel(testUserId, testSkillId, levelId);

        wrapper.deletePersonalSkill(testSkillId);
        verify(delegate).deletePersonalSkill(testUserId, testSkillId);

        Map<UUID, UUID> mappings = Map.of(testSkillId, levelId);
        wrapper.rebindCurrentUserSkills(mappings);
        verify(delegate).rebindUserSkills(testUserId, mappings);
    }
}
