package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Event.AlarmEvent;
import com.example.BackendArchitectureLab.Service.IAlarmService;
import com.example.BackendArchitectureLab.Service.IAlertCheckLimitService;
import com.example.BackendArchitectureLab.Service.IApiFetcher;
import com.example.BackendArchitectureLab.Service.IAquarkDataCommandService;
import com.example.BackendArchitectureLab.Service.ICheckApiService;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AquarkApiReturnVo;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AquarkDataRaw;
import com.example.BackendArchitectureLab.Vo.AquarkUse.RowData;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CheckApiService implements ICheckApiService {

    private static final String AQUARK_TABLE_NAME = "aquark_data";
    private static final List<String> AQUARK_SOURCE_URLS = List.of(
            "https://app.aquark.com.tw/api/raw/Angle2024/240627",
            "https://app.aquark.com.tw/api/raw/Angle2024/240706",
            "https://app.aquark.com.tw/api/raw/Angle2024/240708",
            "https://app.aquark.com.tw/api/raw/Angle2024/240709",
            "https://app.aquark.com.tw/api/raw/Angle2024/240710"
    );

    private final IApiFetcher apiFetcher;
    private final ObjectMapper objectMapper;
    private final IAlarmService alarmService;
    private final IAquarkDataCommandService aquarkDataCommandService;
    private final IAlertCheckLimitService alertCheckLimitService;

    @Override
    public String getApiOnlyUrl(String url) throws IOException {
        return apiFetcher.get(url);
    }

    @Override
    public void getAquarkApiData() throws IOException {
        log.debug("CheckApiService.getAquarkApiData");
        List<AquarkDataRaw> aquarkDataRawList = new ArrayList<>();
        for (String url : AQUARK_SOURCE_URLS) {
            try {
                String result = getApiOnlyUrl(url);
                AquarkApiReturnVo aquarkApiReturnVo = objectMapper.readValue(result, AquarkApiReturnVo.class);
                if (aquarkApiReturnVo == null || aquarkApiReturnVo.getRaw() == null) {
                    log.warn("水情資料來源回應缺少 raw 陣列，略過此來源 [url={}]", url);
                    continue;
                }
                log.debug("AquarkApiReturnVo Raw size [url={}]: {}", url, aquarkApiReturnVo.getRaw().size());
                aquarkDataRawList.addAll(aquarkApiReturnVo.getRaw().stream().map(RowData::transToDbData).toList());
            } catch (Exception ex) {
                log.warn("擷取水情資料來源失敗，記錄並繼續處理其餘網址 [url={}]: {}", url, ex.getMessage());
            }
        }
        if (aquarkDataRawList.isEmpty()) {
            return;
        }
        Map<String, Double> limits = alertCheckLimitService.getLimitMapByTable(AQUARK_TABLE_NAME);
        List<AlarmEvent> alarmMessages = new ArrayList<>();
        for (AquarkDataRaw data : aquarkDataRawList) {
            AquarkDataRaw aquarkData = aquarkDataCommandService.insertAquarkData(data);
            if (aquarkData != null) {
                alarmMessages.addAll(checkValue(aquarkData, limits));
            }
        }
        if (!alarmMessages.isEmpty()) {
            alarmService.processAlarm(alarmMessages);
        }
    }

    List<AlarmEvent> checkValue(AquarkDataRaw data) {
        return checkValue(data, alertCheckLimitService.getLimitMapByTable(AQUARK_TABLE_NAME));
    }

    List<AlarmEvent> checkValue(AquarkDataRaw data, Map<String, Double> limits) {
        Map<String, Double> effectiveLimits = limits != null ? limits : Map.of();
        StringBuilder exceededBuilder = new StringBuilder();
        int alertCount = 0;

        alertCount += appendIfExceeded(exceededBuilder, "v1", data.getV1(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "v2", data.getV2(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "v3", data.getV3(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "v4", data.getV4(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "v5", data.getV5(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "v6", data.getV6(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "v7", data.getV7(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "temperature", data.getTemperature(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "moisture", data.getMoisture(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "rain_d", data.getRain_d(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "water_speed_aquark", data.getWaterSpeedAquark(), effectiveLimits);
        alertCount += appendIfExceeded(exceededBuilder, "echo", data.getEcho(), effectiveLimits);

        if (alertCount > 0) {
            AlarmEvent alarmMessage = new AlarmEvent();
            alarmMessage.setLevel("ERROR");
            String transTimeText = data.getTrans_time() != null ? data.getTrans_time().toString() : "unknown";
            alarmMessage.setMessage(data.getStation_id() + "Date:" + transTimeText + exceededBuilder);
            return List.of(alarmMessage);
        }
        return List.of();
    }

    private static int appendIfExceeded(
            StringBuilder builder,
            String columnName,
            float value,
            Map<String, Double> limits) {
        Double limit = limits.get(columnName);
        if (limit != null && value > limit) {
            builder.append(columnName).append("超出限制,");
            return 1;
        }
        return 0;
    }
}
