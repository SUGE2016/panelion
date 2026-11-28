package com.cloume.maps.flexibleKanban.workflow;

import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.model.WorkflowRecord;
import com.cloume.maps.flexibleKanban.realtime.LiveFanout;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 先追加账本，再推给在线页面。推送失败不回滚已经写下的记录。
 * 接入和推送共用一把锁，避免补发把更新的结果盖掉。
 */
@Component
public class WorkflowFeed {

    private static final Logger log = LoggerFactory.getLogger(WorkflowFeed.class);

    private final Object lock = new Object();
    private final WorkflowLedger ledger;
    private final LiveFanout fanout;

    public WorkflowFeed(WorkflowLedger ledger, LiveFanout fanout) {
        this.ledger = ledger;
        this.fanout = fanout;
    }

    public WorkflowRecord accept(JSONObject callback) {
        if (callback == null || StringUtils.isEmpty(callback.getString("eventName"))) {
            return null;
        }
        String eventName = callback.getString("eventName");
        String body = envelope(callback);
        synchronized (lock) {
            WorkflowRecord saved = ledger.append(
                    eventName,
                    callback.getString("instanceId"),
                    callback.getString("appId"),
                    body);
            try {
                fanout.broadcast(body);
            } catch (RuntimeException ex) {
                log.warn("live send failed after record {}", saved.getSeq(), ex);
            }
            return saved;
        }
    }

    public SseEmitter open() {
        synchronized (lock) {
            SseEmitter emitter = fanout.join();
            for (WorkflowRecord row : ledger.latest()) {
                fanout.send(emitter, row.getBody());
            }
            return emitter;
        }
    }

    public WorkflowLedger ledger() {
        return ledger;
    }

    static String envelope(JSONObject callback) {
        JSONObject data = new JSONObject(true);
        data.put("timestamp", callback.get("timestamp"));
        data.put("instanceId", callback.get("instanceId"));
        data.put("eventName", callback.getString("eventName"));
        data.put("widgetId", callback.get("widgetId"));
        data.put("data", callback.get("data"));
        data.put("appId", callback.get("appId"));
        return data.toJSONString();
    }
}
