package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Service.IVoiceDiaryCurrentUserService;
import com.example.BackendArchitectureLab.Service.IVoiceDiaryService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import lombok.RequiredArgsConstructor;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VoiceDiaryCurrentUserService implements IVoiceDiaryCurrentUserService {

    private final SecurityUtil securityUtil;
    private final IVoiceDiaryService voiceDiaryService;

    @Override
    public PageResult<VoiceDiaryVo> searchCurrentUserDiaries(String requestedUserId, VoiceDiarySearchQuery query) {
        String currentUserId = resolveAuthorizedUserId(requestedUserId);
        return voiceDiaryService.searchByUserId(currentUserId, query);
    }

    @Override
    public Flux<ServerSentEvent<List<VoiceDiaryVo>>> streamCurrentUserDiaries(String requestedUserId, int chunkSize) {
        String currentUserId = resolveAuthorizedUserId(requestedUserId);
        return voiceDiaryService.streamByUserIdChunked(currentUserId, chunkSize);
    }

    private String resolveAuthorizedUserId(String requestedUserId) {
        UUID currentUserId = securityUtil.requireCurrentUserId();
        if (requestedUserId != null && !requestedUserId.isBlank() && !currentUserId.toString().equals(requestedUserId)) {
            throw new AccessDeniedException("Access denied - you do not have permission to access another user's diary");
        }
        return currentUserId.toString();
    }
}
