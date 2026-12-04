package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IUserJobLinkCurrentUserService;
import com.example.BackendArchitectureLab.Service.IUserJobLinkService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.UserJobLinkVo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserJobLinkCurrentUserService implements IUserJobLinkCurrentUserService {

    private final SecurityUtil securityUtil;
    private final IUserJobLinkService userJobLinkService;

    @Override
    public UserJobLinkVo addJobToCurrentUser(String jobPostingId) {
        UUID currentUserId = securityUtil.requireCurrentUserId();
        log.info("User {} binding job {}", currentUserId, jobPostingId);
        return userJobLinkService.addJobToCurrentUser(currentUserId.toString(), jobPostingId);
    }

    @Override
    public void removeJobFromCurrentUser(String jobPostingId) {
        UUID currentUserId = securityUtil.requireCurrentUserId();
        log.info("User {} unbinding job {}", currentUserId, jobPostingId);
        userJobLinkService.removeJobFromCurrentUser(currentUserId.toString(), jobPostingId);
    }

    @Override
    public List<UserJobLinkVo> getCurrentUserJobLinks() {
        UUID currentUserId = securityUtil.requireCurrentUserId();
        return userJobLinkService.getCurrentUserJobLinks(currentUserId.toString());
    }
}
