package com.cloume.maps.flexibleKanban.workflow.routing;

import static org.junit.jupiter.api.Assertions.*;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import org.junit.jupiter.api.Test;

class WorkflowSchemaTest {
    private JSONObject schema() {
        return JSON.parseObject(
                """
                {"type":"object","properties":{"quantity":{"type":"integer","minimum":1,"maximum":100},
                "tags":{"type":"array","minItems":1,"maxItems":2,"items":{"type":"string","minLength":1,"maxLength":2,"enum":["😀","ok"]}}},
                "required":["quantity"],"additionalProperties":false}
                """);
    }

    @Test
    void validatesTypesBoundsRequiredAdditionalPropertiesAndNestedItems() {
        assertTrue(
                WorkflowSchema.accepts(schema(), JSON.parse("{\"quantity\":7,\"tags\":[\"😀\"]}")));
        for (String value :
                new String[] {
                    "{}",
                    "{\"quantity\":\"7\"}",
                    "{\"quantity\":0}",
                    "{\"quantity\":101}",
                    "{\"quantity\":1.1}",
                    "{\"quantity\":1,\"extra\":true}",
                    "{\"quantity\":1,\"tags\":[]}",
                    "{\"quantity\":1,\"tags\":[\"bad\"]}"
                }) assertFalse(WorkflowSchema.accepts(schema(), JSON.parse(value)), value);
    }

    @Test
    void rejectsUnsupportedOrMalformedDefinitions() {
        for (String value :
                new String[] {
                    "null",
                    "true",
                    "{}",
                    "{\"type\":\"object\",\"$ref\":\"https://example.com/schema\"}",
                    "{\"type\":\"object\",\"properties\":{\"x\":{\"type\":\"string\",\"pattern\":\".*\"}}}",
                    "{\"type\":\"object\",\"additionalProperties\":{}}",
                    "{\"type\":\"object\",\"required\":[1]}"
                })
            assertThrows(
                    IllegalArgumentException.class,
                    () -> WorkflowSchema.schema(JSON.parse(value)),
                    value);
        JSONObject nested = new JSONObject();
        nested.put("type", "object");
        for (int i = 0; i < 14; i++) {
            JSONObject parent = JSON.parseObject("{\"type\":\"object\",\"properties\":{}}");
            parent.getJSONObject("properties").put("child", nested);
            nested = parent;
        }
        JSONObject deep = nested;
        assertThrows(IllegalArgumentException.class, () -> WorkflowSchema.schema(deep));
    }

    @Test
    void legacyObjectsAndCompleteOutputContracts() {
        assertTrue(WorkflowSchema.accepts(null, new JSONObject()));
        assertFalse(WorkflowSchema.accepts(null, JSON.parse("[]")));
        WorkflowSchema.contract(JSON.parseObject("{\"outputs\":{\"done\":\"widget\"}}"));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        WorkflowSchema.contract(
                                JSON.parseObject(
                                        "{\"outputs\":{\"done\":\"widget\"},\"outputSchemas\":{}}")));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        WorkflowSchema.contract(
                                JSON.parseObject("{\"workflowRevision\":\"latest\"}")));
    }

    @Test
    void numericEnumUsesNumericEquality() {
        JSONObject s =
                JSON.parseObject(
                        "{\"type\":\"object\",\"properties\":{\"n\":{\"type\":\"number\",\"enum\":[1.0]}}}");
        assertTrue(WorkflowSchema.accepts(s, JSON.parse("{\"n\":1}")));
        assertFalse(WorkflowSchema.accepts(s, JSON.parse("{\"n\":2}")));
    }
}
