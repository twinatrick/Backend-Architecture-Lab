package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Event.AlarmEvent;
import com.example.BackendArchitectureLab.Service.IAlarmService;
import com.example.BackendArchitectureLab.Service.IAlertCheckLimitService;
import com.example.BackendArchitectureLab.Service.IApiFetcher;
import com.example.BackendArchitectureLab.Service.IAquarkDataCommandService;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AquarkApiReturnVo;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AquarkDataRaw;
import com.example.BackendArchitectureLab.Vo.AquarkUse.RowData;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CheckApiServiceTest {

    @Mock
    private IApiFetcher apiFetcher;

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private IAlarmService alarmService;

    @Mock
    private IAquarkDataCommandService aquarkDataCommandService;

    @Mock
    private IAlertCheckLimitService alertCheckLimitService;

    @InjectMocks
    private CheckApiService checkApiService;

    @Test
    void getApiOnlyUrl_whenSuccessful_shouldReturnResponse() throws IOException {
        String url = "https://example.com/api";
        String expectedResponse = "{\"key\":\"value\"}";
        when(apiFetcher.get(url)).thenReturn(expectedResponse);

        String result = checkApiService.getApiOnlyUrl(url);

        assertEquals(expectedResponse, result);
        verify(apiFetcher, times(1)).get(url);
    }

    @Test
    void getApiOnlyUrl_whenIOException_shouldPropagate() throws IOException {
        String url = "https://example.com/api";
        when(apiFetcher.get(url)).thenThrow(new IOException("Connection refused"));

        assertThrows(IOException.class, () -> checkApiService.getApiOnlyUrl(url));
    }

    @Test
    void checkValue_whenNoValuesExceedLimit_shouldReturnEmptyList() {
        Timestamp now = Timestamp.valueOf(LocalDateTime.of(2024, 6, 27, 10, 0, 0));
        AquarkDataRaw data = createAquarkDataRaw(1f, 2f, 3f, 4f, 5f, 6f, 7f, 20f, 50f, 5f, 1f);
        data.setStation_id("ST-001");
        data.setTrans_time(now);

        List<AlarmEvent> result = checkApiService.checkValue(data, defaultLimits());

        assertTrue(result.isEmpty());
    }

    @Test
    void checkValue_whenAllValuesExceedLimit_shouldReturnAlarmWithAllFields() {
        Timestamp now = Timestamp.valueOf(LocalDateTime.of(2024, 6, 27, 10, 0, 0));
        AquarkDataRaw data = createAquarkDataRaw(15f, 16f, 17f, 18f, 19f, 20f, 21f, 35f, 70f, 12f, 8f);
        data.setWaterSpeedAquark(8f);
        data.setStation_id("ST-001");
        data.setTrans_time(now);

        List<AlarmEvent> result = checkApiService.checkValue(data, defaultLimits());

        assertEquals(1, result.size());
        String message = result.getFirst().getMessage();
        assertEquals("ERROR", result.getFirst().getLevel());
        assertTrue(message.contains("ST-001"));
        assertTrue(message.contains("v1超出限制"));
        assertTrue(message.contains("v2超出限制"));
        assertTrue(message.contains("v3超出限制"));
        assertTrue(message.contains("v4超出限制"));
        assertTrue(message.contains("v5超出限制"));
        assertTrue(message.contains("v6超出限制"));
        assertTrue(message.contains("v7超出限制"));
        assertTrue(message.contains("temperature超出限制"));
        assertTrue(message.contains("moisture超出限制"));
        assertTrue(message.contains("rain_d超出限制"));
        assertTrue(message.contains("water_speed_aquark超出限制"));
        assertTrue(message.contains("echo超出限制"));
    }

    @Test
    void checkValue_whenSomeValuesExceedAndMissingThresholdExists_shouldSkipMissingThresholdSafely() {
        Timestamp now = Timestamp.valueOf(LocalDateTime.of(2024, 6, 27, 10, 0, 0));
        AquarkDataRaw data = createAquarkDataRaw(20f, 20f, 3f, 4f, 5f, 6f, 7f, 20f, 50f, 5f, 1f);
        data.setStation_id("ST-003");
        data.setTrans_time(now);

        Map<String, Double> limits = new LinkedHashMap<>(defaultLimits());
        limits.remove("v1"); // 缺少 v1 門檻時不得拋出 NPE

        List<AlarmEvent> result = assertDoesNotThrow(() -> checkApiService.checkValue(data, limits));

        assertEquals(1, result.size());
        String message = result.getFirst().getMessage();
        assertFalse(message.contains("v1超出限制"));
        assertTrue(message.contains("v2超出限制"));
    }

    @Test
    void getAquarkApiData_shouldBatchLoadLimitsOnceAndNotCallPerColumnGetLimit() throws IOException {
        String jsonResponse = "{}";
        RowData rowData = new RowData();
        rowData.setStation_id("ST-001");
        rowData.setObs_time("2024-06-27 10:00:00");
        rowData.setRain_d(15f);
        AquarkApiReturnVo returnVo = new AquarkApiReturnVo();
        returnVo.setRaw(List.of(rowData));
        AquarkDataRaw savedData = createAquarkDataRaw(15f, 2f, 3f, 4f, 5f, 6f, 7f, 25f, 55f, 15f, 1f);
        savedData.setStation_id("ST-001");
        savedData.setTrans_time(Timestamp.valueOf(LocalDateTime.of(2024, 6, 27, 10, 0, 0)));

        when(apiFetcher.get(anyString())).thenReturn(jsonResponse);
        when(objectMapper.readValue(jsonResponse, AquarkApiReturnVo.class)).thenReturn(returnVo);
        when(aquarkDataCommandService.insertAquarkData(any(AquarkDataRaw.class))).thenReturn(savedData);
        when(alertCheckLimitService.getLimitMapByTable("aquark_data")).thenReturn(defaultLimits());

        checkApiService.getAquarkApiData();

        verify(apiFetcher, times(5)).get(anyString());
        verify(aquarkDataCommandService, times(5)).insertAquarkData(any(AquarkDataRaw.class));
        verify(alertCheckLimitService, times(1)).getLimitMapByTable("aquark_data");
        verify(alertCheckLimitService, never()).getLimit(anyString(), anyString());
        verify(alarmService, times(1)).processAlarm(anyList());
    }

    @Test
    void getAquarkApiData_whenSingleUrlFails_shouldLogAndContinueRemainingUrls() throws IOException {
        String okJson = "{\"ok\":true}";
        RowData rowData = new RowData();
        rowData.setStation_id("ST-002");
        rowData.setObs_time("2024-07-06 10:00:00");
        rowData.setRain_d(5f);
        AquarkApiReturnVo returnVo = new AquarkApiReturnVo();
        returnVo.setRaw(List.of(rowData));
        AquarkDataRaw savedData = createAquarkDataRaw(1f, 2f, 3f, 4f, 5f, 6f, 7f, 25f, 55f, 5f, 1f);
        savedData.setStation_id("ST-002");
        savedData.setTrans_time(Timestamp.valueOf(LocalDateTime.of(2024, 7, 6, 10, 0, 0)));

        when(apiFetcher.get("https://app.aquark.com.tw/api/raw/Angle2024/240627"))
                .thenThrow(new IOException("Read timed out"));
        when(apiFetcher.get("https://app.aquark.com.tw/api/raw/Angle2024/240706")).thenReturn(okJson);
        when(apiFetcher.get("https://app.aquark.com.tw/api/raw/Angle2024/240708")).thenReturn(okJson);
        when(apiFetcher.get("https://app.aquark.com.tw/api/raw/Angle2024/240709"))
                .thenThrow(new IOException("HTTP 503"));
        when(apiFetcher.get("https://app.aquark.com.tw/api/raw/Angle2024/240710")).thenReturn(okJson);

        when(objectMapper.readValue(okJson, AquarkApiReturnVo.class)).thenReturn(returnVo);
        when(aquarkDataCommandService.insertAquarkData(any(AquarkDataRaw.class))).thenReturn(savedData);
        when(alertCheckLimitService.getLimitMapByTable("aquark_data")).thenReturn(defaultLimits());

        assertDoesNotThrow(() -> checkApiService.getAquarkApiData());

        verify(apiFetcher, times(5)).get(anyString());
        verify(aquarkDataCommandService, times(3)).insertAquarkData(any(AquarkDataRaw.class));
        verify(alertCheckLimitService, times(1)).getLimitMapByTable("aquark_data");
        verify(alarmService, never()).processAlarm(any());
    }

    @Test
    void getAquarkApiData_whenAllUrlsFail_shouldFinishGracefullyWithoutQueryingLimits() throws IOException {
        when(apiFetcher.get(anyString())).thenThrow(new IOException("API unavailable"));

        assertDoesNotThrow(() -> checkApiService.getAquarkApiData());

        verify(apiFetcher, times(5)).get(anyString());
        verify(alertCheckLimitService, never()).getLimitMapByTable(anyString());
        verify(aquarkDataCommandService, never()).insertAquarkData(any(AquarkDataRaw.class));
        verify(alarmService, never()).processAlarm(any());
    }

    private Map<String, Double> defaultLimits() {
        Map<String, Double> limits = new LinkedHashMap<>();
        limits.put("v1", 10.0);
        limits.put("v2", 10.0);
        limits.put("v3", 10.0);
        limits.put("v4", 10.0);
        limits.put("v5", 10.0);
        limits.put("v6", 10.0);
        limits.put("v7", 10.0);
        limits.put("temperature", 30.0);
        limits.put("moisture", 60.0);
        limits.put("rain_d", 10.0);
        limits.put("water_speed_aquark", 5.0);
        limits.put("echo", 3.0);
        return limits;
    }

    private AquarkDataRaw createAquarkDataRaw(float v1, float v2, float v3, float v4,
                                              float v5, float v6, float v7,
                                              float temperature, float moisture,
                                              float rain_d, float echo) {
        AquarkDataRaw data = new AquarkDataRaw();
        data.setId(UUID.randomUUID().toString());
        data.setV1(v1);
        data.setV2(v2);
        data.setV3(v3);
        data.setV4(v4);
        data.setV5(v5);
        data.setV6(v6);
        data.setV7(v7);
        data.setTemperature(temperature);
        data.setMoisture(moisture);
        data.setRain_d(rain_d);
        data.setEcho(echo);
        data.setWaterSpeedAquark(2f);
        return data;
    }
}
