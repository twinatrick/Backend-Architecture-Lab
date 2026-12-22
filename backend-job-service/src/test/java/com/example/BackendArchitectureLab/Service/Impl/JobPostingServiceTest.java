package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Request.UpdateJobPostingRequest;

import com.example.BackendArchitectureLab.Crawler.Impl.CompositeJobCrawler;
import com.example.BackendArchitectureLab.DataAccess.ICompanyDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IJobPostingDataAccess;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Dto.Request.CreateJobPostingRequest;
import com.example.BackendArchitectureLab.Vo.JobPostingVo;
import com.example.BackendArchitectureLab.Dto.Query.JobPostingSearchQuery;
import com.example.BackendArchitectureLab.Entity.Company;
import com.example.BackendArchitectureLab.Entity.CompanyWebsite;
import com.example.BackendArchitectureLab.Entity.JobPosting;
import com.example.BackendArchitectureLab.Feign.ExternalApiServiceFeignClient;
import com.example.BackendArchitectureLab.Mapper.JobPostingMapper;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.test.StepVerifier;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JobPostingServiceTest {

    @Mock
    private IJobPostingDataAccess jobPostingDataAccess;

    @Mock
    private ICompanyDataAccess companyDataAccess;

    @Mock
    private JobPostingMapper jobPostingMapper;

    @Mock
    private CompositeJobCrawler jobCrawler;

    @Mock
    private ExternalApiServiceFeignClient aiServiceFeignClient;

    @Mock
    private CacheManager cacheManager;

    @Mock
    private TransactionExecutor transactionExecutor;

    @Mock
    private CacheExecutor cacheExecutor;

    @InjectMocks
    private JobPostingService jobPostingService;

    private Company testCompany;
    private JobPosting testJobPosting;
    private JobPostingVo testJobPostingVo;
    private UUID companyId;
    private UUID jobPostingId;

    @BeforeEach
    void setUp() {
        when(transactionExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        lenient().when(cacheExecutor.executeCacheableList(anyString(), any(), any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(2);
            return supplier.get();
        });

        companyId = UUID.randomUUID();
        jobPostingId = UUID.randomUUID();

        testCompany = new Company();
        testCompany.setId(companyId);
        testCompany.setName("Test Company");

        testJobPosting = new JobPosting();
        testJobPosting.setId(jobPostingId);
        testJobPosting.setCompany(testCompany);
        testJobPosting.setTitle("Software Engineer");
        testJobPosting.setUrl("https://example.com/job");

        testJobPostingVo = new JobPostingVo();
        testJobPostingVo.setId(jobPostingId.toString());
        testJobPostingVo.setCompanyId(companyId.toString());
        testJobPostingVo.setCompanyName("Test Company");
        testJobPostingVo.setTitle("Software Engineer");
        testJobPostingVo.setUrl("https://example.com/job");

        when(jobPostingMapper.toVo(any(JobPosting.class))).thenAnswer(invocation -> {
            JobPosting jp = invocation.getArgument(0);
            JobPostingVo vo = new JobPostingVo();
            if (jp.getId() != null) {
                vo.setId(jp.getId().toString());
            }
            if (jp.getCompany() != null) {
                vo.setCompanyId(jp.getCompany().getId().toString());
                vo.setCompanyName(jp.getCompany().getName());
            }
            vo.setTitle(jp.getTitle());
            vo.setUrl(jp.getUrl());
            vo.setDescription(jp.getDescription());
            vo.setRequirements(jp.getRequirements());
            vo.setResponsibilities(jp.getResponsibilities());
            vo.setSalaryRange(jp.getSalaryRange());
            vo.setPostedDate(jp.getPostedDate());
            vo.setGeminiAnalysis(jp.getGeminiAnalysis());
            return vo;
        });
    }

    @Test
    @DisplayName("Should create job posting successfully")
    void testCreateJobPosting() {
        CreateJobPostingRequest request = new CreateJobPostingRequest();
        request.setCompanyId(companyId.toString());
        request.setTitle("Software Engineer");
        request.setUrl("https://example.com/job");

        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenAnswer(invocation -> {
            JobPosting jp = invocation.getArgument(0);
            jp.setId(jobPostingId);
            return jp;
        });

        JobPostingVo result = jobPostingService.createJobPosting(request);

        assertNotNull(result);
        assertEquals("Software Engineer", result.getTitle());
        verify(companyDataAccess).findById(companyId);
        verify(jobPostingDataAccess).save(any(JobPosting.class));
    }

    @Test
    @DisplayName("Should throw exception when company not found in createJobPosting")
    void testCreateJobPosting_CompanyNotFound() {
        CreateJobPostingRequest request = new CreateJobPostingRequest();
        request.setCompanyId(UUID.randomUUID().toString());
        request.setTitle("Title");
        request.setUrl("https://example.com");

        when(companyDataAccess.findById(any(UUID.class))).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> jobPostingService.createJobPosting(request));
    }

    @Test
    @DisplayName("Should stream job postings chunked successfully")
    void testStreamJobPostingsChunked_Success() {
        when(jobPostingDataAccess.findAllPaged(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(testJobPosting)));

        StepVerifier.create(jobPostingService.streamJobPostingsChunked(250))
                .assertNext(sse -> {
                    assertEquals("chunk", sse.event());
                    assertEquals("0", sse.id());
                    assertNotNull(sse.data());
                    assertEquals(1, sse.data().size());
                    assertEquals("Software Engineer", sse.data().get(0).getTitle());
                })
                .assertNext(sse -> {
                    assertEquals("complete", sse.event());
                })
                .verifyComplete();

        verify(jobPostingDataAccess).findAllPaged(any(Pageable.class));
    }

    @Test
    @DisplayName("Should emit error event without data when database error occurs")
    void testStreamJobPostingsChunked_DatabaseError_ShouldEmitErrorEventWithoutData() {
        when(jobPostingDataAccess.findAllPaged(any(Pageable.class)))
                .thenThrow(new RuntimeException("Database error"));

        StepVerifier.create(jobPostingService.streamJobPostingsChunked(250))
                .assertNext(sse -> {
                    assertEquals("error", sse.event());
                    assertNull(sse.data());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("Should get job posting by id successfully")
    void testGetJobPostingById() {
        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.of(testJobPosting));

        JobPostingVo result = jobPostingService.getJobPostingById(jobPostingId.toString());

        assertNotNull(result);
        assertEquals(jobPostingId.toString(), result.getId());
        verify(jobPostingDataAccess).findById(jobPostingId);
    }

    @Test
    @DisplayName("Should throw exception when id is null in getJobPostingById")
    void testGetJobPostingById_NullId() {
        assertThrows(AppException.class, () -> jobPostingService.getJobPostingById(null));
    }

    @Test
    @DisplayName("Should throw exception when id is blank in getJobPostingById")
    void testGetJobPostingById_BlankId() {
        assertThrows(AppException.class, () -> jobPostingService.getJobPostingById("  "));
    }

    @Test
    @DisplayName("Should throw exception when job posting not found")
    void testGetJobPostingById_NotFound() {
        when(jobPostingDataAccess.findById(any(UUID.class))).thenReturn(Optional.empty());

        assertThrows(AppException.class,
                () -> jobPostingService.getJobPostingById(jobPostingId.toString()));
    }

    @Test
    @DisplayName("Should update job posting successfully")
    void testUpdateJobPosting() {
        UpdateJobPostingRequest updateVo = new UpdateJobPostingRequest();
        updateVo.setTitle("Senior Software Engineer");
        updateVo.setSalaryRange("100k-150k");

        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.of(testJobPosting));
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenReturn(testJobPosting);

        JobPostingVo result = jobPostingService.updateJobPosting(jobPostingId.toString(), updateVo);

        assertNotNull(result);
        verify(jobPostingDataAccess).findById(jobPostingId);
        verify(jobPostingDataAccess).save(any(JobPosting.class));
    }

    @Test
    @DisplayName("Should update job posting with company change")
    void testUpdateJobPosting_WithCompanyChange() {
        UUID newCompanyId = UUID.randomUUID();
        Company newCompany = new Company();
        newCompany.setId(newCompanyId);
        newCompany.setName("New Company");

        UpdateJobPostingRequest updateVo = new UpdateJobPostingRequest();
        updateVo.setCompanyId(newCompanyId);

        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.of(testJobPosting));
        when(companyDataAccess.findById(newCompanyId)).thenReturn(Optional.of(newCompany));
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenReturn(testJobPosting);

        JobPostingVo result = jobPostingService.updateJobPosting(jobPostingId.toString(), updateVo);

        assertNotNull(result);
        verify(companyDataAccess).findById(newCompanyId);
        verify(cacheExecutor).evict("jobPostings", "bycompany:" + companyId);
    }

    @Test
    @DisplayName("Should throw exception when update id is null")
    void testUpdateJobPosting_NullId() {
        UpdateJobPostingRequest updateVo = new UpdateJobPostingRequest();

        assertThrows(IllegalArgumentException.class, () -> jobPostingService.updateJobPosting(null, updateVo));
    }

    @Test
    @DisplayName("職缺更新省略欄位維持原值，空字串可清空描述")
    void updatePreservesOmittedFieldsAndAllowsEmptyDescription() {
        testJobPosting.setDescription("原有描述");
        String title = testJobPosting.getTitle();
        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.of(testJobPosting));
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenReturn(testJobPosting);
        jobPostingService.updateJobPosting(jobPostingId.toString(), new UpdateJobPostingRequest());
        assertEquals(title, testJobPosting.getTitle());
        assertEquals("原有描述", testJobPosting.getDescription());
        UpdateJobPostingRequest request = new UpdateJobPostingRequest();
        request.setDescription("");
        jobPostingService.updateJobPosting(jobPostingId.toString(), request);
        assertEquals("", testJobPosting.getDescription());
        assertEquals(title, testJobPosting.getTitle());
        assertEquals(companyId, testJobPosting.getCompany().getId());
        verify(companyDataAccess, never()).findById(any());
    }

    @Test
    @DisplayName("Should throw exception when update id is blank")
    void testUpdateJobPosting_BlankId() {
        UpdateJobPostingRequest updateVo = new UpdateJobPostingRequest();

        assertThrows(IllegalArgumentException.class, () -> jobPostingService.updateJobPosting("  ", updateVo));
    }

    @Test
    @DisplayName("Should throw exception when job posting not found for update")
    void testUpdateJobPosting_NotFound() {
        UpdateJobPostingRequest updateVo = new UpdateJobPostingRequest();

        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> jobPostingService.updateJobPosting(jobPostingId.toString(), updateVo));
    }

    @Test
    @DisplayName("Should throw exception when company not found for update")
    void testUpdateJobPosting_CompanyNotFound() {
        UUID newCompanyId = UUID.randomUUID();
        UpdateJobPostingRequest updateVo = new UpdateJobPostingRequest();
        updateVo.setCompanyId(newCompanyId);

        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.of(testJobPosting));
        when(companyDataAccess.findById(newCompanyId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> jobPostingService.updateJobPosting(jobPostingId.toString(), updateVo));
    }

    @Test
    @DisplayName("Should delete job posting successfully")
    void testDeleteJobPosting() {
        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.of(testJobPosting));

        jobPostingService.deleteJobPosting(jobPostingId.toString());

        verify(jobPostingDataAccess).findById(jobPostingId);
        verify(jobPostingDataAccess).deleteById(jobPostingId);
    }

    @Test
    @DisplayName("Should throw exception when delete id is null")
    void testDeleteJobPosting_NullId() {
        assertThrows(IllegalArgumentException.class, () -> jobPostingService.deleteJobPosting(null));
    }

    @Test
    @DisplayName("Should throw exception when job posting not found for delete")
    void testDeleteJobPosting_NotFound() {
        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> jobPostingService.deleteJobPosting(jobPostingId.toString()));
    }

    @Test
    @DisplayName("Should get job postings by company id")
    void testGetJobPostingsByCompanyId() {
        when(jobPostingDataAccess.findByCompanyId(companyId)).thenReturn(List.of(testJobPosting));

        List<JobPostingVo> result = jobPostingService.getJobPostingsByCompanyId(companyId.toString());

        assertEquals(1, result.size());
        verify(jobPostingDataAccess).findByCompanyId(companyId);
    }

    @Test
    @DisplayName("Should throw exception when company id is null")
    void testGetJobPostingsByCompanyId_NullId() {
        assertThrows(IllegalArgumentException.class,
                () -> jobPostingService.getJobPostingsByCompanyId(null));
    }

    @Test
    @DisplayName("Should update job posting with all fields set")
    void testUpdateJobPosting_AllFields() {
        UpdateJobPostingRequest updateVo = new UpdateJobPostingRequest();
        updateVo.setCompanyId(companyId);
        updateVo.setTitle("Senior Software Engineer");
        updateVo.setUrl("https://example.com/new-job");
        updateVo.setDescription("New description");
        updateVo.setRequirements("New requirements");
        updateVo.setResponsibilities("New responsibilities");
        updateVo.setSalaryRange("150k-200k");
        updateVo.setPostedDate(LocalDate.now());
        updateVo.setGeminiAnalysis("New analysis");

        when(jobPostingDataAccess.findById(jobPostingId)).thenReturn(Optional.of(testJobPosting));
        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenReturn(testJobPosting);

        JobPostingVo result = jobPostingService.updateJobPosting(jobPostingId.toString(), updateVo);

        assertNotNull(result);
        verify(jobPostingDataAccess).findById(jobPostingId);
        verify(companyDataAccess).findById(companyId);
        verify(jobPostingDataAccess).save(any(JobPosting.class));
    }

    @Test
    @DisplayName("Should throw exception when company id is null in scrapeAndAnalyzeJobs")
    void testScrapeAndAnalyzeJobs_NullId() {
        assertThrows(IllegalArgumentException.class,
                () -> jobPostingService.scrapeAndAnalyzeJobs(null));
    }

    @Test
    @DisplayName("Should scrape and analyze jobs with existing match")
    void testScrapeAndAnalyzeJobs_WithExistingMatch() {
        String url = "https://example.com/careers";
        CompanyWebsite website = new CompanyWebsite(url);
        website.setCompany(testCompany);
        testCompany.setWebsites(List.of(website));

        JobPosting existingJob = new JobPosting();
        existingJob.setId(UUID.randomUUID());
        existingJob.setCompany(testCompany);
        existingJob.setTitle("Software Engineer");
        existingJob.setSalaryRange("100k-150k");

        AiJobPostingVo aiJob = AiJobPostingVo.builder()
                .title("Software Engineer")
                .salaryRange("100k-150k")
                .url("https://example.com/job")
                .build();

        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));
        when(jobCrawler.crawl(url)).thenReturn("<html>careers page</html>");
        when(aiServiceFeignClient.analyzeJobPostings(anyString(), anyString()))
                .thenReturn(List.of(aiJob));
        when(jobPostingDataAccess.findByCompanyId(companyId)).thenReturn(List.of(existingJob));
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenReturn(existingJob);

        List<JobPostingVo> result = jobPostingService.scrapeAndAnalyzeJobs(companyId.toString());

        assertEquals(1, result.size());
        verify(jobPostingDataAccess).save(any(JobPosting.class));
    }

    @Test
    @DisplayName("Should scrape and analyze jobs with null title in AI data")
    void testScrapeAndAnalyzeJobs_NullTitle() {
        String url = "https://example.com/careers";
        CompanyWebsite website = new CompanyWebsite(url);
        website.setCompany(testCompany);
        testCompany.setWebsites(List.of(website));

        AiJobPostingVo aiJob = AiJobPostingVo.builder()
                .title(null)
                .url("https://example.com/job")
                .build();

        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));
        when(jobCrawler.crawl(url)).thenReturn("<html>job content</html>");
        when(aiServiceFeignClient.analyzeJobPostings(anyString(), anyString()))
                .thenReturn(List.of(aiJob));
        when(jobPostingDataAccess.findByCompanyId(companyId)).thenReturn(List.of());
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenAnswer(invocation -> {
            JobPosting jp = invocation.getArgument(0);
            jp.setId(UUID.randomUUID());
            return jp;
        });

        List<JobPostingVo> result = jobPostingService.scrapeAndAnalyzeJobs(companyId.toString());

        assertEquals(1, result.size());
        assertEquals("Unknown Title", result.get(0).getTitle());
    }

    @Test
    @DisplayName("Should search job postings successfully")
    void testSearchJobPostings() {
        JobPostingSearchQuery query = new JobPostingSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("title");
        query.setSortDir("asc");

        Page<JobPosting> page = new PageImpl<>(
                List.of(testJobPosting), PageRequest.of(0, 20), 1);

        when(jobPostingDataAccess.searchJobPostings(any(JobPostingSearchQuery.class))).thenReturn(page);

        PageResult<JobPostingVo> result = jobPostingService.searchJobPostings(query);

        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        assertEquals(1L, result.getTotalElements());
        verify(jobPostingDataAccess).searchJobPostings(any(JobPostingSearchQuery.class));
    }

    @Test
    @DisplayName("Should scrape and analyze jobs successfully")
    void testScrapeAndAnalyzeJobs() {
        String url = "https://example.com/careers";
        CompanyWebsite website = new CompanyWebsite(url);
        website.setCompany(testCompany);
        testCompany.setWebsites(List.of(website));

        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));
        when(jobCrawler.crawl(url)).thenReturn("<html>job content</html>");

        AiJobPostingVo aiJob = AiJobPostingVo.builder()
                .title("Software Engineer")
                .url("https://example.com/job")
                .build();
        when(aiServiceFeignClient.analyzeJobPostings(anyString(), anyString()))
                .thenReturn(List.of(aiJob));
        when(jobPostingDataAccess.findByCompanyId(companyId)).thenReturn(List.of());
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenAnswer(invocation -> {
            JobPosting jp = invocation.getArgument(0);
            jp.setId(UUID.randomUUID());
            return jp;
        });

        List<JobPostingVo> result = jobPostingService.scrapeAndAnalyzeJobs(companyId.toString());

        assertFalse(result.isEmpty());
        verify(jobCrawler).crawl(url);
        verify(aiServiceFeignClient).analyzeJobPostings(anyString(), anyString());
        verify(companyDataAccess).save(testCompany);
    }

    @Test
    @DisplayName("Should return empty list when company has no websites")
    void testScrapeAndAnalyzeJobs_NoWebsites() {
        testCompany.setWebsites(List.of());

        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));

        List<JobPostingVo> result = jobPostingService.scrapeAndAnalyzeJobs(companyId.toString());

        assertTrue(result.isEmpty());
        verify(companyDataAccess).findById(companyId);
        verifyNoInteractions(jobCrawler);
    }

    @Test
    @DisplayName("Should handle crawl failure gracefully")
    void testScrapeAndAnalyzeJobs_CrawlFailure() {
        String url = "https://example.com/careers";
        CompanyWebsite website = new CompanyWebsite(url);
        website.setCompany(testCompany);
        testCompany.setWebsites(List.of(website));

        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));
        when(jobCrawler.crawl(url)).thenThrow(new RuntimeException("Crawl failed"));
        when(jobPostingDataAccess.findByCompanyId(companyId)).thenReturn(List.of());

        List<JobPostingVo> result = jobPostingService.scrapeAndAnalyzeJobs(companyId.toString());

        assertTrue(result.isEmpty());
        verify(jobCrawler).crawl(url);
    }

    @Test
    @DisplayName("Should scrape and analyze all companies")
    void testScrapeAndAnalyzeAllCompanies() {
        Company company1 = new Company();
        company1.setId(UUID.randomUUID());
        company1.setName("Company 1");
        company1.setLastScrapedAt(LocalDate.now().minusDays(1));

        Company company2 = new Company();
        company2.setId(UUID.randomUUID());
        company2.setName("Company 2");
        company2.setLastScrapedAt(LocalDate.now().minusDays(2));

        when(companyDataAccess.findAllPaged(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(company1, company2)));

        jobPostingService.scrapeAndAnalyzeAllCompanies();

        verify(companyDataAccess, times(2)).findById(any(UUID.class));
    }

    @Test
    @DisplayName("Should skip companies already scraped today")
    void testScrapeAndAnalyzeAllCompanies_SkipToday() {
        Company company = new Company();
        company.setId(UUID.randomUUID());
        company.setName("Already Scraped");
        company.setLastScrapedAt(LocalDate.now());

        when(companyDataAccess.findAllPaged(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(company)));

        jobPostingService.scrapeAndAnalyzeAllCompanies();

        verify(companyDataAccess, never()).findById(any(UUID.class));
    }

    @Test
    @DisplayName("Should deduplicate duplicate analyzed jobs within same scrape batch via title index")
    void testScrapeAndAnalyzeJobs_DeduplicatesWithinSameBatchViaIndex() {
        String url = "https://indexed.example/jobs";
        CompanyWebsite website = new CompanyWebsite(url);
        website.setCompany(testCompany);
        testCompany.setWebsites(List.of(website));

        when(companyDataAccess.findById(companyId)).thenReturn(Optional.of(testCompany));
        when(jobCrawler.crawl(url)).thenReturn("<html>Backend Engineer jobs</html>");

        AiJobPostingVo duplicate1 = AiJobPostingVo.builder()
                .title("Backend Engineer")
                .salaryRange("100k-120k")
                .description("First parsed copy")
                .build();
        AiJobPostingVo duplicate2 = AiJobPostingVo.builder()
                .title("backend engineer")
                .salaryRange("100k-120k")
                .description("Updated parsed copy in same batch")
                .build();
        when(aiServiceFeignClient.analyzeJobPostings(anyString(), anyString()))
                .thenReturn(List.of(duplicate1, duplicate2));
        when(jobPostingDataAccess.findByCompanyId(companyId)).thenReturn(List.of());
        when(jobPostingDataAccess.save(any(JobPosting.class))).thenAnswer(inv -> {
            JobPosting entity = inv.getArgument(0);
            if (entity.getId() == null) {
                entity.setId(UUID.randomUUID());
            }
            return entity;
        });
        when(jobPostingMapper.toVo(any(JobPosting.class))).thenAnswer(inv -> {
            JobPosting entity = inv.getArgument(0);
            JobPostingVo vo = new JobPostingVo();
            vo.setId(entity.getId().toString());
            vo.setTitle(entity.getTitle());
            vo.setDescription(entity.getDescription());
            return vo;
        });

        List<JobPostingVo> result = jobPostingService.scrapeAndAnalyzeJobs(companyId.toString());

        assertEquals(2, result.size());
        ArgumentCaptor<JobPosting> savedCaptor = ArgumentCaptor.forClass(JobPosting.class);
        verify(jobPostingDataAccess, times(2)).save(savedCaptor.capture());
        List<JobPosting> savedEntities = savedCaptor.getAllValues();
        assertEquals(savedEntities.get(0).getId(), savedEntities.get(1).getId());
        assertEquals("Updated parsed copy in same batch", savedEntities.get(1).getDescription());
    }
}
