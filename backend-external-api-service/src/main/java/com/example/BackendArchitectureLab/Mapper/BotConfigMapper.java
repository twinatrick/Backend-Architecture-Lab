package com.example.BackendArchitectureLab.Mapper;

import com.example.BackendArchitectureLab.Vo.BotConfigVo;
import com.example.BackendArchitectureLab.Entity.BotConfig;
import com.example.BackendArchitectureLab.Dto.Request.CreateBotConfigRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface BotConfigMapper {
    BotConfigVo toVo(BotConfig entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdTime", ignore = true)
    @Mapping(target = "updatedTime", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "updatedBy", ignore = true)
    @Mapping(target = "costLimitDaily", ignore = true)
    @Mapping(target = "costAlertAt", ignore = true)
    BotConfig toEntity(CreateBotConfigRequest request);
}
