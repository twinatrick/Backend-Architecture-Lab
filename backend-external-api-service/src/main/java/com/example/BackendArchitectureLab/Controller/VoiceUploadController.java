package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Dto.Query.VoiceUploadSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateVoiceUploadRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateVoiceTranslationRequest;
import com.example.BackendArchitectureLab.Service.IUserVoiceUploadCurrentUserService;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.UserVoiceUploadVo;
import com.example.BackendArchitectureLab.Vo.VoiceTranslationVo;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/voice-uploads")
@ApiControllerTag(name = "Voice Uploads", description = "語音上傳與翻譯管理相關 API")
@RequiredArgsConstructor
public class VoiceUploadController {

    private final IUserVoiceUploadCurrentUserService voiceUploadCurrentUserService;

    @PostMapping
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "建立語音上傳", description = "建立新的語音上傳記錄並綁定當前使用者。")
    public ResponseType<UserVoiceUploadVo> createUpload(
            @ApiBody(description = "語音上傳記錄資料") CreateVoiceUploadRequest request) {
        return new ResponseType<>(voiceUploadCurrentUserService.createCurrentUserUpload(request));
    }

    @GetMapping("/{id}")
    @RequirePermission("View")
    @ApiOperationOk(summary = "依 ID 取得語音上傳", description = "依 ID 取得語音上傳記錄，僅限擁有者。")
    public ResponseType<UserVoiceUploadVo> getUpload(
            @ApiPath(name = "id", description = "語音上傳記錄 UUID", format = "uuid") UUID id) {
        return new ResponseType<>(voiceUploadCurrentUserService.getCurrentUserUploadById(id));
    }

    @PostMapping("/current/search")
    @RequirePermission("View")
    @ApiOperationOk(summary = "搜尋當前使用者上傳記錄", description = "分頁搜尋當前使用者的語音上傳記錄。")
    public ResponseType<PageResult<UserVoiceUploadVo>> searchCurrentUserUploads(
            @ApiBody(description = "語音上傳分頁搜尋條件") VoiceUploadSearchQuery query) {
        return new ResponseType<>(voiceUploadCurrentUserService.searchCurrentUserUploads(query));
    }

    @PostMapping("/{id}/translations")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "建立語音翻譯", description = "為指定語音上傳建立翻譯記錄，僅限擁有者。")
    public ResponseType<VoiceTranslationVo> createTranslation(
            @ApiPath(name = "id", description = "語音上傳記錄 UUID", format = "uuid") UUID uploadId,
            @ApiBody(description = "語音翻譯記錄資料") CreateVoiceTranslationRequest request) {
        return new ResponseType<>(voiceUploadCurrentUserService.createCurrentUserTranslation(uploadId, request));
    }

    @GetMapping("/{id}/translations")
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得語音翻譯列表", description = "取得指定語音上傳的所有翻譯記錄，僅限擁有者。")
    public ResponseType<List<VoiceTranslationVo>> getTranslations(
            @ApiPath(name = "id", description = "語音上傳記錄 UUID", format = "uuid") UUID uploadId) {
        return new ResponseType<>(voiceUploadCurrentUserService.getCurrentUserTranslationsByUploadId(uploadId));
    }
}
