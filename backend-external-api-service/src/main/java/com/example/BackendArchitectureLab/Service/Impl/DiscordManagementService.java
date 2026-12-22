package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IDiscordGfMessageDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IDiscordGfSessionDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IDiscordSubscriptionDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.DiscordGfSessionSearchQuery;
import com.example.BackendArchitectureLab.Dto.Query.DiscordSubscriptionSearchQuery;
import com.example.BackendArchitectureLab.Entity.DiscordGfMessage;
import com.example.BackendArchitectureLab.Entity.DiscordGfSession;
import com.example.BackendArchitectureLab.Entity.DiscordSubscription;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Mapper.DiscordGfMessageMapper;
import com.example.BackendArchitectureLab.Mapper.DiscordSubscriptionMapper;
import com.example.BackendArchitectureLab.Mapper.GfSessionMapper;
import com.example.BackendArchitectureLab.Service.IDiscordManagementService;
import com.example.BackendArchitectureLab.Util.ChunkedSseStreamHelper;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.DiscordGfMessageVo;
import com.example.BackendArchitectureLab.Vo.DiscordGfSessionVo;
import com.example.BackendArchitectureLab.Vo.DiscordSubscriptionVo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DiscordManagementService implements IDiscordManagementService {

    private static final int MAX_MESSAGE_PAGE_SIZE = 100;

    private static final SearchSortPolicy SEARCH_SESSION_SORT_POLICY = new SearchSortPolicy(
            "id", "version", "guildId", "channelId", "userId", "active", "prompt",
            "voiceEnabled", "voiceSampleKey", "voiceSampleText", "gfName", "gfAvatarUrl", "language",
            "createdBy", "updatedBy", "createdTime", "updatedTime"
    );

    private static final SearchSortPolicy SEARCH_SUBSCRIPTION_SORT_POLICY = new SearchSortPolicy(
            "id", "version", "guildId", "channelId", "botType", "webhookUrl", "webhookId", "language",
            "createdBy", "updatedBy", "createdTime", "updatedTime"
    );

    private final IDiscordGfSessionDataAccess discordGfSessionDataAccess;
    private final IDiscordGfMessageDataAccess discordGfMessageDataAccess;
    private final IDiscordSubscriptionDataAccess discordSubscriptionDataAccess;
    private final GfSessionMapper gfSessionMapper;
    private final DiscordGfMessageMapper discordGfMessageMapper;
    private final DiscordSubscriptionMapper discordSubscriptionMapper;
    private final TransactionExecutor transactionExecutor;

    @Override
    public PageResult<DiscordGfSessionVo> searchSessions(DiscordGfSessionSearchQuery query) {
        return transactionExecutor.executeReadOnly(() -> {
            SEARCH_SESSION_SORT_POLICY.validate(query.getSortBy(), query.getSortDir());
            Page<DiscordGfSession> page = discordGfSessionDataAccess.searchSessions(query);
            List<DiscordGfSessionVo> vos = gfSessionMapper.toDiscordVoList(page.getContent());
            return PageResult.of(page, vos);
        });
    }

    @Override
    public Flux<ServerSentEvent<List<DiscordGfSessionVo>>> streamSessionsChunked(int chunkSize) {
        return ChunkedSseStreamHelper.stream(
                "discord sessions",
                chunkSize,
                (page, safeChunkSize) -> transactionExecutor.executeReadOnly(() -> {
                    PageRequest pageRequest = PageRequest.of(page, safeChunkSize, Sort.by(Sort.Direction.ASC, "id"));
                    return discordGfSessionDataAccess.findAllPaged(pageRequest)
                            .map(gfSessionMapper::toVo);
                })
        );
    }

    @Override
    @Transactional(readOnly = true)
    public DiscordGfSessionVo getSessionById(UUID id) {
        return discordGfSessionDataAccess.findById(id)
                .map(gfSessionMapper::toVo)
                .orElseThrow(() -> new ResourceNotFoundException("Discord session not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<DiscordGfMessageVo> getSessionMessages(UUID id, int page, int size) {
        if (discordGfSessionDataAccess.findById(id).isEmpty()) {
            throw new ResourceNotFoundException("Discord session not found");
        }
        if (page < 0 || size <= 0 || size > MAX_MESSAGE_PAGE_SIZE) {
            throw new IllegalArgumentException("Invalid message pagination parameters");
        }
        Page<DiscordGfMessage> messagePage = discordGfMessageDataAccess.findMessagesPageBySessionId(
                id,
                PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "createdTime"))
        );
        return PageResult.of(messagePage, discordGfMessageMapper.toVoList(messagePage.getContent()));
    }

    @Override
    @Transactional
    public DiscordGfSessionVo toggleSessionActive(UUID id) {
        DiscordGfSession session = discordGfSessionDataAccess.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Discord session not found"));
        session.setActive(!Boolean.TRUE.equals(session.getActive()));
        DiscordGfSession saved = discordGfSessionDataAccess.save(session);
        return gfSessionMapper.toVo(saved);
    }

    @Override
    @Transactional
    public void deleteSession(UUID id) {
        DiscordGfSession session = discordGfSessionDataAccess.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Discord session not found"));
        discordGfMessageDataAccess.deleteBySessionId(id);
        discordGfSessionDataAccess.delete(session);
    }

    @Override
    public PageResult<DiscordSubscriptionVo> searchSubscriptions(DiscordSubscriptionSearchQuery query) {
        return transactionExecutor.executeReadOnly(() -> {
            SEARCH_SUBSCRIPTION_SORT_POLICY.validate(query.getSortBy(), query.getSortDir());
            Page<DiscordSubscription> page = discordSubscriptionDataAccess.searchSubscriptions(query);
            List<DiscordSubscriptionVo> vos = discordSubscriptionMapper.toVoList(page.getContent());
            return PageResult.of(page, vos);
        });
    }

    @Override
    public Flux<ServerSentEvent<List<DiscordSubscriptionVo>>> streamSubscriptionsChunked(int chunkSize) {
        return ChunkedSseStreamHelper.stream(
                "discord subscriptions",
                chunkSize,
                (page, safeChunkSize) -> transactionExecutor.executeReadOnly(() -> {
                    PageRequest pageRequest = PageRequest.of(page, safeChunkSize, Sort.by(Sort.Direction.ASC, "id"));
                    return discordSubscriptionDataAccess.findAllPaged(pageRequest)
                            .map(discordSubscriptionMapper::toVo);
                })
        );
    }

    @Override
    @Transactional
    public void deleteSubscription(UUID id) {
        DiscordSubscription sub = discordSubscriptionDataAccess.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Discord subscription not found"));
        discordSubscriptionDataAccess.delete(sub);
    }
}
