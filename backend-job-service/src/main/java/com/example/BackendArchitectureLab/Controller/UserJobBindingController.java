package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Service.IUserJobLinkCurrentUserService;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.UserJobLinkVo;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/user/bindings/job")
@RequiredArgsConstructor
@RequirePermission(layer = "UserJobLink")
@ApiControllerTag(name = "User Job Bindings", description = "使用者職缺綁定自助服務相關 API")
public class UserJobBindingController {

    private final IUserJobLinkCurrentUserService userJobLinkCurrentUserService;

    @PostMapping("/{jobPostingId}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "綁定職缺", description = "當前使用者綁定一筆職缺。")
    public ResponseType<UserJobLinkVo> addJob(
            @ApiPath(name = "jobPostingId", description = "目標職缺 UUID", format = "uuid") String jobPostingId) {
        UserJobLinkVo result = userJobLinkCurrentUserService.addJobToCurrentUser(jobPostingId);
        return ResponseType.Success(result, "職缺綁定成功");
    }

    @DeleteMapping("/{jobPostingId}")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "解除綁定職缺", description = "當前使用者解除綁定一筆職缺。")
    public ResponseType<String> removeJob(
            @ApiPath(name = "jobPostingId", description = "目標職缺 UUID", format = "uuid") String jobPostingId) {
        userJobLinkCurrentUserService.removeJobFromCurrentUser(jobPostingId);
        return ResponseType.Success("職缺解除綁定成功");
    }

    @GetMapping
    @RequirePermission("View")
    @ApiOperationOk(summary = "取得已綁定職缺列表", description = "取得當前使用者所有已綁定的職缺。")
    public ResponseType<List<UserJobLinkVo>> getMyJobs() {
        List<UserJobLinkVo> result = userJobLinkCurrentUserService.getCurrentUserJobLinks();
        return ResponseType.Success(result, "已綁定職缺查詢成功");
    }

}
