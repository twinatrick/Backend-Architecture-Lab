package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IVoiceDiaryCurrentUserService;
import com.example.BackendArchitectureLab.Service.IVoiceDiaryService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class VoiceDiaryCurrentUserService implements IVoiceDiaryCurrentUserService {

    private final SecurityUtil securityUtil;
    private final IVoiceDiaryService voiceDiaryService;

    @Override
    public List<VoiceDiaryVo> findCurrentUserDiaries(String requestedUserId) {
        UUID currentUserId = securityUtil.requireCurrentUserId();
        if (requestedUserId != null && !requestedUserId.isBlank() && !currentUserId.toString().equals(requestedUserId)) {
            throw new IllegalStateException("Access denied - you do not have permission to access another user's diary");
        }
        return voiceDiaryService.findByUserId(currentUserId.toString());
    }
}
