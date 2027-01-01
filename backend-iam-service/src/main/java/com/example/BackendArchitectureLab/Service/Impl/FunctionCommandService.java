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
import com.example.BackendArchitectureLab.Service.IFunctionCommandService;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.IamLocalCacheManager;
import com.example.BackendArchitectureLab.Vo.FunctionVo;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FunctionCommandService implements IFunctionCommandService {
    private final IFunctionDataAccess functionDataAccess;
    private final IRoleFunctionDataAccess roleFunctionDataAccess;
    private final FunctionMapper functionMapper;
    private final IamLocalCacheManager iamLocalCacheManager;
    private final CacheExecutor cacheExecutor;

    @Override
    @Transactional
    @Caching(put = {
        @CachePut(value = "functions", key = "#result.id"),
        @CachePut(value = "functions", key = "'byname:' + #result.name")
    }, evict = {
        @CacheEvict(value = "functions", key = "'bynameparent:' + #result.name + ':' + (#result.parent != null ? #result.parent : '')"),
        @CacheEvict(value = "functions", key = "'all'")
    })
    public FunctionVo addFunction(CreateFunctionRequest request) {
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        String normalizedParent = normalizeAndValidateParent(request.getParent());
        if (!functionDataAccess.findFunctionByNameAndParent(request.getName(), normalizedParent).isEmpty()) {
            throw ResourceConflictException.duplicateName("Name already exists");
        }
        Function function = new Function();
        function.setName(request.getName());
        function.setParent(normalizedParent);
        function.setSort(request.getSort());
        function.setType(request.getType());

        FunctionVo saved = functionMapper.toVo(functionDataAccess.save(function));
        evictLocalPermissionCache();
        return saved;
    }

    @Override
    @Transactional
    @Caching(evict = {
        @CacheEvict(value = "functions", key = "#id.toString()", condition = "#id != null"),
        @CacheEvict(value = "functions", key = "'all'"),
        @CacheEvict(value = "roles", allEntries = true),
        @CacheEvict(value = "roleFunctions", allEntries = true),
        @CacheEvict(value = "userPermissionsVo", allEntries = true),
        @CacheEvict(value = "userInfo", allEntries = true)
    })
    public void updateFunction(UUID id, UpdateFunctionRequest request) {
        if (id == null) {
            throw new IllegalArgumentException("Key must not be null");
        }
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        Function existing = functionDataAccess.findById(id).orElseThrow(
                () -> new ResourceNotFoundException("Function not found")
        );
        String oldName = existing.getName();
        String oldParent = existing.getParent() != null ? existing.getParent() : "";
        String normalizedParent = normalizeAndValidateParent(request.getParent());
        boolean duplicateSibling = functionDataAccess.findFunctionByNameAndParent(request.getName(), normalizedParent)
                .stream()
                .anyMatch(sibling -> sibling.getId() != null && !sibling.getId().equals(id));
        if (duplicateSibling) {
            throw ResourceConflictException.duplicateName("Name already exists");
        }
        existing.setName(request.getName());
        existing.setParent(normalizedParent);
        existing.setSort(request.getSort());
        existing.setType(request.getType());
        functionDataAccess.save(existing);

        cacheExecutor.evict(
                "functions",
                id.toString(),
                id,
                "all",
                "byname:" + oldName,
                "bynameparent:" + oldName + ":" + oldParent,
                "byname:" + request.getName(),
                "bynameparent:" + request.getName() + ":" + normalizedParent
        );
        evictLocalPermissionCache();
    }

    @Override
    @Transactional
    @Caching(evict = {
        @CacheEvict(value = "functions", allEntries = true),
        @CacheEvict(value = "roles", allEntries = true),
        @CacheEvict(value = "roleFunctions", allEntries = true),
        @CacheEvict(value = "userPermissionsVo", allEntries = true),
        @CacheEvict(value = "userInfo", allEntries = true)
    })
    public void deleteFunction(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Key must not be null");
        }
        List<UUID> subtreeIds = functionDataAccess.collectSubtreeIds(List.of(id));
        roleFunctionDataAccess.deleteByFunctionIds(subtreeIds);
        functionDataAccess.deleteByIds(subtreeIds);
        evictLocalPermissionCache();
    }

    @Transactional
    @Override
    @Caching(evict = {
        @CacheEvict(value = "functions", allEntries = true),
        @CacheEvict(value = "roles", allEntries = true),
        @CacheEvict(value = "roleFunctions", allEntries = true),
        @CacheEvict(value = "userPermissionsVo", allEntries = true),
        @CacheEvict(value = "userInfo", allEntries = true)
    })
    public void deleteFunctions(List<BatchFunctionDeleteItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        List<UUID> rootIds = items.stream()
                .filter(Objects::nonNull)
                .map(BatchFunctionDeleteItem::getId)
                .filter(Objects::nonNull)
                .toList();
        if (rootIds.isEmpty()) {
            return;
        }
        List<UUID> subtreeIds = functionDataAccess.collectSubtreeIds(rootIds);
        roleFunctionDataAccess.deleteByFunctionIds(subtreeIds);
        functionDataAccess.deleteByIds(subtreeIds);
        evictLocalPermissionCache();
    }

    @Transactional
    @Override
    @Caching(evict = {
        @CacheEvict(value = "functions", allEntries = true),
        @CacheEvict(value = "roles", allEntries = true),
        @CacheEvict(value = "roleFunctions", allEntries = true),
        @CacheEvict(value = "userPermissionsVo", allEntries = true),
        @CacheEvict(value = "userInfo", allEntries = true)
    })
    public void saveFunctions(List<BatchFunctionUpsertItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        List<UUID> existingIds = items.stream()
                .filter(Objects::nonNull)
                .map(BatchFunctionUpsertItem::getId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<UUID, Function> existingMap = existingIds.isEmpty()
                ? Map.of()
                : functionDataAccess.findAllById(existingIds).stream()
                        .filter(entity -> entity.getId() != null)
                        .collect(Collectors.toMap(Function::getId, entity -> entity, (first, second) -> first));

        List<Function> entitiesToSave = new ArrayList<>();
        for (BatchFunctionUpsertItem item : items) {
            if (item == null) {
                continue;
            }
            if (item.getName() == null || item.getName().isBlank()) {
                throw new IllegalArgumentException("Name must not be null");
            }
            Function target = item.getId() != null ? existingMap.get(item.getId()) : null;
            if (target == null) {
                target = new Function();
                target.setId(item.getId());
            }
            target.setName(item.getName());
            target.setParent(normalizeAndValidateParent(item.getParent()));
            target.setSort(item.getSort());
            target.setType(item.getType());
            entitiesToSave.add(target);
        }

        if (!entitiesToSave.isEmpty()) {
            functionDataAccess.saveAll(entitiesToSave);
            evictLocalPermissionCache();
        }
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

    private void evictLocalPermissionCache() {
        iamLocalCacheManager.evictAllPermissions();
    }
}
