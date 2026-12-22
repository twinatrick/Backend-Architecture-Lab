package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Crawler.Impl.CompositeJobCrawler;
import com.example.BackendArchitectureLab.DataAccess.ICompanyDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IJobPostingDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.UpdateJobPostingRequest;
import com.example.BackendArchitectureLab.Entity.Company;
import com.example.BackendArchitectureLab.Entity.JobPosting;
import com.example.BackendArchitectureLab.Feign.ExternalApiServiceFeignClient;
import com.example.BackendArchitectureLab.Mapper.JobPostingMapper;
import com.example.BackendArchitectureLab.Service.IJobPostingService;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JobPostingCacheContractTest {
    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    @Import(JobPostingService.class)
    static class CacheConfiguration {
    }

    @Test
    void actualCacheProxyEvictsCurrentAndPreviousCompanyViews() {
        UUID jobId = UUID.randomUUID();
        Company previousCompany = new Company();
        previousCompany.setId(UUID.randomUUID());
        Company nextCompany = new Company();
        nextCompany.setId(UUID.randomUUID());
        JobPosting job = new JobPosting();
        job.setId(jobId);
        job.setCompany(previousCompany);
        IJobPostingDataAccess jobs = mock(IJobPostingDataAccess.class);
        ICompanyDataAccess companies = mock(ICompanyDataAccess.class);
        when(jobs.findById(jobId)).thenReturn(Optional.of(job));
        when(jobs.save(any(JobPosting.class))).thenReturn(job);
        when(companies.findById(nextCompany.getId())).thenReturn(Optional.of(nextCompany));
        CacheManager manager = new ConcurrentMapCacheManager("jobPostings");

        new ApplicationContextRunner().withUserConfiguration(CacheConfiguration.class)
                .withBean(IJobPostingDataAccess.class, () -> jobs)
                .withBean(ICompanyDataAccess.class, () -> companies)
                .withBean(JobPostingMapper.class, () -> Mappers.getMapper(JobPostingMapper.class))
                .withBean(CompositeJobCrawler.class, () -> mock(CompositeJobCrawler.class))
                .withBean(ExternalApiServiceFeignClient.class, () -> mock(ExternalApiServiceFeignClient.class))
                .withBean(CacheManager.class, () -> manager)
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean(TransactionExecutor.class, () -> mock(TransactionExecutor.class))
                .withBean(CacheExecutor.class, () -> new CacheExecutor(manager))
                .run(context -> {
                    Cache cache = manager.getCache("jobPostings");
                    assertThat(cache).isNotNull();
                    IJobPostingService service = context.getBean(IJobPostingService.class);
                    String previousKey = "bycompany:" + previousCompany.getId();
                    String nextKey = "bycompany:" + nextCompany.getId();
                    List<Object> affected = List.of(jobId, jobId.toString(), previousKey);
                    affected.forEach(key -> cache.put(key, "舊資料"));
                    cache.put("bycompany:unrelated", "無關資料");
                    service.updateJobPosting(jobId.toString(), new UpdateJobPostingRequest());
                    affected.forEach(key -> assertThat(cache.get(key)).isNull());

                    affected.forEach(key -> cache.put(key, "舊資料"));
                    cache.put(nextKey, "舊資料");
                    UpdateJobPostingRequest request = new UpdateJobPostingRequest();
                    request.setCompanyId(nextCompany.getId());
                    service.updateJobPosting(jobId.toString(), request);
                    affected.forEach(key -> assertThat(cache.get(key)).isNull());
                    assertThat(cache.get(nextKey)).isNull();
                    assertThat(cache.get("bycompany:unrelated", String.class)).isEqualTo("無關資料");
                    assertThat(job.getCompany()).isSameAs(nextCompany);
                });
    }
}
