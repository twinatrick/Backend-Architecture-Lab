package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IFunctionDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IRoleFunctionDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionDeleteItem;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionUpsertItem;
import com.example.BackendArchitectureLab.Dto.Request.CreateFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateFunctionRequest;
import com.example.BackendArchitectureLab.Entity.Function;
import com.example.BackendArchitectureLab.Exception.ResourceConflictException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Mapper.FunctionMapper;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.IamLocalCacheManager;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for FunctionCommandService.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FunctionCommandServiceTest {

    @Mock
    private IFunctionDataAccess functionDataAccess;

    @Mock
    private IRoleFunctionDataAccess roleFunctionDataAccess;

    @Mock
    private FunctionMapper functionMapper;

    @Mock
    private CacheExecutor cacheExecutor;

    @Mock
    private IamLocalCacheManager iamLocalCacheManager;

    @InjectMocks
    private FunctionCommandService functionCommandService;

    private UUID testId;
    private Function testFunction;

    @BeforeEach
    void setUp() {
        testId = UUID.randomUUID();

        testFunction = new Function();
        testFunction.setId(testId);
        testFunction.setName("Test Function");
        testFunction.setParent("old-parent");

        when(functionMapper.toVo(any(Function.class))).thenAnswer(invocation -> {
            Function function = invocation.getArgument(0);
            FunctionVo vo = new FunctionVo();
            if (function.getId() != null) {
                vo.setId(function.getId().toString());
            }
            vo.setName(function.getName());
            vo.setParent(function.getParent());
            vo.setSort(function.getSort());
            vo.setType(function.getType());
            return vo;
        });
    }

    @Test
    void testAddFunction_Success() {
        CreateFunctionRequest newFunction = new CreateFunctionRequest();
        newFunction.setName("New Function");

        when(functionDataAccess.findFunctionByNameAndParent("New Function", "")).thenReturn(List.of());
        when(functionDataAccess.save(any(Function.class))).thenAnswer(invocation -> invocation.getArgument(0));

        FunctionVo result = functionCommandService.addFunction(newFunction);

        assertNotNull(result);
        assertEquals("New Function", result.getName());
        verify(functionDataAccess).findFunctionByNameAndParent("New Function", "");
        verify(functionDataAccess).save(any(Function.class));
    }

    @Test
    void testAddFunction_NameNull_ThrowsException() {
        CreateFunctionRequest functionWithoutName = new CreateFunctionRequest();
        functionWithoutName.setName(null);

        Exception exception = assertThrows(IllegalArgumentException.class,
                () -> functionCommandService.addFunction(functionWithoutName));

        assertEquals("Name must not be null", exception.getMessage());
        verify(functionDataAccess, never()).save(any());
    }

    @Test
    void testAddFunction_NameAlreadyExists_ThrowsException() {
        CreateFunctionRequest newFunction = new CreateFunctionRequest();
        newFunction.setName("Existing Function");

        when(functionDataAccess.findFunctionByNameAndParent("Existing Function", ""))
                .thenReturn(List.of(testFunction));

        Exception exception = assertThrows(ResourceConflictException.class,
                () -> functionCommandService.addFunction(newFunction));

        assertEquals("Name already exists", exception.getMessage());
        verify(functionDataAccess, never()).save(any());
    }

    @Test
    void testUpdateFunction_Success_UpdatesManagedEntityAndEvictsOldAndNewCacheKeys() {
        String newParentUuid = "00000000-0000-0000-0000-000000000002";
        UpdateFunctionRequest updateReq = new UpdateFunctionRequest();
        updateReq.setName("Renamed Function");
        updateReq.setParent(newParentUuid);
        updateReq.setSort("2");
        updateReq.setType(3);

        when(functionDataAccess.findById(testId)).thenReturn(Optional.of(testFunction));
        when(functionDataAccess.findFunctionByNameAndParent("Renamed Function", newParentUuid)).thenReturn(List.of());
        when(functionDataAccess.save(any(Function.class))).thenAnswer(invocation -> invocation.getArgument(0));

        functionCommandService.updateFunction(testId, updateReq);

        verify(functionDataAccess).save(testFunction);
        assertEquals("Renamed Function", testFunction.getName());
        assertEquals(newParentUuid, testFunction.getParent());
        verify(cacheExecutor).evict(
                "functions",
                testId.toString(),
                testId,
                "all",
                "byname:Test Function",
                "bynameparent:Test Function:old-parent",
                "byname:Renamed Function",
                "bynameparent:Renamed Function:" + newParentUuid
        );
    }

    @Test
    void testAddFunction_NonUuidNonEmptyParent_ThrowsIllegalArgumentException() {
        CreateFunctionRequest invalidReq = new CreateFunctionRequest();
        invalidReq.setName("Child Function");
        invalidReq.setParent("not-a-uuid");

        assertThrows(IllegalArgumentException.class,
                () -> functionCommandService.addFunction(invalidReq));
        verify(functionDataAccess, never()).save(any());
    }

    @Test
    void testUpdateFunction_IdNull_ThrowsException() {
        UpdateFunctionRequest req = new UpdateFunctionRequest();
        req.setName("Test");

        Exception exception = assertThrows(IllegalArgumentException.class,
                () -> functionCommandService.updateFunction(null, req));

        assertEquals("Key must not be null", exception.getMessage());
        verify(functionDataAccess, never()).save(any());
    }

    @Test
    void testUpdateFunction_NameNull_ThrowsException() {
        UpdateFunctionRequest functionWithoutName = new UpdateFunctionRequest();
        functionWithoutName.setName(null);

        Exception exception = assertThrows(IllegalArgumentException.class,
                () -> functionCommandService.updateFunction(testId, functionWithoutName));

        assertEquals("Name must not be null", exception.getMessage());
        verify(functionDataAccess, never()).save(any());
    }

    @Test
    void testUpdateFunction_NonExistentId_ThrowsException() {
        UUID nonExistentId = UUID.randomUUID();
        UpdateFunctionRequest updateReq = new UpdateFunctionRequest();
        updateReq.setName("Non-existent Function");

        when(functionDataAccess.findById(nonExistentId)).thenReturn(Optional.empty());

        Exception exception = assertThrows(ResourceNotFoundException.class,
                () -> functionCommandService.updateFunction(nonExistentId, updateReq));

        assertEquals("Function not found", exception.getMessage());
        verify(functionDataAccess, never()).save(any());
    }

    @Test
    void testDeleteFunction_Success() {
        List<UUID> subtreeIds = List.of(testId);
        when(functionDataAccess.collectSubtreeIds(List.of(testId))).thenReturn(subtreeIds);
        doNothing().when(roleFunctionDataAccess).deleteByFunctionIds(subtreeIds);
        doNothing().when(functionDataAccess).deleteByIds(subtreeIds);

        functionCommandService.deleteFunction(testId);

        verify(functionDataAccess).collectSubtreeIds(List.of(testId));
        verify(roleFunctionDataAccess).deleteByFunctionIds(subtreeIds);
        verify(functionDataAccess).deleteByIds(subtreeIds);
    }

    @Test
    void testDeleteFunction_IdNull_ThrowsException() {
        Exception exception = assertThrows(IllegalArgumentException.class,
                () -> functionCommandService.deleteFunction(null));

        assertEquals("Key must not be null", exception.getMessage());
        verify(roleFunctionDataAccess, never()).deleteByFunctionIds(any());
        verify(functionDataAccess, never()).deleteByIds(any());
    }

    @Test
    void testDeleteFunctions_WithList_Success() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        List<UUID> subtreeIds = List.of(id1, id2);

        BatchFunctionDeleteItem item1 = new BatchFunctionDeleteItem();
        item1.setId(id1);
        BatchFunctionDeleteItem item2 = new BatchFunctionDeleteItem();
        item2.setId(id2);

        when(functionDataAccess.collectSubtreeIds(List.of(id1, id2))).thenReturn(subtreeIds);
        doNothing().when(roleFunctionDataAccess).deleteByFunctionIds(subtreeIds);
        doNothing().when(functionDataAccess).deleteByIds(subtreeIds);

        functionCommandService.deleteFunctions(Arrays.asList(item1, item2));

        verify(functionDataAccess).collectSubtreeIds(List.of(id1, id2));
        verify(roleFunctionDataAccess).deleteByFunctionIds(subtreeIds);
        verify(functionDataAccess).deleteByIds(subtreeIds);
    }

    @Test
    void testDeleteFunctions_WithEmptyList_DoesNothing() {
        functionCommandService.deleteFunctions(Collections.emptyList());

        verify(functionDataAccess, never()).findAllById(anyList());
        verify(roleFunctionDataAccess, never()).deleteAllByFunctionIn(anyList());
        verify(functionDataAccess, never()).deleteAll(anyList());
    }

    @Test
    void testSaveFunctions_Success() {
        String parentUuid = "00000000-0000-0000-0000-000000000003";
        BatchFunctionUpsertItem item = new BatchFunctionUpsertItem();
        item.setId(testId);
        item.setName("Function 1");
        item.setParent(parentUuid);
        item.setSort("1");
        item.setType(1);

        when(functionDataAccess.findAllById(List.of(testId))).thenReturn(List.of(testFunction));
        when(functionDataAccess.saveAll(anyList())).thenReturn(Collections.emptyList());

        functionCommandService.saveFunctions(Collections.singletonList(item));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Function>> captor = ArgumentCaptor.forClass(List.class);
        verify(functionDataAccess).saveAll(captor.capture());

        List<Function> savedFunctions = captor.getValue();
        assertEquals(1, savedFunctions.size());
        assertEquals("Function 1", savedFunctions.get(0).getName());
        assertEquals(parentUuid, savedFunctions.get(0).getParent());
    }

    @Test
    void testSaveFunctions_WithEmptyList_DoesNothing() {
        functionCommandService.saveFunctions(Collections.emptyList());

        verify(functionDataAccess, never()).saveAll(anyList());
    }
}
