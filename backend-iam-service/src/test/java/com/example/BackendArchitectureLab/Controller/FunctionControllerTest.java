package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Dto.Query.FunctionSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.FunctionRolesRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateFunctionRequest;
import com.example.BackendArchitectureLab.Service.IFunctionCommandService;
import com.example.BackendArchitectureLab.Service.IFunctionHierarchyService;
import com.example.BackendArchitectureLab.Service.IFunctionQueryService;
import com.example.BackendArchitectureLab.Service.IRoleService;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.RoleVo;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FunctionControllerTest {

    @Mock
    private IFunctionCommandService functionCommandService;

    @Mock
    private IFunctionQueryService functionQueryService;

    @Mock
    private IFunctionHierarchyService functionHierarchyService;

    @Mock
    private IRoleService roleService;

    @InjectMocks
    private FunctionController functionController;

    private FunctionVo testFunction;
    private UUID testId;

    @BeforeEach
    void setUp() {
        testId = UUID.randomUUID();
        testFunction = new FunctionVo();
        testFunction.setId(testId.toString());
        testFunction.setName("USER_MANAGEMENT");
    }

    @Test
    @DisplayName("Should add function successfully")
    void testAddFunction() {
        CreateFunctionRequest request = new CreateFunctionRequest();
        request.setName("USER_MANAGEMENT");
        when(functionCommandService.addFunction(request)).thenReturn(testFunction);

        ResponseType<?> response = functionController.addFunction(request);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        verify(functionCommandService).addFunction(request);
    }

    @Test
    @DisplayName("Should update function successfully")
    void testUpdateFunction() {
        UpdateFunctionRequest request = new UpdateFunctionRequest();
        request.setName("USER_MANAGEMENT");

        ResponseType<String> response = functionController.updateFunction(testId, request);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        verify(functionCommandService).updateFunction(testId, request);
    }

    @Test
    @DisplayName("Should delete function successfully")
    void testDeleteFunction() {
        ResponseType<String> response = functionController.deleteFunction(testId);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        verify(functionCommandService).deleteFunction(testId);
    }

    @Test
    @DisplayName("Should stream functions chunked successfully")
    void testStreamFunctions() {
        ServerSentEvent<List<FunctionVo>> chunkEvent = ServerSentEvent.<List<FunctionVo>>builder()
                .event("chunk")
                .id("0")
                .data(List.of(testFunction))
                .build();
        ServerSentEvent<List<FunctionVo>> completeEvent = ServerSentEvent.<List<FunctionVo>>builder()
                .event("complete")
                .data(List.of())
                .build();

        when(functionQueryService.streamFunctionsChunked(anyInt())).thenReturn(Flux.just(chunkEvent, completeEvent));

        Flux<ServerSentEvent<List<FunctionVo>>> stream = functionController.streamFunctions(250);

        StepVerifier.create(stream)
                .expectNext(chunkEvent)
                .expectNext(completeEvent)
                .verifyComplete();
        verify(functionQueryService).streamFunctionsChunked(250);
    }

    @Test
    @DisplayName("Should save all functions successfully")
    void testSaveAllFunction() {
        BatchFunctionRequest request = new BatchFunctionRequest();
        request.setToDelete(List.of());
        request.setToSave(List.of());
        request.setToSaveChildren(List.of());

        ResponseType<?> response = functionController.saveAllFunction(request);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        verify(functionCommandService).deleteFunctions(request.getToDelete());
        verify(functionCommandService).saveFunctions(request.getToSave());
        verify(functionHierarchyService).saveFunctionNewChild(request.getToSaveChildren());
    }

    @Test
    @DisplayName("Should query, bind and unbind function roles via RESTful endpoints")
    void testFunctionRoleRelations() {
        UUID roleId = UUID.randomUUID();
        FunctionRolesRequest request = new FunctionRolesRequest();
        request.setRoleIds(List.of(roleId));

        RoleVo roleVo = new RoleVo();
        roleVo.setId(roleId);
        when(roleService.getRoleByFunction(testId.toString())).thenReturn(List.of(roleVo));
        when(functionQueryService.getFunctionById(testId.toString())).thenReturn(testFunction);

        ResponseType<List<RoleVo>> rolesRes = functionController.getFunctionRoles(testId);
        ResponseType<FunctionVo> bindRes = functionController.bindFunctionRoles(testId, request);
        ResponseType<FunctionVo> unbindRes = functionController.unbindFunctionRoles(testId, request);

        assertEquals(1, rolesRes.getData().size());
        assertEquals(200, bindRes.getCode());
        assertEquals(200, unbindRes.getCode());
        verify(roleService).functionBindRole(testId.toString(), List.of(roleId.toString()));
        verify(roleService).functionUnbindRole(testId.toString(), List.of(roleId.toString()));
    }

    @Test
    @DisplayName("Should search functions successfully")
    void testSearchFunctions() {
        FunctionSearchQuery query = new FunctionSearchQuery();
        PageResult<FunctionVo> pageResult = PageResult.<FunctionVo>builder()
                .content(List.of(testFunction))
                .totalElements(1L)
                .currentPage(0)
                .pageSize(10)
                .build();
        when(functionQueryService.searchFunctions(any(FunctionSearchQuery.class))).thenReturn(pageResult);

        ResponseType<PageResult<FunctionVo>> response = functionController.searchFunctions(query);

        assertNotNull(response);
        assertEquals(200, response.getCode());
        assertEquals(pageResult, response.getData());
        verify(functionQueryService).searchFunctions(query);
    }
}
