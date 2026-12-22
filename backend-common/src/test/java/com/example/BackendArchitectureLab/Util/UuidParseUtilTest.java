package com.example.BackendArchitectureLab.Util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidParseUtilTest {

    @Test
    void parseNonBlank_ShouldPreserveNullBlankAndStrictFailureSemantics() {
        UUID sample = UUID.randomUUID();
        assertNull(UuidParseUtil.parseNonBlank(null));
        assertNull(UuidParseUtil.parseNonBlank("   "));
        assertEquals(sample, UuidParseUtil.parseNonBlank(sample.toString()));
        assertThrows(IllegalArgumentException.class, () -> UuidParseUtil.parseNonBlank("not-a-uuid"));
    }

    @Test
    void tryParseNonBlank_ShouldReturnNullOnMalformedUuid() {
        UUID sample = UUID.randomUUID();
        assertNull(UuidParseUtil.tryParseNonBlank(null));
        assertNull(UuidParseUtil.tryParseNonBlank(""));
        assertNull(UuidParseUtil.tryParseNonBlank("invalid-uuid"));
        assertEquals(sample, UuidParseUtil.tryParseNonBlank(sample.toString()));
    }
}
