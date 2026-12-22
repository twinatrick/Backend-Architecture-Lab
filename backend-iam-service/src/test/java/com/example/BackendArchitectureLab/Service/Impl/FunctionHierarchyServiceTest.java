package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IFunctionDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionChildItem;
import com.example.BackendArchitectureLab.Entity.Function;
import com.example.BackendArchitectureLab.Mapper.FunctionMapper;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Sort;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for FunctionHierarchyService.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FunctionHierarchyServiceTest {

    @Mock
    private IFunctionDataAccess functionDataAccess;

    @Mock
    private FunctionMapper functionMapper;

    @InjectMocks
    private FunctionHierarchyService functionHierarchyService;

    private UUID testId;
    private Function testFunction;

    @BeforeEach
    void setUp() {
        testId = UUID.randomUUID();

        testFunction = new Function();
        testFunction.setId(testId);
        testFunction.setName("Test Function");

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
    void testSaveFunctionNewChild_Success() {
        BatchFunctionChildItem item = new BatchFunctionChildItem();
        item.setName("Child Function");
        item.setParentName("Parent Function");
        item.setGrandParentId("grand-parent-id");
        item.setSort("1");

        Function parentFunction = new Function();
        parentFunction.setId(UUID.randomUUID());
        parentFunction.setName("Parent Function");
        parentFunction.setParent("grand-parent-id");
        parentFunction.setType(2);

        List<Function> parentFunctions = Collections.singletonList(parentFunction);
        Sort sort = Sort.by(Sort.Direction.ASC, "sort");

        when(functionDataAccess.findAllByGrandParentId(anyList())).thenReturn(parentFunctions);
        when(functionDataAccess.saveAll(anyList())).thenReturn(Collections.emptyList());
        when(functionDataAccess.findAll(sort)).thenReturn(Collections.emptyList());

        List<FunctionVo> result = functionHierarchyService.saveFunctionNewChild(Collections.singletonList(item));

        assertNotNull(result);
        verify(functionDataAccess).findAllByGrandParentId(anyList());
        verify(functionDataAccess).saveAll(anyList());
        verify(functionDataAccess).findAll(sort);
    }

    @Test
    void testSaveFunctionNewChild_WithEmptyList_ReturnsAllFunctions() {
        Sort sort = Sort.by(Sort.Direction.ASC, "sort");
        List<Function> allFunctions = Arrays.asList(testFunction, new Function());

        when(functionDataAccess.findAll(sort)).thenReturn(allFunctions);

        List<FunctionVo> result = functionHierarchyService.saveFunctionNewChild(Collections.emptyList());

        assertEquals(2, result.size());
        verify(functionDataAccess).findAll(sort);
        verify(functionDataAccess, never()).findAllByGrandParentId(anyList());
        verify(functionDataAccess, never()).saveAll(anyList());
    }

    @Test
    void testSaveFunctionNewChild_EmptyGrandParentId_StillFetchesParents() {
        BatchFunctionChildItem item = new BatchFunctionChildItem();
        item.setName("Child Function");
        item.setParentName("Parent Function");
        item.setGrandParentId("");
        item.setSort("1");

        Sort sort = Sort.by(Sort.Direction.ASC, "sort");

        when(functionDataAccess.findAllByGrandParentId(anyList())).thenReturn(Collections.emptyList());
        when(functionDataAccess.saveAll(anyList())).thenReturn(Collections.emptyList());
        when(functionDataAccess.findAll(sort)).thenReturn(Collections.emptyList());

        functionHierarchyService.saveFunctionNewChild(Collections.singletonList(item));

        verify(functionDataAccess).findAllByGrandParentId(anyList());
        verify(functionDataAccess).saveAll(anyList());
    }
}
