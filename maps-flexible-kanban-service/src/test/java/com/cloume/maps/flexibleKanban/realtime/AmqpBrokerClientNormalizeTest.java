package com.cloume.maps.flexibleKanban.realtime;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmqpBrokerClientNormalizeTest {

    @Test
    void wrapsLegacyNoticeAsEventEnvelope() {
        String raw = "{\"type\":\"notice\",\"count\":3,\"message\":{\"messageType\":0}}";
        JSONObject env = JSON.parseObject(AmqpBrokerClient.normalize(raw));
        assertEquals("notice", env.getString("eventName"));
        assertEquals("*", env.getString("instanceId"));
        JSONObject data = env.getJSONObject("data");
        assertEquals(3, data.getIntValue("count"));
        assertEquals("notice", data.getString("type"));
    }

    @Test
    void leavesAlreadyNormalizedEnvelopeAlone() {
        String raw = "{\"eventName\":\"sku\",\"instanceId\":\"*\",\"data\":{\"value\":\"A\"}}";
        assertEquals(raw, AmqpBrokerClient.normalize(raw));
    }

    @Test
    void leavesNonNoticeTypeAlone() {
        String raw = "{\"type\":\"refresh\",\"widgetId\":\"x\"}";
        assertEquals(raw, AmqpBrokerClient.normalize(raw));
    }

    @Test
    void leavesNonJsonAlone() {
        assertEquals("not-json", AmqpBrokerClient.normalize("not-json"));
        assertFalse(AmqpBrokerClient.normalize("{\"eventName\":\"notice\"}").contains("\"type\""));
        assertTrue(AmqpBrokerClient.normalize("{\"type\":\"notice\"}").contains("\"eventName\":\"notice\""));
    }
}
