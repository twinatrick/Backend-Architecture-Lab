package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.VoiceUploadSearchQuery;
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
    public UserVoiceUploadVo createCurrentUserUpload(UserVoiceUploadVo vo) {
        String currentUserId = securityUtil.requireCurrentUserId().toString();
        vo.setUserId(currentUserId);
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
    public VoiceTranslationVo createCurrentUserTranslation(UUID uploadId, VoiceTranslationVo vo) {
        UserVoiceUploadVo upload = voiceUploadService.getUploadById(uploadId);
        String currentUserId = securityUtil.requireCurrentUserId().toString();
        verifyOwnership(currentUserId, upload);
        vo.setVoiceUploadId(uploadId);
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
            throw new IllegalStateException("Access denied - you do not own this voice upload");
        }
    }
}
