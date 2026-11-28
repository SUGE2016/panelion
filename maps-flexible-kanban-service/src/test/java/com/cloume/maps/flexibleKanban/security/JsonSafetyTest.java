package com.cloume.maps.flexibleKanban.security;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.parser.ParserConfig;

import org.junit.jupiter.api.Test;

class JsonSafetyTest {
    @Test
    void safeModeIsEnabled() {
        assertTrue(ParserConfig.getGlobalInstance().isSafeMode());
    }

    @Test
    void rejectsClassSelectionInUntrustedJson() {
        assertThrows(
                JSONException.class,
                () ->
                        JSON.parseObject(
                                "{\"@type\":\"java.net.InetSocketAddress\",\"address\":\"127.0.0.1\",\"port\":80}"));
    }

    @Test
    void ordinaryWidgetJsonStillRoundTrips() {
        assertEquals("demo", JSON.parseObject("{\"name\":\"demo\",\"value\":0}").getString("name"));
    }
}
