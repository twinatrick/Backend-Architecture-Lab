package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Service.IVoiceDiaryCurrentUserService;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;

@RestController
@RequestMapping("/external/diary")
@ApiControllerTag(name = "Voice Diary", description = "語音日記雙軌分頁與串流查詢相關 API")
@RequiredArgsConstructor
@RequirePermission(layer = "Diary")
public class DiaryController {

    private final IVoiceDiaryCurrentUserService voiceDiaryCurrentUserService;

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationAuth(summary = "分頁搜尋個人語音日記", description = "依條件分頁搜尋當前登入使用者的語音日記。")
    public ResponseType<PageResult<VoiceDiaryVo>> searchDiaries(
            @ApiQuery(name = "userId", required = false, description = "目標使用者 UUID（可選，僅允許查詢本人）", example = "00000000-0000-0000-0000-000000000001") String userId,
            @ApiBody(description = "語音日記分頁搜尋條件") VoiceDiarySearchQuery query) {
        return new ResponseType<>(voiceDiaryCurrentUserService.searchCurrentUserDiaries(userId, query));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationAuth(summary = "串流取得個人語音日記 (SSE)", description = "以 Server-Sent Events 分區塊串流取得當前登入使用者的語音日記。")
    public Flux<ServerSentEvent<List<VoiceDiaryVo>>> streamDiaries(
            @ApiQuery(name = "userId", required = false, description = "目標使用者 UUID（可選，僅允許查詢本人）", example = "00000000-0000-0000-0000-000000000001") String userId,
            @ApiQuery(name = "chunkSize", defaultValue = "250", description = "單一串流區塊筆數", example = "250") int chunkSize) {
        return voiceDiaryCurrentUserService.streamCurrentUserDiaries(userId, chunkSize);
    }
}
