package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IJobPostingDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IUserJobLinkDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.UpdateUserJobLinkRequest;
import com.example.BackendArchitectureLab.Entity.JobPosting;
import com.example.BackendArchitectureLab.Entity.UserJobLink;
import com.example.BackendArchitectureLab.Feign.UserServiceFeignClient;
import com.example.BackendArchitectureLab.Mapper.UserJobLinkMapper;
import com.example.BackendArchitectureLab.Service.IUserJobLinkService;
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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserJobLinkCacheContractTest {
    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    @Import(UserJobLinkService.class)
    static class CacheConfiguration {
    }

    @Test
    void actualCacheProxyEvictsPersistedRelationshipsWithoutInputRelationshipIds() {
        UUID linkId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        JobPosting job = new JobPosting();
        job.setId(jobId);
        UserJobLink link = new UserJobLink();
        link.setId(linkId);
        link.setUserId(userId);
        link.setJobPosting(job);
        IUserJobLinkDataAccess dataAccess = mock(IUserJobLinkDataAccess.class);
        when(dataAccess.findById(linkId)).thenReturn(Optional.of(link));
        when(dataAccess.save(any(UserJobLink.class))).thenReturn(link);

        new ApplicationContextRunner().withUserConfiguration(CacheConfiguration.class)
                .withBean(IUserJobLinkDataAccess.class, () -> dataAccess)
                .withBean(IJobPostingDataAccess.class, () -> mock(IJobPostingDataAccess.class))
                .withBean(UserJobLinkMapper.class, () -> Mappers.getMapper(UserJobLinkMapper.class))
                .withBean(CacheManager.class, () -> new ConcurrentMapCacheManager("userJobLinks"))
                .withBean(UserServiceFeignClient.class, () -> mock(UserServiceFeignClient.class))
                .withBean(TransactionExecutor.class, () -> mock(TransactionExecutor.class))
                .withBean(CacheExecutor.class, () -> mock(CacheExecutor.class))
                .run(context -> {
                    Cache cache = context.getBean(CacheManager.class).getCache("userJobLinks");
                    assertThat(cache).isNotNull();
                    List<Object> affectedKeys = List.of(linkId, linkId.toString(), "byuser:" + userId,
                            "byjob:" + jobId, "currentuser:" + userId);
                    affectedKeys.forEach(key -> cache.put(key, "舊資料"));
                    cache.put("byuser:unrelated", "無關資料");
                    UpdateUserJobLinkRequest request = new UpdateUserJobLinkRequest();
                    request.setUserNotes("新備註");
                    context.getBean(IUserJobLinkService.class).updateUserJobLink(linkId.toString(), request);
                    affectedKeys.forEach(key -> assertThat(cache.get(key)).isNull());
                    assertThat(cache.get("byuser:unrelated", String.class)).isEqualTo("無關資料");
                    assertThat(link.getUserNotes()).isEqualTo("新備註");
                });
    }
}
