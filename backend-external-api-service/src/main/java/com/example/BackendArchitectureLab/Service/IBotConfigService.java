package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Vo.BotConfigVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Dto.Query.BotConfigSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateBotConfigRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateBotConfigRequest;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

public interface IBotConfigService {
    PageResult<BotConfigVo> searchBotConfigs(BotConfigSearchQuery query);
    Flux<ServerSentEvent<List<BotConfigVo>>> streamBotConfigsChunked(int chunkSize);
    BotConfigVo findById(UUID id);
    BatchResultVo<BotConfigVo> getConfigsByIds(List<UUID> ids);
    BotConfigVo create(CreateBotConfigRequest request);
    BotConfigVo update(UUID id, UpdateBotConfigRequest request);
    void delete(UUID id);
}
