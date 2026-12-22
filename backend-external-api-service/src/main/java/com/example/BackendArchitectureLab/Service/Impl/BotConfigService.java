package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IBotConfigDataAccess;
import com.example.BackendArchitectureLab.Entity.BotConfig;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Mapper.BotConfigMapper;
import com.example.BackendArchitectureLab.Service.IBotConfigService;
import com.example.BackendArchitectureLab.Util.BatchCacheHelper;
import com.example.BackendArchitectureLab.Util.ChunkedSseStreamHelper;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Vo.BotConfigVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Dto.Query.BotConfigSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateBotConfigRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateBotConfigRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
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
public class BotConfigService implements IBotConfigService {

    private static final SearchSortPolicy SEARCH_SORT_POLICY = new SearchSortPolicy(
            "id", "version", "platform", "configKey", "configValue", "description",
            "costLimitDaily", "costAlertAt",
            "createdBy", "updatedBy", "createdTime", "updatedTime"
    );

    private final IBotConfigDataAccess botConfigDataAccess;
    private final BotConfigMapper botConfigMapper;
    private final TransactionExecutor transactionExecutor;
    private final CacheManager cacheManager;

    @Override
    public PageResult<BotConfigVo> searchBotConfigs(BotConfigSearchQuery query) {
        return transactionExecutor.executeReadOnly(() -> {
            SEARCH_SORT_POLICY.validate(query.getSortBy(), query.getSortDir());

            Page<BotConfig> page = botConfigDataAccess.searchBotConfigs(query);

            List<BotConfigVo> vos = page.getContent().stream()
                    .map(botConfigMapper::toVo)
                    .toList();

            return PageResult.of(page, vos);
        });
    }

    @Override
    public Flux<ServerSentEvent<List<BotConfigVo>>> streamBotConfigsChunked(int chunkSize) {
        return ChunkedSseStreamHelper.stream(
                "bot configs",
                chunkSize,
                (page, safeChunkSize) -> transactionExecutor.executeReadOnly(() -> {
                    PageRequest pageRequest = PageRequest.of(page, safeChunkSize, Sort.by(Sort.Direction.ASC, "id"));
                    return botConfigDataAccess.findAllPaged(pageRequest)
                            .map(botConfigMapper::toVo);
                })
        );
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "botConfigs", key = "#id")
    public BotConfigVo findById(UUID id) {
        return botConfigDataAccess.findById(id)
                .map(botConfigMapper::toVo)
                .orElseThrow(() -> new AppException("NOT_FOUND", "BotConfig not found", 404));
    }

    @Override
    @Transactional(readOnly = true)
    public BatchResultVo<BotConfigVo> getConfigsByIds(List<UUID> ids) {
        return BatchCacheHelper.fetchBatchWithCache(
                cacheManager,
                "botConfigs",
                ids,
                missingIds -> transactionExecutor.executeReadOnly(() -> {
                    List<BotConfig> entities = botConfigDataAccess.findAllById(new ArrayList<>(missingIds));
                    List<BotConfigVo> vos = new ArrayList<>();
                    for (BotConfig entity : entities) {
                        vos.add(botConfigMapper.toVo(entity));
                    }
                    return vos;
                }),
                BotConfigVo::getId
        );
    }

    @Override
    @Transactional
    public BotConfigVo create(CreateBotConfigRequest request) {
        BotConfig entity = botConfigMapper.toEntity(request);
        return botConfigMapper.toVo(botConfigDataAccess.save(entity));
    }

    @Override
    @Transactional
    @CacheEvict(value = "botConfigs", key = "#id")
    public BotConfigVo update(UUID id, UpdateBotConfigRequest request) {
        BotConfig existing = botConfigDataAccess.findById(id)
                .orElseThrow(() -> new AppException("NOT_FOUND", "BotConfig not found", 404));
        existing.setPlatform(request.platform());
        existing.setConfigKey(request.configKey());
        existing.setConfigValue(request.configValue());
        existing.setDescription(request.description());
        return botConfigMapper.toVo(botConfigDataAccess.save(existing));
    }

    @Override
    @Transactional
    @CacheEvict(value = "botConfigs", key = "#id")
    public void delete(UUID id) {
        if (!botConfigDataAccess.existsById(id)) {
            throw new AppException("NOT_FOUND", "BotConfig not found", 404);
        }
        botConfigDataAccess.deleteById(id);
    }
}
