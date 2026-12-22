package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Dto.Query.RoleSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateRoleRequest;
import com.example.BackendArchitectureLab.Dto.Request.RoleUsersRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateRoleRequest;
import com.example.BackendArchitectureLab.Service.IRoleService;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.RoleVo;
import com.example.BackendArchitectureLab.Vo.UserVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleControllerTest {

    @Mock
    private IRoleService roleService;

    @InjectMocks
    private RoleController roleController;

    private RoleVo testRole;
    private UUID testId;

    @BeforeEach
    void setUp() {
        testId = UUID.randomUUID();
        testRole = new RoleVo();
        testRole.setId(testId);
        testRole.setName("ROLE_ADMIN");
    }

    @Test
    @DisplayName("Should create role with functions successfully")
    void testCreateRole() {
        CreateRoleRequest request = new CreateRoleRequest();
        request.setName("ROLE_ADMIN");
        when(roleService.addRoleWithFunctions(any(CreateRoleRequest.class))).thenReturn(testRole);

        ResponseType<RoleVo> response = roleController.createRole(request);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        assertEquals(testRole, response.getData());
        verify(roleService).addRoleWithFunctions(request);
    }

    @Test
    @DisplayName("Should stream roles chunked successfully")
    void testStreamRoles() {
        ServerSentEvent<List<RoleVo>> chunkEvent = ServerSentEvent.<List<RoleVo>>builder()
                .event("chunk")
                .id("0")
                .data(List.of(testRole))
                .build();
        ServerSentEvent<List<RoleVo>> completeEvent = ServerSentEvent.<List<RoleVo>>builder()
                .event("complete")
                .data(List.of())
                .build();

        when(roleService.streamRolesChunked(anyInt())).thenReturn(Flux.just(chunkEvent, completeEvent));

        Flux<ServerSentEvent<List<RoleVo>>> stream = roleController.streamRoles(250);

        StepVerifier.create(stream)
                .expectNext(chunkEvent)
                .expectNext(completeEvent)
                .verifyComplete();
        verify(roleService).streamRolesChunked(250);
    }

    @Test
    @DisplayName("Should update role successfully")
    void testUpdateRole() {
        UpdateRoleRequest request = new UpdateRoleRequest();
        request.setName("ROLE_ADMIN");
        when(roleService.updateRoleWithFunctions(eq(testId), any(UpdateRoleRequest.class))).thenReturn(testRole);

        ResponseType<RoleVo> response = roleController.updateRole(testId, request);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        assertEquals(testRole, response.getData());
        verify(roleService).updateRoleWithFunctions(testId, request);
    }

    @Test
    @DisplayName("Should delete role successfully")
    void testDeleteRole() {
        ResponseType<String> response = roleController.deleteRole(testId);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        verify(roleService).deleteRole(testId);
    }

    @Test
    @DisplayName("Should query and bind role users via RESTful endpoints")
    void testRoleUserRelations() {
        UUID userId = UUID.randomUUID();
        RoleUsersRequest request = new RoleUsersRequest();
        request.setUserIds(List.of(userId));

        UserVo userVo = new UserVo();
        userVo.setId(userId.toString());
        FunctionVo functionVo = new FunctionVo();
        functionVo.setId(UUID.randomUUID().toString());
        when(roleService.getRoleById(testId.toString())).thenReturn(testRole);
        when(roleService.getUserByRole(testId.toString())).thenReturn(List.of(userVo));
        when(roleService.getFunctionByRole(testId.toString())).thenReturn(List.of(functionVo));

        ResponseType<RoleVo> bindRes = roleController.bindRoleUsers(testId, request);
        ResponseType<List<UserVo>> usersRes = roleController.getRoleUsers(testId);
        ResponseType<List<FunctionVo>> funcsRes = roleController.getRoleFunctions(testId);
        ResponseType<RoleVo> unbindRes = roleController.unbindRoleUsers(testId, request);

        assertEquals(200, bindRes.getCode());
        assertEquals(1, usersRes.getData().size());
        assertEquals(1, funcsRes.getData().size());
        assertEquals(200, unbindRes.getCode());
        verify(roleService).roleBindUser(testId.toString(), List.of(userId.toString()));
        verify(roleService).roleUnbindUser(testId.toString(), List.of(userId.toString()));
    }

    @Test
    @DisplayName("Should search roles successfully")
    void testSearchRoles() {
        RoleSearchQuery query = new RoleSearchQuery();
        PageResult<RoleVo> pageResult = PageResult.<RoleVo>builder()
                .content(List.of(testRole))
                .totalElements(1L)
                .currentPage(0)
                .pageSize(10)
                .build();
        when(roleService.searchRoles(any(RoleSearchQuery.class))).thenReturn(pageResult);

        ResponseType<PageResult<RoleVo>> response = roleController.searchRoles(query);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        assertEquals(pageResult, response.getData());
        verify(roleService).searchRoles(query);
    }
}
