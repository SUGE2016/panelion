package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.WorkflowRecord;
import com.cloume.maps.flexibleKanban.realtime.LiveFanout;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowFeedTest {

    @Test
    void keepsEveryCallbackAndReplaysOnlyTheLatestPerEvent() {
        MemoryLedger ledger = new MemoryLedger();
        MemoryFanout fanout = new MemoryFanout();
        WorkflowFeed feed = new WorkflowFeed(ledger, fanout);

        feed.accept(event("photo", "/images/a.jpg"));
        feed.accept(event("sku", "job-1"));
        feed.accept(event("photo", "/images/b.jpg"));

        assertEquals(3, ledger.list(0, 100).size());
        assertEquals(0, fanout.joined);
        feed.open();
        assertEquals(1, fanout.joined);
        assertEquals(2, fanout.sent.size());
        assertTrue(fanout.sent.get(0).contains("job-1"));
        assertTrue(fanout.sent.get(1).contains("/images/b.jpg"));
        assertEquals(3, fanout.broadcast.size());
    }

    @Test
    void recordStaysWhenLiveSendFails() {
        MemoryLedger ledger = new MemoryLedger();
        MemoryFanout fanout = new MemoryFanout();
        fanout.failBroadcast = true;
        WorkflowFeed feed = new WorkflowFeed(ledger, fanout);

        WorkflowRecord saved = feed.accept(event("photo", "/images/a.jpg"));

        assertEquals(1L, saved.getSeq());
        assertEquals(1, ledger.list(0, 10).size());
    }

    @Test
    void appendFailureDoesNotSend() {
        MemoryLedger ledger = new MemoryLedger();
        ledger.fail = true;
        MemoryFanout fanout = new MemoryFanout();
        WorkflowFeed feed = new WorkflowFeed(ledger, fanout);

        assertThrows(IllegalStateException.class, () -> feed.accept(event("photo", "/images/a.jpg")));
        assertEquals(0, fanout.broadcast.size());
    }

    private static JSONObject event(String name, String value) {
        JSONObject body = new JSONObject();
        body.put("eventName", name);
        body.put("instanceId", "*");
        body.put("appId", "app");
        JSONObject data = new JSONObject();
        data.put("url", value);
        data.put("value", value);
        body.put("data", data);
        return body;
    }

    private static final class MemoryLedger implements WorkflowLedger {
        private final List<WorkflowRecord> rows = new ArrayList<WorkflowRecord>();
        private boolean fail;
        private long seq;

        @Override
        public WorkflowRecord append(String eventName, String instanceId, String appId, String body) {
            if (fail) {
                throw new IllegalStateException("db");
            }
            WorkflowRecord row = new WorkflowRecord();
            row.setSeq(++seq);
            row.setEventName(eventName);
            row.setInstanceId(instanceId);
            row.setAppId(appId);
            row.setBody(body);
            rows.add(row);
            return row;
        }

        @Override
        public List<WorkflowRecord> list(long afterSeq, int limit) {
            List<WorkflowRecord> out = new ArrayList<WorkflowRecord>();
            for (WorkflowRecord row : rows) {
                if (row.getSeq() > afterSeq && out.size() < limit) {
                    out.add(row);
                }
            }
            return out;
        }

        @Override
        public List<WorkflowRecord> latest() {
            Map<String, WorkflowRecord> byName = new LinkedHashMap<String, WorkflowRecord>();
            for (WorkflowRecord row : rows) {
                byName.put(row.getEventName(), row);
            }
            List<WorkflowRecord> out = new ArrayList<WorkflowRecord>(byName.values());
            out.sort((a, b) -> Long.compare(a.getSeq(), b.getSeq()));
            return out;
        }
    }

    private static final class MemoryFanout implements LiveFanout {
        private final List<String> broadcast = new ArrayList<String>();
        private final List<String> sent = new ArrayList<String>();
        private int joined;
        private boolean failBroadcast;

        @Override
        public SseEmitter join() {
            joined++;
            return null;
        }

        @Override
        public void broadcast(String json) {
            if (failBroadcast) {
                throw new IllegalStateException("send");
            }
            broadcast.add(json);
        }

        @Override
        public void send(SseEmitter emitter, String json) {
            sent.add(json);
        }
    }
}
