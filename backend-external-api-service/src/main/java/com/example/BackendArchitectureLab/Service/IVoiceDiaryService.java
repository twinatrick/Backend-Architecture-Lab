package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;

public interface IVoiceDiaryService {

    PageResult<VoiceDiaryVo> searchByUserId(String userId, VoiceDiarySearchQuery query);

    Flux<ServerSentEvent<List<VoiceDiaryVo>>> streamByUserIdChunked(String userId, int chunkSize);
}
