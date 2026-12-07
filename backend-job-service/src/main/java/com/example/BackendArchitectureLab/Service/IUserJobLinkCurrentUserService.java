package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Vo.UserJobLinkVo;

import java.util.List;

public interface IUserJobLinkCurrentUserService {

    UserJobLinkVo addJobToCurrentUser(String jobPostingId);

    void removeJobFromCurrentUser(String jobPostingId);

    List<UserJobLinkVo> getCurrentUserJobLinks();
}
