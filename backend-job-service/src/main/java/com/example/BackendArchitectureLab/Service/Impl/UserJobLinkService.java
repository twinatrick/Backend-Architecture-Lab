package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IJobPostingDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserJobLinkDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.CreateUserJobLinkRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateUserJobLinkRequest;
import com.example.BackendArchitectureLab.Vo.UserJobLinkVo;
import com.example.BackendArchitectureLab.Entity.JobPosting;
import com.example.BackendArchitectureLab.Entity.UserJobLink;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Exception.ResourceConflictException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Feign.UserServiceFeignClient;
import com.example.BackendArchitectureLab.Mapper.UserJobLinkMapper;
import com.example.BackendArchitectureLab.Service.IUserJobLinkService;
import com.example.BackendArchitectureLab.Util.BatchCacheHelper;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Util.UuidParseUtil;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Dto.Query.UserJobLinkSearchQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserJobLinkService implements IUserJobLinkService {

    private static final SearchSortPolicy SEARCH_SORT_POLICY = new SearchSortPolicy(
            "id", "userId", "userNotes", "geminiFeedback",
            "createdBy", "updatedBy", "createdTime", "updatedTime"
    );

    private final IUserJobLinkDataAccess userJobLinkDataAccess;
    private final IJobPostingDataAccess jobPostingDataAccess;
    private final UserJobLinkMapper userJobLinkMapper;
    private final CacheManager cacheManager;
    private final UserServiceFeignClient userServiceFeignClient;
    private final TransactionExecutor transactionExecutor;
    private final CacheExecutor cacheExecutor;

    @Override
    @Caching(put = {
        @CachePut(value = "userJobLinks", key = "#result.id")
    }, evict = {
        @CacheEvict(value = "userJobLinks", key = "'byuser:' + #request.userId"),
        @CacheEvict(value = "userJobLinks", key = "'byjob:' + #request.jobPostingId"),
        @CacheEvict(value = "userJobLinks", key = "'currentuser:' + #request.userId")
    })
    public UserJobLinkVo createUserJobLink(CreateUserJobLinkRequest request) {
        if (request.getUserId() == null || request.getJobPostingId() == null) {
            throw new IllegalArgumentException("使用者與職缺 ID 不得為空");
        }
        UUID userUuid = request.getUserId();
        // 交易外的防禦性 Feign 驗證：跨網路 RPC 呼叫不應佔用資料庫事務
        if (!userServiceFeignClient.existsUserById(userUuid)) {
            throw new ResourceNotFoundException("User not found");
        }

        return transactionExecutor.executeWritable(() -> {
            UserJobLink link = new UserJobLink();
            link.setUserId(userUuid);
            JobPosting jobPosting = jobPostingDataAccess.findById(request.getJobPostingId())
                    .orElseThrow(() -> new ResourceNotFoundException("Job posting not found"));
            link.setJobPosting(jobPosting);
            link.setUserNotes(request.getUserNotes());
            link.setGeminiFeedback(request.getGeminiFeedback());
            link = userJobLinkDataAccess.save(link);
            return userJobLinkMapper.toVo(link);
        });
    }

    @Override
    public Flux<ServerSentEvent<List<UserJobLinkVo>>> streamUserJobLinksChunked(int chunkSize) {
        final int effectiveChunkSize = Math.max(10, Math.min(chunkSize, 1000));

        Flux<ServerSentEvent<List<UserJobLinkVo>>> dataFlux = Flux.<ServerSentEvent<List<UserJobLinkVo>>, Integer>generate(
                () -> 0,
                (page, sink) -> {
                    try {
                        Page<UserJobLinkVo> linkPage = transactionExecutor.executeReadOnly(() -> {
                            Page<UserJobLink> entityPage = userJobLinkDataAccess.findAllPaged(
                                    PageRequest.of(page, effectiveChunkSize, Sort.by("id").ascending())
                            );

                            if (entityPage.isEmpty()) {
                                return new PageImpl<>(List.<UserJobLinkVo>of(), entityPage.getPageable(), entityPage.getTotalElements());
                            }

                            List<UserJobLinkVo> voList = entityPage.getContent().stream()
                                    .map(userJobLinkMapper::toVo)
                                    .toList();

                            return new PageImpl<>(voList, entityPage.getPageable(), entityPage.getTotalElements());
                        });

                        if (linkPage.isEmpty()) {
                            sink.complete();
                            return page;
                        }

                        sink.next(ServerSentEvent.<List<UserJobLinkVo>>builder()
                                .event("chunk")
                                .id(String.valueOf(page))
                                .data(linkPage.getContent())
                                .build());

                        if (!linkPage.hasNext()) {
                            sink.complete();
                            return page;
                        }

                        return page + 1;
                    } catch (Exception ex) {
                        log.error("使用者職缺關聯 SSE 分塊串流分頁查詢失敗 [page={}]: {}", page, ex.getMessage(), ex);
                        sink.error(ex);
                        return page;
                    }
                }
        ).subscribeOn(Schedulers.boundedElastic());

        ServerSentEvent<List<UserJobLinkVo>> completeEvent = ServerSentEvent.<List<UserJobLinkVo>>builder()
                .event("complete")
                .data(List.of())
                .build();

        Flux<ServerSentEvent<List<UserJobLinkVo>>> streamWithComplete = Flux.concat(dataFlux, Flux.just(completeEvent));

        Flux<ServerSentEvent<List<UserJobLinkVo>>> heartbeatFlux = Flux.interval(Duration.ofSeconds(15))
                .map(tick -> ServerSentEvent.<List<UserJobLinkVo>>builder()
                        .comment("keep-alive")
                        .build());

        return Flux.merge(streamWithComplete, heartbeatFlux)
                .takeUntil(event -> "complete".equals(event.event()))
                .doOnCancel(() -> log.info("客戶端中斷使用者職缺關聯 SSE 串流連線"))
                .onErrorResume(ex -> {
                    log.error("使用者職缺關聯 SSE 串流處理發生異常: {}", ex.getMessage(), ex);
                    return Flux.just(
                            ServerSentEvent.<List<UserJobLinkVo>>builder()
                                    .event("error")
                                    .comment("串流處理發生異常，請聯繫管理員")
                                    .build()
                    );
                });
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "userJobLinks", key = "#id", sync = true)
    public UserJobLinkVo getUserJobLinkById(String id) {
        UUID uuid = mapUuid(id);
        if (uuid == null) {
            throw new IllegalArgumentException("ID must not be null");
        }
        UserJobLink link = userJobLinkDataAccess.findById(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("User job link not found"));
        return userJobLinkMapper.toVo(link);
    }

    @Override
    @Transactional(readOnly = true)
    public BatchResultVo<UserJobLinkVo> getUserJobLinksByIds(List<UUID> ids) {
        return BatchCacheHelper.fetchBatchWithCache(
                cacheManager,
                "userJobLinks",
                ids,
                missingIds -> userJobLinkDataAccess.findAllById(new ArrayList<>(missingIds)).stream()
                        .map(userJobLinkMapper::toVo)
                        .toList(),
                vo -> vo.getId() != null ? UUID.fromString(vo.getId()) : null
        );
    }

    @Override
    @Transactional
    public void deleteUserJobLink(String id) {
        UUID uuid = mapUuid(id);
        if (uuid == null) {
            throw new IllegalArgumentException("ID must not be null");
        }
        UserJobLink link = userJobLinkDataAccess.findById(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("User job link not found"));
        String userId = link.getUserId().toString();
        String jobPostingId = link.getJobPosting().getId().toString();
        userJobLinkDataAccess.deleteById(uuid);
        Cache cache = cacheManager.getCache("userJobLinks");
        if (cache != null) {
            cache.evict(id);
            cache.evict(uuid);
            cache.evict("byuser:" + userId);
            cache.evict("byjob:" + jobPostingId);
            cache.evict("currentuser:" + userId);
        }
    }

    @Override
    public List<UserJobLinkVo> getUserJobLinksByUserId(String userId) {
        return cacheExecutor.executeCacheableList("userJobLinks", "byuser:" + userId, () ->
                transactionExecutor.executeReadOnly(() -> {
                    UUID uuid = mapUuid(userId);
                    if (uuid == null) {
                        throw new IllegalArgumentException("User ID must not be null");
                    }
                    return userJobLinkDataAccess.findByUserId(uuid).stream()
                            .map(userJobLinkMapper::toVo)
                            .toList();
                })
        );
    }

    @Override
    public List<UserJobLinkVo> getUserJobLinksByJobPostingId(String jobPostingId) {
        return cacheExecutor.executeCacheableList("userJobLinks", "byjob:" + jobPostingId, () ->
                transactionExecutor.executeReadOnly(() -> {
                    UUID uuid = mapUuid(jobPostingId);
                    if (uuid == null) {
                        throw new IllegalArgumentException("Job posting ID must not be null");
                    }
                    return userJobLinkDataAccess.findByJobPostingId(uuid).stream()
                            .map(userJobLinkMapper::toVo)
                            .toList();
                })
        );
    }

    @Override
    @Transactional
    @Caching(evict = {
        @CacheEvict(value = "userJobLinks", key = "#id"),
        @CacheEvict(value = "userJobLinks", key = "T(java.util.UUID).fromString(#id)"),
        @CacheEvict(value = "userJobLinks", key = "'byuser:' + #result.userId"),
        @CacheEvict(value = "userJobLinks", key = "'byjob:' + #result.jobPostingId"),
        @CacheEvict(value = "userJobLinks", key = "'currentuser:' + #result.userId")
    })
    public UserJobLinkVo updateUserJobLink(String id, UpdateUserJobLinkRequest request) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("ID must not be null");
        }
        UUID uuid = UUID.fromString(id);
        UserJobLink link = userJobLinkDataAccess.findById(uuid)
                .orElseThrow(() -> new AppException("NOT_FOUND", "使用者職缺連結不存在", 404));
        if (request.getUserNotes() != null) {
            link.setUserNotes(request.getUserNotes());
        }
        if (request.getGeminiFeedback() != null) {
            link.setGeminiFeedback(request.getGeminiFeedback());
        }
        link = userJobLinkDataAccess.save(link);
        return userJobLinkMapper.toVo(link);
    }

    @Override
    @Caching(put = {
        @CachePut(value = "userJobLinks", key = "#result.id")
    }, evict = {
        @CacheEvict(value = "userJobLinks", key = "'byuser:' + #currentUserId"),
        @CacheEvict(value = "userJobLinks", key = "'byjob:' + #jobPostingId"),
        @CacheEvict(value = "userJobLinks", key = "'currentuser:' + #currentUserId")
    })
    public UserJobLinkVo addJobToCurrentUser(String currentUserId, String jobPostingId) {
        UUID userUuid = mapUuid(currentUserId);
        UUID jobUuid = mapUuid(jobPostingId);
        if (userUuid == null || jobUuid == null) {
            throw new IllegalArgumentException("User ID and Job Posting ID must not be null");
        }
        // 交易外的防禦性 Feign 驗證：跨網路 RPC 呼叫不應佔用資料庫事務
        if (!userServiceFeignClient.existsUserById(userUuid)) {
            throw new ResourceNotFoundException("User not found");
        }

        return transactionExecutor.executeWritable(() -> {
            if (userJobLinkDataAccess.existsByUserIdAndJobPostingId(userUuid, jobUuid)) {
                throw new ResourceConflictException("Job already bound to current user");
            }
            JobPosting jobPosting = jobPostingDataAccess.findById(jobUuid)
                    .orElseThrow(() -> new ResourceNotFoundException("Job posting not found"));
            UserJobLink link = new UserJobLink();
            link.setUserId(userUuid);
            link.setJobPosting(jobPosting);
            link = userJobLinkDataAccess.save(link);
            return userJobLinkMapper.toVo(link);
        });
    }

    @Override
    @Transactional
    @Caching(evict = {
        @CacheEvict(value = "userJobLinks", key = "'byuser:' + #currentUserId"),
        @CacheEvict(value = "userJobLinks", key = "'byjob:' + #jobPostingId"),
        @CacheEvict(value = "userJobLinks", key = "'currentuser:' + #currentUserId")
    })
    public void removeJobFromCurrentUser(String currentUserId, String jobPostingId) {
        UUID userUuid = mapUuid(currentUserId);
        UUID jobUuid = mapUuid(jobPostingId);
        if (userUuid == null || jobUuid == null) {
            throw new IllegalArgumentException("User ID and Job Posting ID must not be null");
        }
        if (!userJobLinkDataAccess.existsByUserIdAndJobPostingId(userUuid, jobUuid)) {
            throw new ResourceNotFoundException("Job binding not found");
        }
        userJobLinkDataAccess.deleteByUserIdAndJobPostingId(userUuid, jobUuid);
    }

    @Override
    public List<UserJobLinkVo> getCurrentUserJobLinks(String currentUserId) {
        return cacheExecutor.executeCacheableList("userJobLinks", "currentuser:" + currentUserId, () ->
                getUserJobLinksByUserId(currentUserId)
        );
    }

    @Override
    public PageResult<UserJobLinkVo> searchUserJobLinks(UserJobLinkSearchQuery query) {
        return transactionExecutor.executeReadOnly(() -> {
            SEARCH_SORT_POLICY.validate(query.getSortBy(), query.getSortDir());
            Page<UserJobLink> page = userJobLinkDataAccess.searchUserJobLinks(query);
            List<UserJobLinkVo> content = page.getContent().stream()
                    .map(userJobLinkMapper::toVo)
                    .toList();
            return PageResult.of(page, content);
        });
    }

    private UUID mapUuid(String id) {
        return UuidParseUtil.parseNonBlank(id);
    }
}
