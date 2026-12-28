package com.example.BackendArchitectureLab.Mapper;

import com.example.BackendArchitectureLab.Dto.Request.CreateBotConfigRequest;
import com.example.BackendArchitectureLab.Entity.BotConfig;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BotConfigMapperTest {
    @Test
    void createMapsOnlyEditableFieldsAndLeavesServerManagedStateUnset() {
        BotConfig entity = Mappers.getMapper(BotConfigMapper.class)
                .toEntity(new CreateBotConfigRequest("LINE", "key", "value", "說明"));
        assertEquals("LINE", entity.getPlatform());
        assertEquals("key", entity.getConfigKey());
        assertEquals("value", entity.getConfigValue());
        assertEquals("說明", entity.getDescription());
        assertNull(entity.getId());
        assertNull(entity.getVersion());
        assertNull(entity.getCreatedTime());
        assertNull(entity.getUpdatedTime());
        assertNull(entity.getCostLimitDaily());
        assertNull(entity.getCostAlertAt());
    }
}
