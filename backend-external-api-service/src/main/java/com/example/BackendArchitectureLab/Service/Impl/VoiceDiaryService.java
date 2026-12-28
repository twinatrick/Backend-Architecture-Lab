package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IVoiceDiaryDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Entity.VoiceDiary;
import com.example.BackendArchitectureLab.Mapper.VoiceDiaryMapper;
import com.example.BackendArchitectureLab.Service.IVoiceDiaryService;
import com.example.BackendArchitectureLab.Util.ChunkedSseStreamHelper;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;

@Service
@RequiredArgsConstructor
public class VoiceDiaryService implements IVoiceDiaryService {

    private static final SearchSortPolicy SEARCH_SORT_POLICY = new SearchSortPolicy(
            "id", "language", "source", "createdTime", "updatedTime"
    );

    private final IVoiceDiaryDataAccess voiceDiaryDataAccess;
    private final VoiceDiaryMapper voiceDiaryMapper;
    private final TransactionExecutor transactionExecutor;

    @Override
    public PageResult<VoiceDiaryVo> searchByUserId(String userId, VoiceDiarySearchQuery query) {
        VoiceDiarySearchQuery effectiveQuery = query != null ? query : new VoiceDiarySearchQuery();
        return transactionExecutor.executeReadOnly(() -> {
            SEARCH_SORT_POLICY.validate(effectiveQuery.getSortBy(), effectiveQuery.getSortDir());
            Page<VoiceDiary> page = voiceDiaryDataAccess.searchByUserId(userId, effectiveQuery);
            List<VoiceDiaryVo> vos = page.getContent().stream()
                    .map(voiceDiaryMapper::toVo)
                    .toList();
            return PageResult.of(page, vos);
        });
    }

    @Override
    public Flux<ServerSentEvent<List<VoiceDiaryVo>>> streamByUserIdChunked(String userId, int chunkSize) {
        return ChunkedSseStreamHelper.stream(
                "voice diaries",
                chunkSize,
                (page, size) -> transactionExecutor.executeReadOnly(() -> {
                    PageRequest pageRequest = PageRequest.of(
                            page,
                            size,
                            Sort.by(Sort.Direction.DESC, "createdTime")
                    );
                    return voiceDiaryDataAccess.findByUserIdPaged(userId, pageRequest)
                            .map(voiceDiaryMapper::toVo);
                })
        );
    }
}
