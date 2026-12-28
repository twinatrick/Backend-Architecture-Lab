package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IFunctionDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionChildItem;
import com.example.BackendArchitectureLab.Entity.Function;
import com.example.BackendArchitectureLab.Mapper.FunctionMapper;
import com.example.BackendArchitectureLab.Service.IFunctionHierarchyService;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FunctionHierarchyService implements IFunctionHierarchyService {
    private final IFunctionDataAccess functionDataAccess;
    private final FunctionMapper functionMapper;

    @Transactional
    @Override
    @CacheEvict(value = "functions", allEntries = true)
    public List<FunctionVo> saveFunctionNewChild(List<BatchFunctionChildItem> items) {
        Date date = new Date();
        Sort sort = Sort.by(Sort.Direction.ASC, "sort");
        if (items == null || items.isEmpty()) {
            return functionDataAccess.findAll(sort).stream().map(functionMapper::toVo).toList();
        }
        List<String> grandParentIds = items.stream()
                .filter(Objects::nonNull)
                .map(BatchFunctionChildItem::getGrandParentId)
                .filter(Objects::nonNull)
                .toList();
        List<Function> candidateParents = grandParentIds.isEmpty()
                ? new ArrayList<>()
                : functionDataAccess.findAllByGrandParentId(grandParentIds);

        List<Function> saveFunctions = new ArrayList<>();
        for (BatchFunctionChildItem item : items) {
            if (item == null) {
                continue;
            }
            if (item.getName() == null || item.getName().isBlank()) {
                throw new IllegalArgumentException("Name must not be null");
            }
            String resolvedParent = normalizeAndValidateParent(item.getParent());
            for (Function parent : candidateParents) {
                if (Objects.equals(parent.getName(), item.getParentName())
                        && Integer.valueOf(2).equals(parent.getType())
                        && Objects.equals(parent.getParent(), item.getGrandParentId())
                        && parent.getId() != null) {
                    resolvedParent = parent.getId().toString();
                    break;
                }
            }
            Function temp = new Function();
            temp.setName(item.getName());
            temp.setParent(resolvedParent);
            temp.setSort(item.getSort());
            temp.setType(3);
            saveFunctions.add(temp);
        }

        if (!saveFunctions.isEmpty()) {
            functionDataAccess.saveAll(saveFunctions);
        }
        log.debug("grandParentIds.size={}", grandParentIds.size());
        log.debug("saveFunctionNewChildTime={}s", (new Date().getTime() - date.getTime()) / 1000);
        return functionDataAccess.findAll(sort).stream().map(functionMapper::toVo).toList();
    }

    private String normalizeAndValidateParent(String rawParent) {
        if (rawParent == null || rawParent.isEmpty()) {
            return "";
        }
        try {
            return UUID.fromString(rawParent).toString();
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("父層功能識別碼必須為空字串或合法 UUID 格式", ex);
        }
    }
}
