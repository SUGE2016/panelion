package com.cloume.maps.flexibleKanban.security;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.parser.ParserConfig;

import org.junit.jupiter.api.Test;

class JsonParserSecurityTest {
    @Test
    void parsesWorkflowDataWithoutEnablingAutoType() {
        assertFalse(ParserConfig.getGlobalInstance().isAutoTypeSupport());
        var data = JSON.parseObject("{\"input\":{\"quantity\":3},\"outputs\":[\"done\"]}");
        assertEquals(3, data.getJSONObject("input").getIntValue("quantity"));
        assertEquals("done", data.getJSONArray("outputs").getString(0));
    }

    @Test
    void rejectsInvalidTypeNamesEvenWithExplicitAutoTypeSupport() {
        var config = new ParserConfig();
        config.setAutoTypeSupport(true);
        for (String type : new String[] {"java.net.URL:invalid", "java.lang.String!invalid"}) {
            assertThrows(JSONException.class, () -> config.checkAutoType(type, null, 0));
        }
    }
}
