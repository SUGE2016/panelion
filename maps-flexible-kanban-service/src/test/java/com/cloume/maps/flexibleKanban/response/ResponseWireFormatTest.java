package com.cloume.maps.flexibleKanban.response;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** Wire-format examples confirmed against commons-java 0.1.2.RELEASE. */
class ResponseWireFormatTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private void matches(String json, Object response) throws Exception {
        assertEquals(mapper.readTree(json), mapper.readTree(mapper.writeValueAsString(response)));
    }
    @Test void successfulResponsePreservesEnvelope() throws Exception {
        matches("{\"code\":0,\"message\":\"OK\",\"result\":\"hello\"}", RestResponse.good("hello"));
    }
    @Test void errorResponsePreservesNullResult() throws Exception {
        matches("{\"code\":-403,\"message\":\"denied\",\"result\":null}", RestResponse.bad(-403, "denied"));
    }
    @Test void pageCountPreservesTotalBeyondCurrentPageSize() throws Exception {
        matches("{\"code\":0,\"message\":\"OK\",\"result\":[\"a\",\"b\"],\"count\":25,\"next\":null}", PagingRestResponse.good(Arrays.asList("a", "b"), 25));
    }
    @Test void pagingFailurePreservesZeroCount() throws Exception {
        matches("{\"code\":-400,\"message\":\"query failed\",\"result\":null,\"count\":0,\"next\":null}", PagingRestResponse.result(-400, "query failed", null));
    }
}
