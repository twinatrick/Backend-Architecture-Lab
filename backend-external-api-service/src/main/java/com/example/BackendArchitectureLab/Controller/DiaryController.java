package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Service.IVoiceDiaryCurrentUserService;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/external/diary")
@ApiControllerTag(name = "Voice Diary", description = "語音日記查詢相關 API")
@RequiredArgsConstructor
public class DiaryController {

    private final IVoiceDiaryCurrentUserService voiceDiaryCurrentUserService;

    @GetMapping
    @RequirePermission("View")
    @ApiOperationOk(summary = "依使用者取得語音日記", description = "取得當前登入使用者的語音日記列表。")
    public ResponseType<List<VoiceDiaryVo>> getByUser(
            @ApiQuery(name = "userId", required = false, description = "目標使用者 UUID（可選，僅允許查詢本人）", example = "00000000-0000-0000-0000-000000000001") String userId) {
        return new ResponseType<>(voiceDiaryCurrentUserService.findCurrentUserDiaries(userId));
    }
}
