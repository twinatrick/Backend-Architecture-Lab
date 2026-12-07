package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.VoiceUploadSearchQuery;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.UserVoiceUploadVo;
import com.example.BackendArchitectureLab.Vo.VoiceTranslationVo;

import java.util.List;
import java.util.UUID;

public interface IUserVoiceUploadCurrentUserService {

    UserVoiceUploadVo createCurrentUserUpload(UserVoiceUploadVo vo);

    UserVoiceUploadVo getCurrentUserUploadById(UUID id);

    PageResult<UserVoiceUploadVo> searchCurrentUserUploads(VoiceUploadSearchQuery query);

    VoiceTranslationVo createCurrentUserTranslation(UUID uploadId, VoiceTranslationVo vo);

    List<VoiceTranslationVo> getCurrentUserTranslationsByUploadId(UUID uploadId);
}
