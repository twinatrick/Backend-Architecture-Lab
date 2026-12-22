package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Request.CreateVoiceUploadRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateVoiceTranslationRequest;

import com.example.BackendArchitectureLab.Dto.Query.VoiceUploadSearchQuery;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.UserVoiceUploadVo;
import com.example.BackendArchitectureLab.Vo.VoiceTranslationVo;

import java.util.List;
import java.util.UUID;

public interface IUserVoiceUploadCurrentUserService {

    UserVoiceUploadVo createCurrentUserUpload(CreateVoiceUploadRequest request);

    UserVoiceUploadVo getCurrentUserUploadById(UUID id);

    PageResult<UserVoiceUploadVo> searchCurrentUserUploads(VoiceUploadSearchQuery query);

    VoiceTranslationVo createCurrentUserTranslation(UUID uploadId, CreateVoiceTranslationRequest request);

    List<VoiceTranslationVo> getCurrentUserTranslationsByUploadId(UUID uploadId);
}
