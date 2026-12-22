package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.VoiceUploadSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateVoiceUploadRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateVoiceTranslationRequest;
import org.springframework.security.access.AccessDeniedException;
import com.example.BackendArchitectureLab.Service.IUserVoiceUploadCurrentUserService;
import com.example.BackendArchitectureLab.Service.IUserVoiceUploadService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.UserVoiceUploadVo;
import com.example.BackendArchitectureLab.Vo.VoiceTranslationVo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserVoiceUploadCurrentUserService implements IUserVoiceUploadCurrentUserService {

    private final SecurityUtil securityUtil;
    private final IUserVoiceUploadService voiceUploadService;

    @Override
    public UserVoiceUploadVo createCurrentUserUpload(CreateVoiceUploadRequest request) {
        String currentUserId = securityUtil.requireCurrentUserId().toString();
        UserVoiceUploadVo vo = UserVoiceUploadVo.builder()
                .userId(currentUserId).audioUrl(request.audioUrl()).fileName(request.fileName())
                .fileSize(request.fileSize()).duration(request.duration()).status(request.status()).build();
        return voiceUploadService.saveUpload(vo);
    }

    @Override
    public UserVoiceUploadVo getCurrentUserUploadById(UUID id) {
        UserVoiceUploadVo upload = voiceUploadService.getUploadById(id);
        String currentUserId = securityUtil.requireCurrentUserId().toString();
        verifyOwnership(currentUserId, upload);
        return upload;
    }

    @Override
    public PageResult<UserVoiceUploadVo> searchCurrentUserUploads(VoiceUploadSearchQuery query) {
        String currentUserId = securityUtil.requireCurrentUserId().toString();
        return voiceUploadService.searchUserUploads(currentUserId, query);
    }

    @Override
    public VoiceTranslationVo createCurrentUserTranslation(UUID uploadId, CreateVoiceTranslationRequest request) {
        UserVoiceUploadVo upload = voiceUploadService.getUploadById(uploadId);
        String currentUserId = securityUtil.requireCurrentUserId().toString();
        verifyOwnership(currentUserId, upload);
        VoiceTranslationVo vo = VoiceTranslationVo.builder().voiceUploadId(uploadId)
                .targetLanguage(request.targetLanguage()).translatedText(request.translatedText())
                .status(request.status()).translationEngine(request.translationEngine()).build();
        return voiceUploadService.saveTranslation(vo);
    }

    @Override
    public List<VoiceTranslationVo> getCurrentUserTranslationsByUploadId(UUID uploadId) {
        UserVoiceUploadVo upload = voiceUploadService.getUploadById(uploadId);
        String currentUserId = securityUtil.requireCurrentUserId().toString();
        verifyOwnership(currentUserId, upload);
        return voiceUploadService.getTranslationsByUploadId(uploadId);
    }

    private void verifyOwnership(String currentUserId, UserVoiceUploadVo upload) {
        if (!currentUserId.equals(upload.getUserId())) {
            throw new AccessDeniedException("無權存取此語音上傳記錄");
        }
    }
}
