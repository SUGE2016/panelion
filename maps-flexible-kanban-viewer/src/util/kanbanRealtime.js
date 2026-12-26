import { accessMode } from "./scopedWorkflow";
/**
 * Session realtime: SSE down only. 浏览器不往总线写；结果一律来自 handler 侧 /workflow/callback。
 * Native EventSource cannot send Authorization — use fetch.
 */

function authHeader() {
    return sessionStorage.getItem("token") || "";
}

function realtimeBase() {
    const prefix = (window._config && window._config.baseUrl) || "flexible-kanban";
    return "/" + String(prefix).replace(/^\/+|\/+$/g, "");
}

function parseSseBlock(block, onEvent, onStatus) {
    let eventName = "message";
    const dataLines = [];
    const lines = block.split("\n");
    for (let i = 0; i < lines.length; i++) {
        const line = lines[i];
        if (line.indexOf("event:") === 0) {
            eventName = line.slice(6).trim();
        } else if (line.indexOf("data:") === 0) {
            dataLines.push(line.slice(5).replace(/^\s/, ""));
        }
    }
    if (!dataLines.length) {
        return;
    }
    let payload;
    try {
        payload = JSON.parse(dataLines.join("\n"));
    } catch (e) {
        return;
    }
    if (eventName === "status" || (payload && payload.type === "status")) {
        if (onStatus) {
            onStatus(payload);
        }
        return;
    }
    if (onEvent) {
        onEvent(payload);
    }
}

export function createKanbanRealtime(handlers) {
    const onEvent = handlers && handlers.onEvent;
    const onStatus = handlers && handlers.onStatus;
    const onOpen = handlers && handlers.onOpen;
    const onClose = handlers && handlers.onClose;
    let abort = null;
    let closed = false;
    let retryTimer = null;

    function disconnect() {
        closed = true;
        if (retryTimer) {
            clearTimeout(retryTimer);
            retryTimer = null;
        }
        if (abort) {
            abort.abort();
            abort = null;
        }
        if (onClose) {
            onClose();
        }
    }

    function failed(status, token) {
        if (closed) return;
        if (status === 401 || status === 403) {
            if (authHeader() && token !== authHeader()) {
                connect();
                return;
            }
            disconnect();
            if (handlers && handlers.onAuthFailure) handlers.onAuthFailure(status, token);
            return;
        }
        if (onClose) onClose();
        schedule();
    }

    function connect() {
        closed = false;
        const token = authHeader();
        if (!token) return failed(401, token);
        accessMode().then(function (config) {
            if (!closed && config.mode === "shared") loop();
        }).catch(function (error) {
            failed(error.status, token);
        });
    }

    function loop() {
        if (closed) {
            return;
        }
        const token = authHeader();
        if (!token) return failed(401, token);
        abort = typeof AbortController !== "undefined" ? new AbortController() : null;
        fetch(realtimeBase() + "/realtime/stream", {
            method: "GET",
            headers: {
                Authorization: token,
                Accept: "text/event-stream",
            },
            credentials: "include",
            signal: abort ? abort.signal : undefined,
        })
            .then(function (res) {
                if (!res.ok || !res.body) {
                    return failed(res.status, token);
                }
                if (onOpen) {
                    onOpen();
                }
                return readStream(res.body);
            })
            .catch(function () {
                failed(0, token);
            });
    }

    function readStream(body) {
        const reader = body.getReader();
        const decoder = new TextDecoder();
        let buf = "";
        function pump() {
            return reader.read().then(function (result) {
                if (closed) return;
                if (result.done) {
                    throw new Error("sse ended");
                }
                buf += decoder.decode(result.value, { stream: true });
                let idx;
                while ((idx = buf.indexOf("\n\n")) >= 0) {
                    const block = buf.slice(0, idx);
                    buf = buf.slice(idx + 2);
                    parseSseBlock(block, onEvent, onStatus);
                }
                return pump();
            });
        }
        return pump();
    }

    function schedule() {
        if (closed || retryTimer) {
            return;
        }
        retryTimer = setTimeout(function () {
            retryTimer = null;
            connect();
        }, 5000);
    }


    return {
        connect: connect,
        disconnect: disconnect,
    };
}
