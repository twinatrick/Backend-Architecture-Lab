package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Dto.Request.SkillBindingsRebindRequest;
import com.example.BackendArchitectureLab.Service.IProjectSkillCurrentUserService;
import com.example.BackendArchitectureLab.Service.ISkillCurrentUserService;
import com.example.BackendArchitectureLab.Util.SkillLevelBindingMapper;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/user/bindings")
@RequiredArgsConstructor
@RequirePermission(layer = "ProjectManagement")
@ApiControllerTag(name = "User Bindings", description = "使用者綁定自助服務相關 API")
public class UserBindingController {

    private static final Logger log = LoggerFactory.getLogger(UserBindingController.class);

    private final ISkillCurrentUserService skillCurrentUserService;
    private final IProjectSkillCurrentUserService projectSkillCurrentUserService;

    @PostMapping("/skill/rebind")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "重新綁定當前使用者技能", description = "以 diff 策略重新綁定當前使用者的技能等級關聯。")
    public ResponseType<String> rebindCurrentUserSkills(
            @ApiBody(description = "重新綁定技能清單請求") SkillBindingsRebindRequest request) {
        int bindingCount = request.getBindings() == null ? 0 : request.getBindings().size();
        log.info("Rebinding current user own skills with {} bindings", bindingCount);
        skillCurrentUserService.rebindCurrentUserSkills(SkillLevelBindingMapper.toSkillLevelMap(request.getBindings()));
        log.info("Rebound current user own skills successfully");
        return ResponseType.Success("當前使用者技能重新綁定成功");
    }

    @PostMapping("/project/{projectId}/skill/rebind")
    @RequirePermission("Edit")
    @ApiOperationBadRequest(summary = "重新綁定當前使用者專案技能", description = "以 diff 策略重新綁定可管理專案的技能關聯。")
    public ResponseType<String> rebindCurrentUserProjectSkills(
            @ApiPath(name = "projectId", description = "目標專案 UUID", format = "uuid") UUID projectId,
            @ApiBody(description = "重新綁定技能清單請求") SkillBindingsRebindRequest request) {
        int bindingCount = request.getBindings() == null ? 0 : request.getBindings().size();
        log.info("Rebinding current user project {} with {} skill bindings", projectId, bindingCount);
        projectSkillCurrentUserService.rebindPersonalProjectSkills(projectId, SkillLevelBindingMapper.toSkillLevelMap(request.getBindings()));
        log.info("Rebound current user project {} skills successfully", projectId);
        return ResponseType.Success("當前使用者專案技能重新綁定成功");
    }

}
