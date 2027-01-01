package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IAquarkDataDataAccess;
import com.example.BackendArchitectureLab.Entity.AquarkData;
import com.example.BackendArchitectureLab.Mapper.AquarkDataMapper;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AquarkDataRaw;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AverageAquark;
import com.example.BackendArchitectureLab.DataAccess.specification.CriteriaApiFilter;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Dto.Query.AquarkDataSearchQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for AquarkDataQueryService.
 * Uses Mockito to mock DataAccess dependencies.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AquarkDataQueryServiceTest {

    @Mock
    private TransactionExecutor transactionExecutor;

    @Mock
    private IAquarkDataDataAccess aquarkDataDataAccess;

    @Mock
    private AquarkDataMapper aquarkDataMapper;

    @InjectMocks
    private AquarkDataQueryService aquarkDataQueryService;

    private Date baseDate;

    @BeforeEach
    void setUp() {
        lenient().when(transactionExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        lenient().when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });

        Calendar cal = Calendar.getInstance();
        cal.set(2024, Calendar.JANUARY, 10, 8, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        baseDate = cal.getTime();

        when(aquarkDataMapper.toVo(any(AquarkData.class))).thenAnswer(invocation -> {
            AquarkData data = invocation.getArgument(0);
            AquarkDataRaw raw = new AquarkDataRaw();
            raw.setId(data.getId() == null ? null : data.getId().toString());
            raw.setStation_id(data.getStation_id());
            raw.setTrans_time(data.getTrans_time());
            raw.setRain_d(data.getRain_d());
            raw.setMoisture(data.getMoisture());
            raw.setTemperature(data.getTemperature());
            raw.setEcho(data.getEcho());
            raw.setWaterSpeedAquark(data.getWaterSpeedAquark());
            raw.setV1(data.getV1());
            raw.setV2(data.getV2());
            raw.setV3(data.getV3());
            raw.setV4(data.getV4());
            raw.setV5(data.getV5());
            raw.setV6(data.getV6());
            raw.setV7(data.getV7());
            raw.setPeak(data.isPeak());
            raw.setCSQ(data.getCSQ());
            return raw;
        });
        when(aquarkDataMapper.toEntity(any(AquarkDataRaw.class))).thenAnswer(invocation -> {
            AquarkDataRaw raw = invocation.getArgument(0);
            AquarkData data = new AquarkData();
            if (raw.getId() != null && !raw.getId().isBlank()) {
                data.setId(UUID.fromString(raw.getId()));
            }
            data.setStation_id(raw.getStation_id());
            data.setTrans_time(raw.getTrans_time());
            data.setRain_d(raw.getRain_d());
            data.setMoisture(raw.getMoisture());
            data.setTemperature(raw.getTemperature());
            data.setEcho(raw.getEcho());
            data.setWaterSpeedAquark(raw.getWaterSpeedAquark());
            data.setV1(raw.getV1());
            data.setV2(raw.getV2());
            data.setV3(raw.getV3());
            data.setV4(raw.getV4());
            data.setV5(raw.getV5());
            data.setV6(raw.getV6());
            data.setV7(raw.getV7());
            data.setPeak(raw.isPeak());
            data.setCSQ(raw.getCSQ());
            return data;
        });
    }

    @Test
    void testGetAquarkDataWithFilter_EmptyListRejectedBeforeQuery() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> aquarkDataQueryService.getAquarkDataWithFilter(List.of()));

        assertTrue(exception.getMessage().contains("分頁搜尋或分塊串流"));
        verifyNoInteractions(aquarkDataDataAccess);
    }

    @Test
    void testGetAquarkDataWithFilter_NullRejectedBeforeQuery() {
        assertThrows(IllegalArgumentException.class,
                () -> aquarkDataQueryService.getAquarkDataWithFilter(null));

        verifyNoInteractions(aquarkDataDataAccess);
    }

    @Test
    void testGetAquarkDataWithFilter_WithFilters() {
        AquarkData data = buildAquarkData(UUID.randomUUID(), "S2", baseDate, 10f, 30f, 20f, 1f, 2f, false);
        CriteriaApiFilter filter = new CriteriaApiFilter();
        filter.setColumnName("station_id");
        filter.setType(0);
        filter.setEqual(true);
        filter.setStringValue("S2");

        when(aquarkDataDataAccess.findByCriteria(List.of(filter))).thenReturn(List.of(data));

        List<AquarkDataRaw> result = aquarkDataQueryService.getAquarkDataWithFilter(List.of(filter));

        assertEquals(1, result.size());
        assertEquals("S2", result.get(0).getStation_id());
        verify(aquarkDataDataAccess, times(1)).findByCriteria(List.of(filter));
        verify(aquarkDataDataAccess, never()).findAll();
    }

    @Test
    void testGetColumnNameList_ExposesOnlyBusinessWhitelistWithoutInternalAuditFields() {
        List<String> columns = aquarkDataQueryService.getColumnNameList();

        assertTrue(columns.contains("station_id"));
        assertTrue(columns.contains("CSQ"));
        assertTrue(columns.contains("trans_time"));
        assertTrue(columns.contains("waterSpeedAquark"));
        assertFalse(columns.contains("id"));
        assertFalse(columns.contains("createdBy"));
        assertFalse(columns.contains("updatedBy"));
        assertFalse(columns.contains("createdTime"));
        assertFalse(columns.contains("updatedTime"));
    }

    @Test
    void testFiltersWhitelist_RejectsUnknownOrInternalFieldsBeforeDataAccess() {
        CriteriaApiFilter internalFilter = new CriteriaApiFilter();
        internalFilter.setColumnName("createdBy");
        internalFilter.setEqual(true);
        internalFilter.setStringValue("admin");

        assertThrows(IllegalArgumentException.class,
                () -> aquarkDataQueryService.getAquarkDataWithFilter(List.of(internalFilter)));

        AquarkDataSearchQuery badQuery = new AquarkDataSearchQuery();
        CriteriaApiFilter unknownFilter = new CriteriaApiFilter();
        unknownFilter.setColumnName("password_hash");
        badQuery.setFilters(List.of(unknownFilter));

        assertThrows(IllegalArgumentException.class,
                () -> aquarkDataQueryService.searchAquarkData(badQuery));
        verifyNoInteractions(aquarkDataDataAccess);
    }

    @Test
    void testGetAquarkData_NullStationOrTime() {
        AquarkDataRaw data = new AquarkDataRaw();

        assertNull(aquarkDataQueryService.getAquarkData(data));
        verify(aquarkDataDataAccess, never()).findByStationIdAndTransTime(any(), any());
    }

    @Test
    void testGetAquarkData_Found() {
        AquarkData data = buildAquarkData(UUID.randomUUID(), "S1", baseDate, 10f, 20f, 30f, 1f, 2f, false);
        when(aquarkDataDataAccess.findByStationIdAndTransTime("S1", baseDate)).thenReturn(List.of(data));

        AquarkDataRaw input = aquarkDataMapper.toVo(data);
        AquarkDataRaw result = aquarkDataQueryService.getAquarkData(input);

        assertNotNull(result);
        assertEquals("S1", result.getStation_id());
    }

    @Test
    void testGetAquarkData_NotFound() {
        AquarkDataRaw data = new AquarkDataRaw();
        data.setStation_id("S1");
        data.setTrans_time(baseDate);
        when(aquarkDataDataAccess.findByStationIdAndTransTime("S1", baseDate)).thenReturn(List.of());

        AquarkDataRaw result = aquarkDataQueryService.getAquarkData(data);

        assertNull(result);
    }

    @Test
    void testGetAverageAquark() {
        Date time1 = baseDate;
        Date time2 = addHours(baseDate, 4);
        Date time3 = addHours(baseDate, 6);

        AquarkData s1a = buildAquarkData(UUID.randomUUID(), "S1", time1, 24f, 10f, 20f, 2f, 1f, false);
        AquarkData s1b = buildAquarkData(UUID.randomUUID(), "S1", time2, 48f, 20f, 30f, 4f, 2f, false);
        AquarkData s2a = buildAquarkData(UUID.randomUUID(), "S2", time3, 24f, 30f, 40f, 6f, 3f, false);

        when(aquarkDataDataAccess.findByCriteria(any())).thenReturn(List.of(s1a, s1b, s2a));

        List<AverageAquark> result = aquarkDataQueryService.getAverageAquark(addHours(baseDate, -1), addHours(baseDate, 10));

        assertEquals(2, result.size());

        Optional<AverageAquark> s1Result = result.stream().filter(a -> "S1".equals(a.getStation_id())).findFirst();
        Optional<AverageAquark> s2Result = result.stream().filter(a -> "S2".equals(a.getStation_id())).findFirst();

        assertTrue(s1Result.isPresent());
        assertTrue(s2Result.isPresent());

        AverageAquark s1Average = s1Result.get();
        assertEquals(2f, s1Average.getRain_d());
        assertEquals(15f, s1Average.getMoisture());
        assertEquals(25f, s1Average.getTemperature());
        assertEquals(3f, s1Average.getEcho());

        AverageAquark s2Average = s2Result.get();
        assertEquals(1f, s2Average.getRain_d());
        assertEquals(30f, s2Average.getMoisture());
        assertEquals(40f, s2Average.getTemperature());
    }

    @Test
    void testSearchAquarkData_DefaultPaging() {
        AquarkData data = buildAquarkData(UUID.randomUUID(), "S1", baseDate, 12f, 50f, 24f, 1f, 2f, true);
        Page<AquarkData> page = new PageImpl<>(List.of(data), PageRequest.of(0, 20), 1);
        when(aquarkDataDataAccess.findByCriteriaPaged(anyList(), any(Pageable.class))).thenReturn(page);

        PageResult<AquarkDataRaw> result = aquarkDataQueryService.searchAquarkData(null);

        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        assertEquals("S1", result.getContent().getFirst().getStation_id());
        assertEquals(1L, result.getTotalElements());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(aquarkDataDataAccess, times(1)).findByCriteriaPaged(eq(List.of()), pageableCaptor.capture());
        Pageable captured = pageableCaptor.getValue();
        assertEquals(0, captured.getPageNumber());
        assertEquals(20, captured.getPageSize());
        assertNotNull(captured.getSort().getOrderFor("trans_time"));
        assertEquals(Sort.Direction.DESC, captured.getSort().getOrderFor("trans_time").getDirection());
    }

    @Test
    void testSearchAquarkData_CustomPagingAndSort() {
        AquarkData data = buildAquarkData(UUID.randomUUID(), "S2", baseDate, 5f, 40f, 22f, 1f, 2f, false);
        Page<AquarkData> page = new PageImpl<>(List.of(data));
        when(aquarkDataDataAccess.findByCriteriaPaged(anyList(), any(Pageable.class))).thenReturn(page);

        AquarkDataSearchQuery query = new AquarkDataSearchQuery();
        query.setPage(2);
        query.setSize(50);
        query.setSortBy("station_id");
        query.setSortDir("asc");

        PageResult<AquarkDataRaw> result = aquarkDataQueryService.searchAquarkData(query);

        assertNotNull(result);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(aquarkDataDataAccess, times(1)).findByCriteriaPaged(eq(List.of()), pageableCaptor.capture());
        Pageable captured = pageableCaptor.getValue();
        assertEquals(2, captured.getPageNumber());
        assertEquals(50, captured.getPageSize());
        assertNotNull(captured.getSort().getOrderFor("station_id"));
        assertEquals(Sort.Direction.ASC, captured.getSort().getOrderFor("station_id").getDirection());
    }

    @Test
    void testSearchAquarkData_PageSizeCappedAt100() {
        Page<AquarkData> page = new PageImpl<>(List.of());
        when(aquarkDataDataAccess.findByCriteriaPaged(anyList(), any(Pageable.class))).thenReturn(page);

        AquarkDataSearchQuery query = new AquarkDataSearchQuery();
        query.setSize(500);

        aquarkDataQueryService.searchAquarkData(query);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(aquarkDataDataAccess, times(1)).findByCriteriaPaged(anyList(), pageableCaptor.capture());
        assertEquals(100, pageableCaptor.getValue().getPageSize());
    }

    @Test
    void testSearchAquarkData_WithFilters() {
        CriteriaApiFilter filter = new CriteriaApiFilter();
        filter.setColumnName("station_id");
        filter.setType(0);
        filter.setEqual(true);
        filter.setStringValue("S1");

        AquarkDataSearchQuery query = new AquarkDataSearchQuery();
        query.setFilters(List.of(filter));

        Page<AquarkData> page = new PageImpl<>(List.of());
        when(aquarkDataDataAccess.findByCriteriaPaged(eq(List.of(filter)), any(Pageable.class))).thenReturn(page);

        PageResult<AquarkDataRaw> result = aquarkDataQueryService.searchAquarkData(query);

        assertNotNull(result);
        verify(aquarkDataDataAccess, times(1)).findByCriteriaPaged(eq(List.of(filter)), any(Pageable.class));
    }

    @Test
    void testSearchAquarkData_AliasSortNormalized() {
        Page<AquarkData> page = new PageImpl<>(List.of());
        when(aquarkDataDataAccess.findByCriteriaPaged(anyList(), any(Pageable.class))).thenReturn(page);

        AquarkDataSearchQuery query = new AquarkDataSearchQuery();
        query.setSortBy("transTime");

        aquarkDataQueryService.searchAquarkData(query);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(aquarkDataDataAccess, times(1)).findByCriteriaPaged(anyList(), pageableCaptor.capture());
        assertNotNull(pageableCaptor.getValue().getSort().getOrderFor("trans_time"));
    }

    @Test
    void testStreamAquarkDataChunked_Success() {
        AquarkData d1 = buildAquarkData(UUID.randomUUID(), "STATION_1", baseDate, 10f, 60f, 25f, 5f, 1.2f, false);
        AquarkData d2 = buildAquarkData(UUID.randomUUID(), "STATION_2", baseDate, 12f, 65f, 26f, 6f, 1.4f, false);

        Page<AquarkData> page0 = new PageImpl<>(List.of(d1), PageRequest.of(0, 1, Sort.by("id").ascending()), 2);
        Page<AquarkData> page1 = new PageImpl<>(List.of(d2), PageRequest.of(1, 1, Sort.by("id").ascending()), 2);

        when(aquarkDataDataAccess.findAllPaged(PageRequest.of(0, 10, Sort.by("id").ascending()))).thenReturn(page0);
        when(aquarkDataDataAccess.findAllPaged(PageRequest.of(1, 10, Sort.by("id").ascending()))).thenReturn(page1);

        Flux<ServerSentEvent<List<AquarkDataRaw>>> flux = aquarkDataQueryService.streamAquarkDataChunked(10);

        StepVerifier.create(flux)
                .assertNext(event -> {
                    assertEquals("chunk", event.event());
                    assertEquals("0", event.id());
                    assertEquals(1, event.data().size());
                    assertEquals("STATION_1", event.data().getFirst().getStation_id());
                })
                .assertNext(event -> {
                    assertEquals("chunk", event.event());
                    assertEquals("1", event.id());
                    assertEquals(1, event.data().size());
                    assertEquals("STATION_2", event.data().getFirst().getStation_id());
                })
                .assertNext(event -> {
                    assertEquals("complete", event.event());
                    assertTrue(event.data().isEmpty());
                })
                .verifyComplete();
    }

    @Test
    void testStreamAquarkDataChunked_Empty() {
        Page<AquarkData> emptyPage = new PageImpl<>(List.of(), PageRequest.of(0, 10, Sort.by("id").ascending()), 0);
        when(aquarkDataDataAccess.findAllPaged(PageRequest.of(0, 10, Sort.by("id").ascending()))).thenReturn(emptyPage);

        Flux<ServerSentEvent<List<AquarkDataRaw>>> flux = aquarkDataQueryService.streamAquarkDataChunked(10);

        StepVerifier.create(flux)
                .assertNext(event -> {
                    assertEquals("complete", event.event());
                    assertTrue(event.data().isEmpty());
                })
                .verifyComplete();
    }

    @Test
    void testStreamAquarkDataChunked_Error() {
        when(aquarkDataDataAccess.findAllPaged(any())).thenThrow(new RuntimeException("DB Connection failed"));

        Flux<ServerSentEvent<List<AquarkDataRaw>>> flux = aquarkDataQueryService.streamAquarkDataChunked(10);

        StepVerifier.create(flux)
                .assertNext(event -> {
                    assertEquals("error", event.event());
                    assertNotNull(event.comment());
                })
                .verifyComplete();
    }

    private AquarkData buildAquarkData(UUID key, String stationId, Date transTime, float rain, float moisture,
                                       float temperature, float echo, float waterSpeed, boolean peak) {
        AquarkData data = new AquarkData();
        data.setId(key);
        data.setStation_id(stationId);
        data.setTrans_time(transTime);
        data.setRain_d(rain);
        data.setMoisture(moisture);
        data.setTemperature(temperature);
        data.setEcho(echo);
        data.setWaterSpeedAquark(waterSpeed);
        data.setPeak(peak);
        data.setV1(1f);
        data.setV2(2f);
        data.setV3(3f);
        data.setV4(4f);
        data.setV5(5f);
        data.setV6(6f);
        data.setV7(7f);
        return data;
    }

    private Date addHours(Date date, int hours) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        cal.add(Calendar.HOUR_OF_DAY, hours);
        return cal.getTime();
    }
}
