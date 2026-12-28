package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Request.CreateProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.PersonalProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateProjectRequest;
import com.example.BackendArchitectureLab.Vo.ProjectVo;
import com.example.BackendArchitectureLab.Entity.Project;
import com.example.BackendArchitectureLab.Entity.UserProject;
import com.example.BackendArchitectureLab.Exception.ResourceConflictException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.DataAccess.IProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IProjectSkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserProjectDataAccess;
import com.example.BackendArchitectureLab.Mapper.ProjectMapper;
import com.example.BackendArchitectureLab.Service.IProjectUserBindingService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectCommandServiceTest {

    @Mock
    private IProjectDataAccess projectDataAccess;
    @Mock
    private IProjectSkillDataAccess projectSkillDataAccess;
    @Mock
    private IUserProjectDataAccess userProjectDataAccess;
    @Mock
    private ProjectMapper projectMapper;
    @Mock
    private SecurityUtil securityUtil;
    @Mock
    private IProjectUserBindingService projectUserBindingService;
    @Mock
    private TransactionExecutor transactionExecutor;

    @InjectMocks
    private ProjectCommandService projectCommandService;

    private Project testProject;
    private ProjectVo testProjectVo;
    private UUID testId;

    @BeforeEach
    void setUp() {
        lenient().when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        lenient().doAnswer(invocation -> {
            Runnable runnable = invocation.getArgument(0);
            runnable.run();
            return null;
        }).when(transactionExecutor).runWritable(any());

        testId = UUID.randomUUID();
        testProject = new Project();
        testProject.setId(testId);
        testProject.setName("Test Project");
        testProject.setDescription("Test Description");

        testProjectVo = new ProjectVo();
        testProjectVo.setId(testId);
        testProjectVo.setName("Test Project");
        testProjectVo.setDescription("Test Description");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void setupSecurityContext(UUID userId, String email) {
        lenient().when(securityUtil.requireCurrentUserId()).thenReturn(userId);
    }

    @Test
    void addProject_shouldThrow_whenNameExists() {
        CreateProjectRequest request = new CreateProjectRequest();
        request.setName("Demo");

        when(projectDataAccess.findByName("Demo")).thenReturn(List.of(new Project()));

        ResourceConflictException exception = assertThrows(ResourceConflictException.class, () -> projectCommandService.addProject(request));
        assertEquals("Name already exists", exception.getMessage());
    }

    @Test
    void deleteProject_shouldDeleteMappingsAndProjectAndEvictMemberCaches() {
        UUID projectId = UUID.randomUUID();
        UUID memberId = UUID.randomUUID();

        Project existing = new Project();
        existing.setId(projectId);
        UserProject binding = new UserProject();
        binding.setUserId(memberId);
        binding.setProject(existing);

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(existing));
        when(userProjectDataAccess.findByProjectId(projectId)).thenReturn(List.of(binding));

        projectCommandService.deleteProject(projectId);

        verify(projectSkillDataAccess).deleteByProjectId(projectId);
        verify(userProjectDataAccess).deleteByProjectId(projectId);
        verify(projectDataAccess).deleteById(projectId);
        verify(projectUserBindingService).evictUserProjectsCache(memberId);
    }

    @Test
    void updateProject_shouldSaveManagedEntityAndPreserveVersion_whenValid() {
        UUID projectId = UUID.randomUUID();

        Project existing = new Project();
        existing.setId(projectId);
        existing.setName("Original");
        existing.setDescription("Old");
        existing.setVersion(5L);
        existing.setCreatedBy("admin");

        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName("Updated");
        request.setDescription("New Desc");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(existing));

        projectCommandService.updateProject(projectId, request);

        assertEquals("Updated", existing.getName());
        assertEquals("New Desc", existing.getDescription());
        assertEquals(5L, existing.getVersion());
        assertEquals("admin", existing.getCreatedBy());
        verify(projectDataAccess).save(existing);
    }

    @Test
    void updateProject_shouldThrow_whenProjectNotFound() {
        UUID projectId = UUID.randomUUID();
        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName("Updated");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.empty());

        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectCommandService.updateProject(projectId, request));
        assertEquals("Project not found", exception.getMessage());
        verify(projectDataAccess, never()).save(any());
    }

    // ========== 管理者介面測試 ==========

    @Test
    void addProject_shouldBindUsers_whenUserIdsProvided() {
        // Arrange
        UUID userId1 = UUID.randomUUID();
        UUID userId2 = UUID.randomUUID();

        CreateProjectRequest request = new CreateProjectRequest();
        request.setName("Java Project");
        request.setDescription("Java Project Description");
        request.setUserIds(List.of(userId1, userId2));

        ProjectVo projectVo = new ProjectVo();
        projectVo.setName("Java Project");
        projectVo.setDescription("Java Project Description");
        projectVo.setUserIds(List.of(userId1.toString(), userId2.toString()));

        when(projectDataAccess.findByName("Java Project")).thenReturn(Collections.emptyList());
        when(projectDataAccess.save(any(Project.class))).thenReturn(testProject);
        when(projectMapper.toVo(testProject)).thenReturn(projectVo);

        // Act
        ProjectVo result = projectCommandService.addProject(request);

        // Assert
        assertNotNull(result);
        verify(projectUserBindingService).validateUsersExist(List.of(userId1, userId2));
        verify(projectUserBindingService).bindUsersToProject(testProject.getId(), List.of(userId1.toString(), userId2.toString()));
        verify(projectUserBindingService).evictUserProjectsCache(userId1);
        verify(projectUserBindingService).evictUserProjectsCache(userId2);
    }

    @Test
    void addProject_shouldThrow_whenInvalidUserId() {
        // Arrange
        UUID invalidUserId = UUID.randomUUID();

        CreateProjectRequest request = new CreateProjectRequest();
        request.setName("Java Project");
        request.setDescription("Java Project Description");
        request.setUserIds(List.of(invalidUserId));

        doThrow(new IllegalArgumentException("User not found: " + invalidUserId))
                .when(projectUserBindingService).validateUsersExist(any());

        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () ->
                projectCommandService.addProject(request)
        );
        assertTrue(exception.getMessage().contains("User not found"));
    }

    @Test
    void addProject_shouldNotBindUsers_whenUserIdsNull() {
        // Arrange
        CreateProjectRequest request = new CreateProjectRequest();
        request.setName("Java Project");
        request.setDescription("Java Project Description");
        request.setUserIds(null);

        ProjectVo projectVo = new ProjectVo();
        projectVo.setName("Java Project");
        projectVo.setDescription("Java Project Description");

        when(projectDataAccess.findByName("Java Project")).thenReturn(Collections.emptyList());
        when(projectDataAccess.save(any(Project.class))).thenReturn(testProject);
        when(projectMapper.toVo(testProject)).thenReturn(projectVo);

        // Act
        ProjectVo result = projectCommandService.addProject(request);

        // Assert
        assertNotNull(result);
        verify(projectUserBindingService, never()).bindUsersToProject(any(), any());
    }

    @Test
    void addProject_shouldNotBindUsers_whenUserIdsEmpty() {
        // Arrange
        CreateProjectRequest request = new CreateProjectRequest();
        request.setName("Java Project");
        request.setDescription("Java Project Description");
        request.setUserIds(List.of());

        ProjectVo projectVo = new ProjectVo();
        projectVo.setName("Java Project");
        projectVo.setDescription("Java Project Description");

        when(projectDataAccess.findByName("Java Project")).thenReturn(Collections.emptyList());
        when(projectDataAccess.save(any(Project.class))).thenReturn(testProject);
        when(projectMapper.toVo(testProject)).thenReturn(projectVo);

        // Act
        ProjectVo result = projectCommandService.addProject(request);

        // Assert
        assertNotNull(result);
        verify(projectUserBindingService, never()).bindUsersToProject(any(), any());
    }

    @Test
    void updateProject_shouldRebindUsersAndEvictRemovedMember_whenUserIdsProvided() {
        // Arrange
        UUID userId1 = UUID.randomUUID();
        UUID userId2 = UUID.randomUUID();

        UserProject oldBinding = new UserProject();
        oldBinding.setUserId(userId1);
        oldBinding.setProject(testProject);

        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName("Updated Project");
        request.setDescription("Updated Description");
        request.setUserIds(List.of(userId2));

        when(projectDataAccess.findById(testId)).thenReturn(Optional.of(testProject));
        when(userProjectDataAccess.findByProjectId(testId)).thenReturn(List.of(oldBinding));

        // Act
        projectCommandService.updateProject(testId, request);

        // Assert
        verify(projectUserBindingService).validateUsersExist(List.of(userId2));
        verify(userProjectDataAccess).deleteByProjectId(testId);
        verify(projectUserBindingService).bindUsersToProject(testId, List.of(userId2.toString()));
        verify(projectUserBindingService).evictUserProjectsCache(userId1);
        verify(projectUserBindingService).evictUserProjectsCache(userId2);
    }

    @Test
    void updateProject_shouldRemoveAllBindingsAndEvictOldMembers_whenEmptyUserIds() {
        // Arrange
        UUID userId1 = UUID.randomUUID();
        UserProject oldBinding = new UserProject();
        oldBinding.setUserId(userId1);
        oldBinding.setProject(testProject);

        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName("Updated Project");
        request.setDescription("Updated Description");
        request.setUserIds(List.of());

        when(projectDataAccess.findById(testId)).thenReturn(Optional.of(testProject));
        when(userProjectDataAccess.findByProjectId(testId)).thenReturn(List.of(oldBinding));

        // Act
        projectCommandService.updateProject(testId, request);

        // Assert
        verify(userProjectDataAccess).deleteByProjectId(testId);
        verify(projectUserBindingService, never()).bindUsersToProject(any(), any());
        verify(projectUserBindingService).evictUserProjectsCache(userId1);
    }

    @Test
    void updateProject_shouldNotRebind_whenUserIdsNull() {
        // Arrange
        UpdateProjectRequest request = new UpdateProjectRequest();
        request.setName("Updated Project");
        request.setDescription("Updated Description");
        request.setUserIds(null);

        when(projectDataAccess.findById(testId)).thenReturn(Optional.of(testProject));

        // Act
        projectCommandService.updateProject(testId, request);

        // Assert
        verify(userProjectDataAccess, never()).deleteByProjectId(any());
        verify(projectUserBindingService, never()).bindUsersToProject(any(), any());
    }

    // Personal Project Tests

    @Test
    void addPersonalProject_should_whenValid() {
        // Arrange
        UUID userId = UUID.randomUUID();
        setupSecurityContext(userId, "test@example.com");

        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("Personal Project");
        request.setDescription("Personal Description");

        when(projectDataAccess.findByName("Personal Project")).thenReturn(Collections.emptyList());
        when(projectDataAccess.save(any(Project.class))).thenReturn(testProject);
        when(projectMapper.toVo(testProject)).thenReturn(testProjectVo);

        // Act
        ProjectVo result = projectCommandService.addPersonalProject(userId, request);

        // Assert
        assertNotNull(result);
        verify(projectDataAccess).save(any(Project.class));
        verify(userProjectDataAccess).save(any(UserProject.class));
        verify(projectUserBindingService).evictUserProjectsCache(userId);
    }

    @Test
    void addPersonalProject_shouldThrow_whenNameIsNull() {
        // Arrange
        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName(null);
        request.setDescription("Description");

        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectCommandService.addPersonalProject(UUID.randomUUID(), request));
        assertEquals("Name must not be null", exception.getMessage());
    }

    @Test
    void addPersonalProject_shouldThrow_whenNameIsEmpty() {
        // Arrange
        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("   ");
        request.setDescription("Description");

        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectCommandService.addPersonalProject(UUID.randomUUID(), request));
        assertEquals("Name must not be null", exception.getMessage());
    }

    @Test
    void addPersonalProject_shouldThrow_whenNameExists() {
        // Arrange
        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("Existing Project");
        request.setDescription("Description");

        when(projectDataAccess.findByName("Existing Project")).thenReturn(List.of(new Project()));

        // Act & Assert
        ResourceConflictException exception = assertThrows(ResourceConflictException.class,
                () -> projectCommandService.addPersonalProject(UUID.randomUUID(), request));
        assertEquals("Name already exists", exception.getMessage());
    }

    @Test
    void updatePersonalProject_should_whenValid() {
        // Arrange
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        setupSecurityContext(userId, "test@example.com");

        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("Updated Project");
        request.setDescription("Updated Description");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(testProject));
        when(userProjectDataAccess.existsByUserIdAndProjectId(userId, projectId)).thenReturn(true);

        // Act
        projectCommandService.updatePersonalProject(userId, projectId, request);

        // Assert
        verify(projectDataAccess).save(testProject);
        verify(projectUserBindingService).evictUserProjectsCache(userId);
        assertEquals("Updated Project", testProject.getName());
        assertEquals("Updated Description", testProject.getDescription());
    }

    @Test
    void updatePersonalProject_shouldThrow_whenProjectIdIsNull() {
        // Arrange
        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("Updated Project");

        // Act & Assert
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> projectCommandService.updatePersonalProject(UUID.randomUUID(), null, request));
        assertEquals("Project ID must not be null", exception.getMessage());
    }

    @Test
    void updatePersonalProject_shouldThrow_whenProjectNotFound() {
        // Arrange
        UUID projectId = UUID.randomUUID();
        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("Updated Project");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.empty());

        // Act & Assert
        ResourceNotFoundException exception = assertThrows(ResourceNotFoundException.class,
                () -> projectCommandService.updatePersonalProject(UUID.randomUUID(), projectId, request));
        assertEquals("Project not found", exception.getMessage());
    }

    @Test
    void updatePersonalProject_shouldThrow_whenNotOwner() {
        // Arrange
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        setupSecurityContext(userId, "test@example.com");

        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("Updated Project");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(testProject));
        when(userProjectDataAccess.existsByUserIdAndProjectId(userId, projectId)).thenReturn(false);

        // Act & Assert
        AccessDeniedException exception = assertThrows(AccessDeniedException.class,
                () -> projectCommandService.updatePersonalProject(userId, projectId, request));
        assertEquals("You are not the owner of this project", exception.getMessage());
    }

    @Test
    void updatePersonalProject_shouldThrow_whenAssignedByAdminReadOnly() {
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        setupSecurityContext(userId, "test@example.com");

        testProject.setCreatedBy(UUID.randomUUID().toString());
        PersonalProjectRequest request = new PersonalProjectRequest();
        request.setName("Updated Project");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(testProject));
        when(userProjectDataAccess.existsByUserIdAndProjectId(userId, projectId)).thenReturn(true);

        AccessDeniedException exception = assertThrows(AccessDeniedException.class,
                () -> projectCommandService.updatePersonalProject(userId, projectId, request));
        assertEquals("Project assigned by admin is read-only", exception.getMessage());
    }

    @Test
    void deletePersonalProject_should_whenValidAndHasOtherBindings() {
        // Arrange
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        setupSecurityContext(userId, "test@example.com");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(testProject));
        when(userProjectDataAccess.existsByUserIdAndProjectId(userId, projectId)).thenReturn(true);
        when(userProjectDataAccess.existsByProjectId(projectId)).thenReturn(true);

        // Act
        projectCommandService.deletePersonalProject(userId, projectId);

        // Assert
        verify(userProjectDataAccess).deleteByUserIdAndProjectId(userId, projectId);
        verify(projectUserBindingService).evictUserProjectsCache(userId);
        verify(projectDataAccess, never()).deleteById(projectId);
        verify(projectSkillDataAccess, never()).deleteByProjectId(projectId);
    }

    @Test
    void deletePersonalProject_should_whenValidAndNoOtherBindings() {
        // Arrange
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        setupSecurityContext(userId, "test@example.com");

        when(projectDataAccess.findById(projectId)).thenReturn(Optional.of(testProject));
        when(userProjectDataAccess.existsByUserIdAndProjectId(userId, projectId)).thenReturn(true);
        when(userProjectDataAccess.existsByProjectId(projectId)).thenReturn(false);

        // Act
        projectCommandService.deletePersonalProject(userId, projectId);

        // Assert
        verify(userProjectDataAccess).deleteByUserIdAndProjectId(userId, projectId);
        verify(projectSkillDataAccess).deleteByProjectId(projectId);
        verify(projectDataAccess).deleteById(projectId);
    }
}
