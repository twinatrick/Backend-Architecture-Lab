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
import com.example.BackendArchitectureLab.Entity.Project;
import com.example.BackendArchitectureLab.Entity.ProjectSkill;
import com.example.BackendArchitectureLab.Entity.Skill;
import com.example.BackendArchitectureLab.Entity.SkillLevel;
import com.example.BackendArchitectureLab.Entity.UserProject;
import com.example.BackendArchitectureLab.Entity.UserSkill;
import com.example.BackendArchitectureLab.Exception.ResourceConflictException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Service.ISkillService;
import com.example.BackendArchitectureLab.Util.BatchCacheHelper;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.DataAccess.IProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IProjectSkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ISkillDataAccess;
import com.example.BackendArchitectureLab.DataAccess.ISkillLevelDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserProjectDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserSkillDataAccess;
import com.example.BackendArchitectureLab.Mapper.SkillMapper;
import com.example.BackendArchitectureLab.Service.IUserGateway;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Util.UuidParseUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.domain.Example;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SkillService implements ISkillService {
    private static final SearchSortPolicy SEARCH_SORT_POLICY = new SearchSortPolicy(
            "id", "name", "description", "createdBy", "updatedBy", "createdTime", "updatedTime"
    );
    private static final SearchSortPolicy SKILL_LEVEL_SEARCH_POLICY = new SearchSortPolicy(
            "id", "levelValue", "title", "description", "createdBy", "updatedBy", "createdTime", "updatedTime"
    );

    private final ISkillDataAccess skillDataAccess;
    private final IProjectDataAccess projectDataAccess;
    private final ISkillLevelDataAccess skillLevelDataAccess;
    private final IUserSkillDataAccess userSkillDataAccess;
    private final IUserProjectDataAccess userProjectDataAccess;
    private final IProjectSkillDataAccess projectSkillDataAccess;
    private final SkillMapper skillMapper;
    private final CacheManager cacheManager;
    private final StringRedisTemplate stringRedisTemplate;
    private final IUserGateway userGateway;
    private final TransactionExecutor transactionExecutor;
    private final CacheExecutor cacheExecutor;

    @Override
    @Caching(put = {
            @CachePut(value = "skills", key = "#result.id")
    }, evict = {
            @CacheEvict(value = "skills", key = "'all'")
    })
    public SkillVo addSkill(CreateSkillRequest request) {
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        List<UUID> requestedUserIds = request.getUserIds();
        if (requestedUserIds != null && !requestedUserIds.isEmpty()) {
            if (requestedUserIds.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("User ID must not be null");
            }
            validateUsersExist(requestedUserIds);
        }
        return transactionExecutor.executeWritable(() -> {
            Skill probe = new Skill();
            probe.setName(request.getName());
            if (skillDataAccess.exists(Example.of(probe))) {
                throw ResourceConflictException.duplicateName("Name already exists");
            }

            Skill skill = new Skill();
            skill.setName(request.getName());
            skill.setDescription(request.getDescription());
            Skill savedSkill = skillDataAccess.save(skill);

            if (requestedUserIds != null && !requestedUserIds.isEmpty()) {
                bindUsersToSkill(savedSkill.getId(), requestedUserIds, request.getSkillLevelId());
                for (UUID userId : new LinkedHashSet<>(requestedUserIds)) {
                    evictCurrentUserSkills(userId);
                }
            }

            SkillVo result = skillMapper.toVo(savedSkill);
            if (requestedUserIds != null && !requestedUserIds.isEmpty()) {
                result.setUserIds(requestedUserIds.stream().map(UUID::toString).toList());
                result.setSkillLevelId(request.getSkillLevelId() == null ? null : request.getSkillLevelId().toString());
            }
            return result;
        });
    }

    @Override
    @Caching(evict = {
            @CacheEvict(value = "skills", key = "#id"),
            @CacheEvict(value = "skills", key = "'all'")
    })
    public void updateSkill(UUID id, UpdateSkillRequest request) {
        if (id == null) {
            throw new IllegalArgumentException("Key must not be null");
        }
        if (request == null || request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        List<UUID> requestedUserIds = request.getUserIds();
        if (requestedUserIds != null && !requestedUserIds.isEmpty()) {
            if (requestedUserIds.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("User ID must not be null");
            }
            validateUsersExist(requestedUserIds);
        }
        transactionExecutor.runWritable(() -> {
            Skill skill = skillDataAccess.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
            skill.setName(request.getName());
            skill.setDescription(request.getDescription());
            skillDataAccess.save(skill);

            if (requestedUserIds != null) {
                Set<UUID> affectedUsers = new LinkedHashSet<>();
                List<UserSkill> existingBindings = userSkillDataAccess.findBySkillId(id);
                for (UserSkill userSkill : existingBindings) {
                    if (userSkill.getUserId() != null) {
                        affectedUsers.add(userSkill.getUserId());
                    }
                    userSkillDataAccess.deleteByUserIdAndSkillId(userSkill.getUserId(), id);
                }

                if (!requestedUserIds.isEmpty()) {
                    bindUsersToSkill(id, requestedUserIds, request.getSkillLevelId());
                    affectedUsers.addAll(requestedUserIds);
                }

                for (UUID userId : affectedUsers) {
                    evictCurrentUserSkills(userId);
                }
            }
        });
    }

    /**
     * 綁定多個使用者到技能
     *
     * @param skillId 技能 ID
     * @param userIds 使用者 ID 列表
     * @param skillLevelId 技能等級 ID（可選）
     */
    private void bindUsersToSkill(UUID skillId, List<UUID> userIds, UUID skillLevelId) {
        Skill skill = skillDataAccess.findById(skillId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));

        // 取得技能等級（如果提供）
        SkillLevel skillLevel = null;
        if (skillLevelId != null) {
            skillLevel = skillLevelDataAccess.findById(skillLevelId)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));

            // 驗證技能等級是否屬於該技能
            if (!skillLevel.getSkill().getId().equals(skillId)) {
                throw new IllegalArgumentException("Skill level does not belong to this skill");
            }
        } else {
            // 如果沒有提供技能等級，使用該技能的第一個等級
            List<SkillLevel> levels = skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(skillId);
            if (!levels.isEmpty()) {
                skillLevel = levels.getFirst();
            }
        }

        Set<UUID> targetUserIds = new LinkedHashSet<>(userIds);

        // 綁定每個使用者
        for (UUID userId : targetUserIds) {
            // 檢查是否已存在綁定
            if (!userSkillDataAccess.existsByUserIdAndSkillId(userId, skillId)) {
                UserSkill userSkill = new UserSkill();
                userSkill.setUserId(userId);
                userSkill.setSkill(skill);
                userSkill.setSkillLevel(skillLevel);
                userSkillDataAccess.save(userSkill);
            }
        }
    }

    /**
     * 在交易外驗證所有使用者存在（同步 Feign 呼叫不應占用資料庫交易）
     *
     * @param userIds 要驗證的使用者 ID 集合
     * @throws IllegalArgumentException 當任一使用者不存在時拋出
     */
    private void validateUsersExist(List<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (UUID userId : userIds) {
            if (!userGateway.existsUserById(userId)) {
                throw new ResourceNotFoundException("User not found");
            }
        }
    }

    @Override
    @Transactional
    public SkillLevelVo addSkillLevel(CreateSkillLevelRequest request) {
        if (request == null || request.getSkillId() == null) {
            throw new IllegalArgumentException("Skill key must not be null");
        }
        UUID skillId = request.getSkillId();
        validateLevelInput(request.getLevelValue(), request.getTitle());

        Skill skill = skillDataAccess.findById(skillId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
        if (skillLevelDataAccess.existsBySkillIdAndLevelValue(skillId, request.getLevelValue())) {
            throw new ResourceConflictException("Skill level value already exists");
        }

        SkillLevel skillLevel = new SkillLevel();
        skillLevel.setSkill(skill);
        skillLevel.setLevelValue(request.getLevelValue());
        skillLevel.setTitle(request.getTitle());
        skillLevel.setDescription(request.getDescription());
        skillLevel.setUserSkills(new ArrayList<>());
        SkillLevelVo result = mapSkillLevelVo(skillLevelDataAccess.save(skillLevel));
        cacheExecutor.evict("skillLevels", skillId.toString());
        evictSkillsLevelSearchCache();
        return result;
    }

    @Override
    @Transactional
    public void updateSkillLevel(UUID skillLevelId, UpdateSkillLevelRequest request) {
        if (skillLevelId == null) {
            throw new IllegalArgumentException("Key must not be null");
        }
        if (request == null) {
            throw new IllegalArgumentException("Level value must be greater than 0");
        }
        validateLevelInput(request.getLevelValue(), request.getTitle());

        SkillLevel skillLevel = skillLevelDataAccess.findById(skillLevelId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));

        UUID parentSkillId = skillLevel.getSkill().getId();
        List<SkillLevel> existingLevels = skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(parentSkillId);
        boolean levelValueUsed = existingLevels.stream().anyMatch(item ->
                !item.getId().equals(skillLevel.getId()) && item.getLevelValue().equals(request.getLevelValue())
        );
        if (levelValueUsed) {
            throw new ResourceConflictException("Skill level value already exists");
        }

        skillLevel.setLevelValue(request.getLevelValue());
        skillLevel.setTitle(request.getTitle());
        skillLevel.setDescription(request.getDescription());
        skillLevelDataAccess.save(skillLevel);
        cacheExecutor.evict("skillLevels", parentSkillId.toString(), skillLevelId, skillLevelId.toString());
        evictSkillsLevelSearchCache();
    }

    @Override
    public List<SkillLevelVo> getSkillLevels(String skillId) {
        return cacheExecutor.executeCacheableList("skillLevels", skillId, () -> {
            UUID skillUuid = mapUuid(skillId);
            if (skillUuid == null) {
                throw new IllegalArgumentException("Skill key must not be null");
            }
            if (skillDataAccess.findById(skillUuid).isEmpty()) {
                throw new ResourceNotFoundException("Skill not found");
            }
            return skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(skillUuid)
                    .stream()
                    .map(this::mapSkillLevelVo)
                    .toList();
        });
    }

    @Override
    @Transactional
    public void deleteSkillLevel(String skillLevelId) {
        UUID skillLevelUuid = mapUuid(skillLevelId);
        if (skillLevelUuid == null) {
            throw new IllegalArgumentException("Skill level key must not be null");
        }
        if (userSkillDataAccess.existsBySkillLevelId(skillLevelUuid)
                || projectSkillDataAccess.existsBySkillLevelId(skillLevelUuid)) {
            throw new ResourceConflictException("Skill level is already in use");
        }
        SkillLevel skillLevel = skillLevelDataAccess.findById(skillLevelUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
        String skillId = skillLevel.getSkill().getId().toString();
        skillLevelDataAccess.delete(skillLevel);
        Cache cache = cacheManager.getCache("skillLevels");
        if (cache != null) {
            cache.evict(skillId);
            cache.evict(skillLevelUuid);
            cache.evict(skillLevelId);
        }
        cacheExecutor.evict("skillLevels", skillId, skillLevelUuid, skillLevelId);
        Cache skillsCache = cacheManager.getCache("skills");
        if (skillsCache != null) {
            skillsCache.evict("all");
        }
        cacheExecutor.evict("skills", "all");
        evictSkillsLevelSearchCache();
    }

    @Override
    public void bindUserSkill(String userId, String skillId, String skillLevelId) {
        UUID userUuid = mapUuid(userId);
        UUID skillUuid = mapUuid(skillId);
        UUID skillLevelUuid = mapUuid(skillLevelId);
        if (userUuid == null || skillUuid == null || skillLevelUuid == null) {
            throw new IllegalArgumentException("Key must not be null");
        }

        validateUsersExist(List.of(userUuid));
        transactionExecutor.runWritable(() -> {
            Skill skill = skillDataAccess.findById(skillUuid)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
            SkillLevel skillLevel = skillLevelDataAccess.findById(skillLevelUuid)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
            validateSkillLevelBelongsToSkill(skillLevel, skill);

            if (userSkillDataAccess.existsByUserIdAndSkillId(userUuid, skillUuid)) {
                throw new ResourceConflictException("Skill already bind to user");
            }

            Map<UUID, UUID> target = new LinkedHashMap<>();
            userSkillDataAccess.findByUserId(userUuid).forEach(item -> {
                UUID existingSkillId = item.getSkill().getId();
                UUID existingLevelId = item.getSkillLevel() == null ? null : item.getSkillLevel().getId();
                target.put(existingSkillId, existingLevelId);
            });
            target.put(skillUuid, skillLevelUuid);

            doRebindUserSkills(userUuid, target);
        });
    }

    @Override
    public void rebindUserSkills(UUID userId, Map<UUID, UUID> skillLevelMapping) {
        if (userId == null) {
            throw new IllegalArgumentException("Key must not be null");
        }

        validateUsersExist(List.of(userId));
        transactionExecutor.runWritable(() -> doRebindUserSkills(userId, skillLevelMapping));
    }

    private void doRebindUserSkills(UUID userId, Map<UUID, UUID> skillLevelMapping) {
        Map<UUID, UUID> targetMap = normalizeSkillLevelMapping(skillLevelMapping);
        validateSkillLevelMapping(targetMap);

        List<UserSkill> existingBindings = userSkillDataAccess.findByUserId(userId);
        Map<UUID, UserSkill> existingMap = new HashMap<>();
        for (UserSkill existing : existingBindings) {
            existingMap.put(existing.getSkill().getId(), existing);
        }

        for (Map.Entry<UUID, UserSkill> existingEntry : existingMap.entrySet()) {
            if (!targetMap.containsKey(existingEntry.getKey())) {
                userSkillDataAccess.deleteByUserIdAndSkillId(userId, existingEntry.getKey());
            }
        }

        for (Map.Entry<UUID, UUID> targetEntry : targetMap.entrySet()) {
            UUID targetSkillId = targetEntry.getKey();
            UUID targetLevelId = targetEntry.getValue();
            UserSkill existingBinding = existingMap.get(targetSkillId);

            if (existingBinding == null) {
                UserSkill newBinding = new UserSkill();
                newBinding.setUserId(userId);
                newBinding.setSkill(skillDataAccess.findById(targetSkillId)
                        .orElseThrow(() -> new ResourceNotFoundException("Skill not found")));
                newBinding.setSkillLevel(skillLevelDataAccess.findById(targetLevelId)
                        .orElseThrow(() -> new ResourceNotFoundException("Skill level not found")));
                userSkillDataAccess.save(newBinding);
                continue;
            }

            UUID existingLevelId = existingBinding.getSkillLevel() == null
                    ? null
                    : existingBinding.getSkillLevel().getId();
            if (!Objects.equals(existingLevelId, targetLevelId)) {
                SkillLevel level = skillLevelDataAccess.findById(targetLevelId)
                        .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
                existingBinding.setSkillLevel(level);
                userSkillDataAccess.save(existingBinding);
            }
        }
        evictCurrentUserSkills(userId);
    }

    @Override
    @Transactional
    public void bindProjectSkill(String projectId, String skillId, String skillLevelId) {
        UUID projectUuid = mapUuid(projectId);
        UUID skillUuid = mapUuid(skillId);
        UUID skillLevelUuid = mapUuid(skillLevelId);
        if (projectUuid == null || skillUuid == null || skillLevelUuid == null) {
            throw new IllegalArgumentException("Key must not be null");
        }

        Project project = projectDataAccess.findById(projectUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        Skill skill = skillDataAccess.findById(skillUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
        SkillLevel skillLevel = skillLevelDataAccess.findById(skillLevelUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
        validateSkillLevelBelongsToSkill(skillLevel, skill);

        if (projectSkillDataAccess.existsByProjectIdAndSkillId(projectUuid, skillUuid)) {
            throw new ResourceConflictException("Skill already bind to project");
        }

        Map<UUID, UUID> target = new LinkedHashMap<>();
        projectSkillDataAccess.findByProjectId(projectUuid).forEach(item -> {
            UUID existingSkillId = item.getSkill().getId();
            UUID existingLevelId = item.getSkillLevel() == null ? null : item.getSkillLevel().getId();
            target.put(existingSkillId, existingLevelId);
        });
        target.put(skillUuid, skillLevelUuid);

        doRebindProjectSkills(projectUuid, target);
    }

    @Override
    @Transactional
    public void rebindProjectSkills(UUID projectId, Map<UUID, UUID> skillLevelMapping) {
        doRebindProjectSkills(projectId, skillLevelMapping);
    }

    private void doRebindProjectSkills(UUID projectId, Map<UUID, UUID> skillLevelMapping) {
        if (projectId == null) {
            throw new IllegalArgumentException("Key must not be null");
        }

        Project project = projectDataAccess.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));

        Map<UUID, UUID> targetMap = normalizeSkillLevelMapping(skillLevelMapping);
        validateSkillLevelMapping(targetMap);

        List<ProjectSkill> existingBindings = projectSkillDataAccess.findByProjectId(projectId);
        Map<UUID, ProjectSkill> existingMap = new HashMap<>();
        for (ProjectSkill existing : existingBindings) {
            existingMap.put(existing.getSkill().getId(), existing);
        }

        for (Map.Entry<UUID, ProjectSkill> existingEntry : existingMap.entrySet()) {
            if (!targetMap.containsKey(existingEntry.getKey())) {
                projectSkillDataAccess.deleteByProjectIdAndSkillId(projectId, existingEntry.getKey());
            }
        }

        for (Map.Entry<UUID, UUID> targetEntry : targetMap.entrySet()) {
            UUID targetSkillId = targetEntry.getKey();
            UUID targetLevelId = targetEntry.getValue();
            ProjectSkill existingBinding = existingMap.get(targetSkillId);

            if (existingBinding == null) {
                ProjectSkill newBinding = new ProjectSkill();
                newBinding.setProject(project);
                newBinding.setSkill(skillDataAccess.findById(targetSkillId)
                        .orElseThrow(() -> new ResourceNotFoundException("Skill not found")));
                newBinding.setSkillLevel(skillLevelDataAccess.findById(targetLevelId)
                        .orElseThrow(() -> new ResourceNotFoundException("Skill level not found")));
                projectSkillDataAccess.save(newBinding);
                continue;
            }

            UUID existingLevelId = existingBinding.getSkillLevel() == null
                    ? null
                    : existingBinding.getSkillLevel().getId();
            if (!Objects.equals(existingLevelId, targetLevelId)) {
                SkillLevel level = skillLevelDataAccess.findById(targetLevelId)
                        .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
                existingBinding.setSkillLevel(level);
                projectSkillDataAccess.save(existingBinding);
            }
        }
    }

    @Transactional
    @Override
    @Caching(evict = {
        @CacheEvict(value = "skills", key = "#skillId"),
        @CacheEvict(value = "skills", key = "'all'")
    })
    public void deleteSkill(UUID skillId) {
        if (skillId == null) {
            throw new IllegalArgumentException("Key must not be null");
        }
        if (skillDataAccess.findById(skillId).isEmpty()) {
            throw new ResourceNotFoundException("Skill not found");
        }

        List<SkillLevel> existingLevels = skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(skillId);
        List<UserSkill> existingUserBindings = userSkillDataAccess.findBySkillId(skillId);

        projectSkillDataAccess.deleteBySkillId(skillId);
        userSkillDataAccess.deleteBySkillId(skillId);
        skillLevelDataAccess.deleteBySkillId(skillId);
        skillDataAccess.deleteById(skillId);

        cacheExecutor.evict("skillLevels", skillId, skillId.toString());
        if (existingLevels != null) {
            for (SkillLevel level : existingLevels) {
                if (level.getId() != null) {
                    cacheExecutor.evict("skillLevels", level.getId(), level.getId().toString());
                }
            }
        }
        if (existingUserBindings != null) {
            Set<UUID> affectedUsers = new LinkedHashSet<>();
            for (UserSkill binding : existingUserBindings) {
                if (binding.getUserId() != null) {
                    affectedUsers.add(binding.getUserId());
                }
            }
            for (UUID userId : affectedUsers) {
                evictCurrentUserSkills(userId);
            }
        }
        evictSkillsLevelSearchCache();
    }

    @Override
    public SkillVo getSkillById(UUID id) {
        return cacheExecutor.executeCacheable("skills", id, () -> {
            Skill skill = skillDataAccess.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
            return skillMapper.toVo(skill);
        });
    }

    @Override
    public SkillVo getSkillById(Long id) {
        return getSkillById(UUID.fromString(String.valueOf(id)));
    }

    @Override
    public SkillLevelVo getSkillLevelById(UUID id) {
        return cacheExecutor.executeCacheable("skillLevels", id, () -> {
            SkillLevel skillLevel = skillLevelDataAccess.findById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
            return mapSkillLevelVo(skillLevel);
        });
    }

    @Override
    public SkillLevelVo getSkillLevelById(Long id) {
        return getSkillLevelById(UUID.fromString(String.valueOf(id)));
    }

    @Override
    public BatchResultVo<SkillVo> getSkillsByIds(List<UUID> ids) {
        return BatchCacheHelper.fetchBatchWithCache(
                cacheManager,
                "skills",
                ids,
                missingIds -> skillDataAccess.findAllById(new ArrayList<>(missingIds)).stream()
                        .map(skillMapper::toVo)
                        .toList(),
                SkillVo::getId
        );
    }

    @Override
    public BatchResultVo<SkillLevelVo> getSkillLevelsByIds(List<UUID> ids) {
        return BatchCacheHelper.fetchBatchWithCache(
                cacheManager,
                "skillLevels",
                ids,
                missingIds -> skillLevelDataAccess.findAllById(new ArrayList<>(missingIds)).stream()
                        .map(this::mapSkillLevelVo)
                        .toList(),
                vo -> vo.getId() != null ? UUID.fromString(vo.getId()) : null
        );
    }
    
    @Override
    @Transactional(readOnly = true)
    public PageResult<SkillVo> searchSkills(SkillSearchQuery query) {
        // 驗證排序欄位與方向
        SEARCH_SORT_POLICY.validate(query.getSortBy(), query.getSortDir());
        
        // 執行分頁查詢
        Page<Skill> page = skillDataAccess.searchSkills(query);
        
        // 轉換為 VO
        List<SkillVo> content = page.getContent().stream()
                .map(skillMapper::toVo)
                .toList();
        
        return PageResult.of(page, content);
    }

    @Override
    public Flux<ServerSentEvent<List<SkillVo>>> streamSkillsChunked(int chunkSize) {
        int effectiveSize = Math.max(10, Math.min(chunkSize, 1000));

        Flux<ServerSentEvent<List<SkillVo>>> dataFlux = Flux.<ServerSentEvent<List<SkillVo>>, Integer>generate(
                () -> 0,
                (page, sink) -> {
                    try {
                        Page<SkillVo> skillPage = transactionExecutor.executeReadOnly(() -> {
                            Page<Skill> entityPage = skillDataAccess.findAllPaged(
                                    PageRequest.of(page, effectiveSize, Sort.by("id").ascending())
                            );

                            if (entityPage.isEmpty()) {
                                return new PageImpl<>(List.<SkillVo>of(), entityPage.getPageable(), entityPage.getTotalElements());
                            }

                            List<SkillVo> voList = entityPage.getContent().stream()
                                    .map(skillMapper::toVo)
                                    .toList();

                            return new PageImpl<>(voList, entityPage.getPageable(), entityPage.getTotalElements());
                        });

                        if (skillPage.isEmpty()) {
                            sink.complete();
                            return page;
                        }

                        sink.next(ServerSentEvent.<List<SkillVo>>builder()
                                .event("chunk")
                                .id(String.valueOf(page))
                                .data(skillPage.getContent())
                                .build());

                        if (!skillPage.hasNext()) {
                            sink.complete();
                            return page;
                        }

                        return page + 1;
                    } catch (Exception ex) {
                        log.error("技能 SSE 分塊串流分頁查詢失敗 [page={}]: {}", page, ex.getMessage(), ex);
                        sink.error(ex);
                        return page;
                    }
                }
        ).subscribeOn(Schedulers.boundedElastic());

        ServerSentEvent<List<SkillVo>> completeEvent = ServerSentEvent.<List<SkillVo>>builder()
                .event("complete")
                .data(List.of())
                .build();

        Flux<ServerSentEvent<List<SkillVo>>> streamWithComplete = Flux.concat(dataFlux, Flux.just(completeEvent));

        Flux<ServerSentEvent<List<SkillVo>>> heartbeatFlux = Flux.interval(Duration.ofSeconds(15))
                .map(tick -> ServerSentEvent.<List<SkillVo>>builder()
                        .comment("keep-alive")
                        .build());

        return Flux.merge(streamWithComplete, heartbeatFlux)
                .takeUntil(event -> "complete".equals(event.event()))
                .doOnCancel(() -> log.info("客戶端中斷技能 SSE 串流連線"))
                .onErrorResume(ex -> {
                    log.error("技能 SSE 串流處理發生異常: {}", ex.getMessage(), ex);
                    return Flux.just(
                            ServerSentEvent.<List<SkillVo>>builder()
                                    .event("error")
                                    .comment("串流處理發生異常，請聯繫管理員")
                                    .build()
                    );
                });
    }
    
    @Override
    public List<CurrentUserSkillVo> getCurrentUserSkills(UUID userId) {
        return loadCurrentUserSkills(userId.toString());
    }

    private List<CurrentUserSkillVo> loadCurrentUserSkills(String currentUserId) {
        return cacheExecutor.executeCacheableList("currentUserSkills", "byuser:" + currentUserId, () ->
                transactionExecutor.executeReadOnly(() -> {
                    List<CurrentUserSkillVo> result = new ArrayList<>();
                    Set<UUID> seenSkillIds = new HashSet<>();
                    UUID userId = UUID.fromString(currentUserId);

                    // 1. 取得 USER 直接綁定的技能
                    List<UserSkill> userSkills = userSkillDataAccess.findByUserId(userId);
                    for (UserSkill us : userSkills) {
                        Skill skill = us.getSkill();
                        result.add(CurrentUserSkillVo.fromSkillVo(skillMapper.toVo(skill)));
                        seenSkillIds.add(skill.getId());
                    }

                    // 2. 取得 PROJECT 專案的技能（批次載入避免 N+1）
                    List<UserProject> userProjects = userProjectDataAccess.findByUserId(userId);
                    if (!userProjects.isEmpty()) {
                        List<UUID> projectIds = userProjects.stream()
                                .map(up -> up.getProject().getId())
                                .toList();
                        List<ProjectSkill> allProjectSkills = projectSkillDataAccess.findByProjectIdIn(projectIds);
                        Map<UUID, List<ProjectSkill>> skillsByProject = allProjectSkills.stream()
                                .collect(Collectors.groupingBy(ps -> ps.getProject().getId()));

                        for (UserProject up : userProjects) {
                            Project project = up.getProject();
                            for (ProjectSkill ps : skillsByProject.getOrDefault(project.getId(), List.of())) {
                                Skill skill = ps.getSkill();
                                if (!seenSkillIds.contains(skill.getId())) {
                                    result.add(CurrentUserSkillVo.fromSkillVoWithProject(
                                            skillMapper.toVo(skill),
                                            project.getId(),
                                            project.getName()
                                    ));
                                    seenSkillIds.add(skill.getId());
                                }
                            }
                        }
                    }

                    return result;
                })
        );
    }

    @Override
    public PageResult<CurrentUserSkillVo> searchCurrentUserSkills(UUID userId, SkillSearchQuery query) {
        String currentUserId = userId.toString();
        return transactionExecutor.executeReadOnly(() -> {
            SEARCH_SORT_POLICY.validate(query.getSortBy(), query.getSortDir());

            List<CurrentUserSkillVo> allSkills = loadCurrentUserSkills(currentUserId);

            if (allSkills.isEmpty()) {
                return PageResult.<CurrentUserSkillVo>builder()
                        .content(Collections.emptyList())
                        .totalElements(0L)
                        .totalPages(0)
                        .currentPage(query.getPage())
                        .pageSize(query.getSize())
                        .hasNext(false)
                        .hasPrevious(query.getPage() > 0)
                        .isFirst(query.getPage() == 0)
                        .isLast(true)
                        .build();
            }

            // 套用搜尋條件
            List<CurrentUserSkillVo> filteredSkills = allSkills.stream()
                    .filter(skill -> matchesQuery(skill, query))
                    .toList();

            // 套用排序
            filteredSkills = applySorting(filteredSkills, query);

            // 套用分頁
            int start = query.getPage() * query.getSize();
            int end = Math.min(start + query.getSize(), filteredSkills.size());
            List<CurrentUserSkillVo> pageContent = (start < filteredSkills.size())
                    ? filteredSkills.subList(start, end)
                    : new ArrayList<>();

            // 建立分頁結果
            return PageResult.<CurrentUserSkillVo>builder()
                    .content(pageContent)
                    .totalElements((long) filteredSkills.size())
                    .totalPages((int) Math.ceil((double) filteredSkills.size() / query.getSize()))
                    .currentPage(query.getPage())
                    .pageSize(query.getSize())
                    .hasNext(end < filteredSkills.size())
                    .hasPrevious(query.getPage() > 0)
                    .isFirst(query.getPage() == 0)
                    .isLast(end >= filteredSkills.size())
                    .build();
        });
    }
    
    private boolean matchesQuery(CurrentUserSkillVo skill, SkillSearchQuery query) {
        if (query.getName() != null && !query.getName().trim().isEmpty()) {
            if (skill.getName() == null || !skill.getName().toLowerCase().contains(query.getName().toLowerCase())) {
                return false;
            }
        }
        
        if (query.getDescription() != null && !query.getDescription().trim().isEmpty()) {
            if (skill.getDescription() == null || !skill.getDescription().toLowerCase().contains(query.getDescription().toLowerCase())) {
                return false;
            }
        }
        
        if (query.getCreatedBy() != null && !query.getCreatedBy().trim().isEmpty()) {
            if (!query.getCreatedBy().equals(skill.getCreatedBy())) {
                return false;
            }
        }
        
        return true;
    }
    
    private List<CurrentUserSkillVo> applySorting(List<CurrentUserSkillVo> skills, SkillSearchQuery query) {
        boolean ascending = "asc".equalsIgnoreCase(query.getSortDir());
        String sortBy = query.getSortBy() != null ? query.getSortBy() : "id";
        
        return skills.stream()
                .sorted((s1, s2) -> {
                    int comparison = switch (sortBy) {
                        case "name" -> compareNullable(s1.getName(), s2.getName());
                        case "description" -> compareNullable(s1.getDescription(), s2.getDescription());
                        case "createdBy" -> compareNullable(s1.getCreatedBy(), s2.getCreatedBy());
                        case "updatedBy" -> compareNullable(s1.getUpdatedBy(), s2.getUpdatedBy());
                        case "createdTime" -> compareNullable(s1.getCreatedTime(), s2.getCreatedTime());
                        case "updatedTime" -> compareNullable(s1.getUpdatedTime(), s2.getUpdatedTime());
                        case "id" -> compareNullable(s1.getId(), s2.getId());
                        default -> compareNullable(s1.getId(), s2.getId());
                    };
                    return ascending ? comparison : -comparison;
                })
                .toList();
    }
    
    @Override
    @Transactional(readOnly = true)
    public PageResult<SkillLevelVo> searchSkillLevels(SkillLevelSearchQuery query) {
        // 驗證排序欄位與方向
        SKILL_LEVEL_SEARCH_POLICY.validate(query.getSortBy(), query.getSortDir());
        
        // 執行分頁查詢
        Page<SkillLevel> page = skillLevelDataAccess.searchSkillLevels(query);
        
        // 轉換為 VO
        List<SkillLevelVo> content = page.getContent().stream()
                .map(this::mapSkillLevelVo)
                .toList();
        
        return PageResult.of(page, content);
    }
    
    private <T extends Comparable<T>> int compareNullable(T o1, T o2) {
        if (o1 == null && o2 == null) return 0;
        if (o1 == null) return -1;
        if (o2 == null) return 1;
        return o1.compareTo(o2);
    }

    private SkillLevelVo mapSkillLevelVo(SkillLevel skillLevel) {
        SkillLevelVo vo = new SkillLevelVo();
        vo.setId(skillLevel.getId() == null ? null : skillLevel.getId().toString());
        vo.setSkillId(skillLevel.getSkill() == null ? null : skillLevel.getSkill().getId().toString());
        vo.setLevelValue(skillLevel.getLevelValue());
        vo.setTitle(skillLevel.getTitle());
        vo.setDescription(skillLevel.getDescription());
        vo.setCreatedBy(skillLevel.getCreatedBy());
        vo.setUpdatedBy(skillLevel.getUpdatedBy());
        vo.setCreatedTime(skillLevel.getCreatedTime());
        vo.setUpdatedTime(skillLevel.getUpdatedTime());
        return vo;
    }

    private void validateLevelInput(Integer levelValue, String title) {
        if (levelValue == null || levelValue < 1) {
            throw new IllegalArgumentException("Level value must be greater than 0");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Title must not be null");
        }
    }

    private void validateSkillLevelBelongsToSkill(SkillLevel skillLevel, Skill skill) {
        if (!skillLevel.getSkill().getId().equals(skill.getId())) {
            throw new IllegalArgumentException("Skill level does not belong to skill");
        }
    }

    private UUID mapUuid(String id) {
        return UuidParseUtil.parseNonBlank(id);
    }

    private Map<UUID, UUID> normalizeSkillLevelMapping(Map<UUID, UUID> skillLevelMapping) {
        if (skillLevelMapping == null || skillLevelMapping.isEmpty()) {
            return Map.of();
        }
        Map<UUID, UUID> normalized = new LinkedHashMap<>();
        for (Map.Entry<UUID, UUID> entry : skillLevelMapping.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("Key must not be null");
            }
            normalized.put(entry.getKey(), entry.getValue());
        }
        return normalized;
    }

    private void validateSkillLevelMapping(Map<UUID, UUID> targetMap) {
        for (Map.Entry<UUID, UUID> entry : targetMap.entrySet()) {
            Skill skill = skillDataAccess.findById(entry.getKey())
                    .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
            SkillLevel skillLevel = skillLevelDataAccess.findById(entry.getValue())
                    .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
            validateSkillLevelBelongsToSkill(skillLevel, skill);
        }
    }
    
    @Transactional
    @Override
    @CacheEvict(value = "skills", key = "'all'")
    public SkillVo addPersonalSkill(UUID userId, PersonalSkillRequest request) {
        // 驗證輸入
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        
        // 檢查名稱是否已存在
        Skill existingSkill = new Skill();
        existingSkill.setName(request.getName());
        Example<Skill> example = Example.of(existingSkill);
        if (skillDataAccess.exists(example)) {
            throw ResourceConflictException.duplicateName("Name already exists");
        }
        
        // 建立技能
        Skill skill = new Skill();
        skill.setName(request.getName());
        skill.setDescription(request.getDescription());
        Skill savedSkill = skillDataAccess.save(skill);
        
        // 自動綁定當前使用者
        UserSkill userSkill = new UserSkill();
        userSkill.setUserId(userId);
        userSkill.setSkill(savedSkill);

        SkillLevel bindingLevel;
        if (request.getSkillLevelId() != null && !request.getSkillLevelId().trim().isEmpty()) {
            UUID skillLevelId = UUID.fromString(request.getSkillLevelId());
            SkillLevel skillLevel = skillLevelDataAccess.findById(skillLevelId)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));

            if (!skillLevel.getSkill().getId().equals(savedSkill.getId())) {
                throw new IllegalArgumentException("Skill level does not belong to skill");
            }
            bindingLevel = skillLevel;
        } else if (hasManualSkillLevelInput(request)) {
            bindingLevel = createManualSkillLevel(savedSkill, request);
        } else {
            List<SkillLevel> levels = skillLevelDataAccess.findBySkillIdOrderByLevelValueAsc(savedSkill.getId());
            if (levels.isEmpty()) {
                throw new IllegalArgumentException("Skill level data is required");
            }
            bindingLevel = levels.getFirst();
        }

        userSkill.setSkillLevel(bindingLevel);
        
        userSkillDataAccess.save(userSkill);
        
        evictCurrentUserSkills(userId);
        
        return skillMapper.toVo(savedSkill);
    }
    
    @Transactional
    @Override
    @CacheEvict(value = "skills", key = "'all'")
    public void updatePersonalSkill(UUID userId, UUID skillId, PersonalSkillRequest request) {
        // 驗證輸入
        if (skillId == null) {
            throw new IllegalArgumentException("Skill ID must not be null");
        }
        if (request.getName() == null || request.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Name must not be null");
        }
        
        // 查找技能
        Skill skill = skillDataAccess.findById(skillId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
        
        // 驗證是否為擁有者（檢查是否有綁定關係）
        if (!userSkillDataAccess.existsByUserIdAndSkillId(userId, skillId)) {
            throw new AccessDeniedException("You are not the owner of this skill");
        }

        if (!canEditContent(skill.getCreatedBy(), userId)) {
            throw new AccessDeniedException("Skill assigned by admin is read-only");
        }
        
        // 更新技能資訊
        skill.setName(request.getName());
        skill.setDescription(request.getDescription());
        skillDataAccess.save(skill);
        
        // 如果提供了新的技能等級，更新綁定的等級
        if (request.getSkillLevelId() != null && !request.getSkillLevelId().trim().isEmpty()) {
            UUID skillLevelId = UUID.fromString(request.getSkillLevelId());
            SkillLevel skillLevel = skillLevelDataAccess.findById(skillLevelId)
                    .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
            
            // 驗證技能等級屬於該技能
            if (!skillLevel.getSkill().getId().equals(skillId)) {
                throw new IllegalArgumentException("Skill level does not belong to skill");
            }
            
            // 更新 UserSkill 的等級
            List<UserSkill> userSkills = userSkillDataAccess.findByUserIdAndSkillId(userId, skillId);
            if (!userSkills.isEmpty()) {
                UserSkill userSkill = userSkills.getFirst();
                userSkill.setSkillLevel(skillLevel);
                userSkillDataAccess.save(userSkill);
            }
        }
        
        evictCurrentUserSkills(userId);
    }

    @Transactional
    @Override
    public void updatePersonalSkillLevel(UUID userId, UUID skillId, UUID skillLevelId) {
        if (skillId == null || skillLevelId == null) {
            throw new IllegalArgumentException("Key must not be null");
        }

        Skill skill = skillDataAccess.findById(skillId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
        if (!userSkillDataAccess.existsByUserIdAndSkillId(userId, skillId)) {
            throw new ResourceNotFoundException("Skill is not bind to current user");
        }

        SkillLevel skillLevel = skillLevelDataAccess.findById(skillLevelId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill level not found"));
        validateSkillLevelBelongsToSkill(skillLevel, skill);

        List<UserSkill> userSkills = userSkillDataAccess.findByUserIdAndSkillId(userId, skillId);
        if (userSkills.isEmpty()) {
            throw new ResourceNotFoundException("Skill is not bind to current user");
        }

        UserSkill userSkill = userSkills.getFirst();
        userSkill.setSkillLevel(skillLevel);
        userSkillDataAccess.save(userSkill);
        
        evictCurrentUserSkills(userId);
    }
    
    @Transactional
    @Override
    public void deletePersonalSkill(UUID userId, UUID skillId) {
        // 驗證輸入
        if (skillId == null) {
            throw new IllegalArgumentException("Skill ID must not be null");
        }
        
        // 查找技能
        Skill skill = skillDataAccess.findById(skillId)
                .orElseThrow(() -> new ResourceNotFoundException("Skill not found"));
        
        // 驗證是否為擁有者
        if (!userSkillDataAccess.existsByUserIdAndSkillId(userId, skillId)) {
            throw new AccessDeniedException("You are not the owner of this skill");
        }

        // 刪除當前使用者與技能的綁定
        userSkillDataAccess.deleteByUserIdAndSkillId(userId, skillId);
        
        evictCurrentUserSkills(userId);
    }

    private void evictCurrentUserSkills(UUID userId) {
        if (userId == null) {
            return;
        }
        String userStr = userId.toString();
        Cache userSkillsCache = cacheManager.getCache("currentUserSkills");
        if (userSkillsCache != null) {
            userSkillsCache.evict("byuser:" + userStr);
        }
        try {
            Set<String> keys = stringRedisTemplate.keys("currentUserSkills::*currentsearch:" + userStr + "*");
            if (keys != null && !keys.isEmpty()) {
                stringRedisTemplate.delete(keys);
            }
        } catch (Exception e) {
            // Redis 快取清除降級，避免影響主要交易
        }
    }

    private void evictSkillsLevelSearchCache() {
        try {
            Set<String> keys = stringRedisTemplate.keys("skills::*levelsearch:*");
            if (keys != null && !keys.isEmpty()) {
                stringRedisTemplate.delete(keys);
            }
        } catch (Exception e) {
            // Redis 快取清除降級
        }
    }

    private boolean canEditContent(String createdBy, UUID currentUserId) {
        if (createdBy == null || createdBy.isBlank()) {
            return true;
        }
        return createdBy.equals(currentUserId.toString());
    }

    private boolean hasManualSkillLevelInput(PersonalSkillRequest request) {
        return request.getSkillLevelValue() != null
                || (request.getSkillLevelTitle() != null && !request.getSkillLevelTitle().isBlank())
                || (request.getSkillLevelDescription() != null && !request.getSkillLevelDescription().isBlank());
    }

    private SkillLevel createManualSkillLevel(Skill skill, PersonalSkillRequest request) {
        if (request.getSkillLevelValue() == null || request.getSkillLevelValue() < 1) {
            throw new IllegalArgumentException("Skill level value must be greater than 0");
        }
        if (request.getSkillLevelTitle() == null || request.getSkillLevelTitle().isBlank()) {
            throw new IllegalArgumentException("Skill level title must not be null");
        }

        SkillLevel skillLevel = new SkillLevel();
        skillLevel.setSkill(skill);
        skillLevel.setLevelValue(request.getSkillLevelValue());
        skillLevel.setTitle(request.getSkillLevelTitle());
        skillLevel.setDescription(request.getSkillLevelDescription());
        return skillLevelDataAccess.save(skillLevel);
    }
}
