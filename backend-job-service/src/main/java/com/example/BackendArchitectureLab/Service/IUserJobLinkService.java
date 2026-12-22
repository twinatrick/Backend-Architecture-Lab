package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Request.CreateUserJobLinkRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateUserJobLinkRequest;

import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Dto.Query.UserJobLinkSearchQuery;
import com.example.BackendArchitectureLab.Vo.UserJobLinkVo;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

public interface IUserJobLinkService {

    UserJobLinkVo createUserJobLink(CreateUserJobLinkRequest request);

    PageResult<UserJobLinkVo> searchUserJobLinks(UserJobLinkSearchQuery query);

    Flux<ServerSentEvent<List<UserJobLinkVo>>> streamUserJobLinksChunked(int chunkSize);

    UserJobLinkVo getUserJobLinkById(String id);

    BatchResultVo<UserJobLinkVo> getUserJobLinksByIds(List<UUID> ids);

    void deleteUserJobLink(String id);

    List<UserJobLinkVo> getUserJobLinksByUserId(String userId);

    List<UserJobLinkVo> getUserJobLinksByJobPostingId(String jobPostingId);

    UserJobLinkVo updateUserJobLink(String id, UpdateUserJobLinkRequest request);

    UserJobLinkVo addJobToCurrentUser(String currentUserId, String jobPostingId);

    void removeJobFromCurrentUser(String currentUserId, String jobPostingId);

    List<UserJobLinkVo> getCurrentUserJobLinks(String currentUserId);
}
