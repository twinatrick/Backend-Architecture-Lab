package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.Ignore;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationOk;
import com.example.BackendArchitectureLab.Dto.Request.IncidentReportRequest;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Service.IOperationalIncidentService;
import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 跨服務內部維運事件回報入口。
 * 受 Gateway InnerEndpointBlockFilter 阻擋公開存取；
 * 不使用背景使用者 JWT，由獨立高熵來源服務憑證認證並反查唯一來源服務名稱。
 */
@RestController
@RequestMapping("/incidents/inner")
@RequiredArgsConstructor
@ApiControllerTag(name = "內部維運事件回報", description = "僅供微服務內部憑證回報失敗事件")
public class OperationalIncidentInternalController {

    private final IOperationalIncidentService operationalIncidentService;

    @Ignore
    @PostMapping("/report")
    @ApiOperationOk(summary = "內部回報維運事件", description = "由來源服務以獨立高熵憑證回報失敗事件")
    public ResponseType<String> reportIncident(
            @RequestHeader(value = OperationalIncidentReporterClient.REPORTER_TOKEN_HEADER, required = false) String rawToken,
            @ApiBody(description = "維運事件回報負載") IncidentReportRequest request) {
        var vo = operationalIncidentService.authenticateAndIngestReport(rawToken, request);
        return ResponseType.Success(vo.getIncidentCode());
    }
}
