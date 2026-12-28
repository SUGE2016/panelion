"use strict";
const crypto = require("node:crypto");
const deployment = require("./deployment.js");

module.exports = function (RED) {
  const entries = new Map();
  const executions = new Map();
  const sweep = setInterval(() => {
    for (const [id, entry] of executions) if (entry.expires <= Date.now()) executions.delete(id);
  }, 30000);
  sweep.unref();

  RED.httpAdmin.get("/panelion/editor/embed-config", RED.auth.needsPermission("flows.write"), (_req,res) => {
    const origins = RED.settings && RED.settings.panelionCreatorOrigins || [];
    if (!RED.settings || !RED.settings.adminAuth) return res.status(503).json({error:"Enable editor authentication"});
    try { require("./embed-settings.js")(origins); } catch (_) { return res.status(503).json({error:"Invalid Creator origins"}); }
    res.set("Cache-Control","no-store");
    return res.json({origins});
  });
  RED.httpAdmin.get("/panelion/editor/bridge.js", RED.auth.needsPermission("flows.read"), (_req,res) => {
    res.type("application/javascript").send(require("node:fs").readFileSync(require("node:path").join(__dirname,"editor-bridge.js"),"utf8"));
  });

  function Connection(config) {
    RED.nodes.createNode(this, config);
    const parsed = new URL(config.baseUrl);
    if (!["http:", "https:"].includes(parsed.protocol) || parsed.username || parsed.password || parsed.search || parsed.hash) {
      throw new Error("Invalid Panelion service URL");
    }
    this.baseUrl = parsed.toString().replace(/\/$/, "");
  }
  RED.nodes.registerType("panelion-connection", Connection, {
    credentials: { token: { type: "password" }, ingress: { type: "password" } },
  });

  async function boundedJson(response) {
    if (!response.ok) { const error = new Error("Upstream rejected"); error.status = response.status; throw error; }
    let size = 0; const chunks = [];
    for await (const chunk of response.body) {
      size += chunk.length;
      if (size > 262144) throw new Error("Response too large");
      chunks.push(chunk);
    }
    return JSON.parse(Buffer.concat(chunks).toString("utf8"));
  }
  function editorConnection(req) {
    const id = req.body && req.body.connection || req.query.connection;
    const connection = RED.nodes.getNode(id);
    if (!(connection instanceof Connection)) { const error = new Error("Connection unavailable"); error.status = 404; throw error; }
    return connection;
  }
  function editorError(res, error) {
    const status = [400,401,403,404,409,429].includes(error.status) ? error.status : 502;
    return res.status(status).json({error: status === 502 ? "Panelion unavailable" : "Request denied"});
  }
  // Per-request editor identity: never use the execution account to enumerate resources.
  RED.httpAdmin.post("/panelion/editor/login", RED.auth.needsPermission("flows.write"), async (req,res) => {
    res.set("Cache-Control","no-store");
    try {
      const connection=editorConnection(req), body=req.body || {};
      if (typeof body.username!=="string" || !body.username || body.username.length>128 || typeof body.password!=="string" || !body.password || body.password.length>1024)
        return res.status(400).json({error:"Invalid login"});
      const response=await fetch(connection.baseUrl+"/auth/login", {method:"POST",redirect:"error",signal:AbortSignal.timeout(10000),
        headers:{"Content-Type":"application/json"},body:JSON.stringify({username:body.username,password:body.password,purpose:"workflow.targets"})});
      const value=await boundedJson(response);
      if(value.code!==0 || !value.result || value.result.purpose!=="workflow.targets" || !value.result.token) return res.status(401).json({error:"Login failed"});
      return res.json({token:value.result.token,username:body.username});
    } catch(error) { return editorError(res,error); }
  });
  RED.httpAdmin.get("/panelion/editor/targets", RED.auth.needsPermission("flows.write"), async (req,res) => {
    res.set("Cache-Control","no-store");
    try {
      const connection=editorConnection(req), token=req.get("X-Panelion-Editor-Token");
      if(!token || token.length>8192 || /[\r\n]/.test(token)) return res.status(401).json({error:"Editor login required"});
      const query=new URLSearchParams();
      for(const key of ["appId","pageId","revision","cursor","limit"]) {
        const value=req.query[key];
        if(value!==undefined) {
          if(typeof value!=="string" || value.length>256) return res.status(400).json({error:"Invalid query"});
          query.set(key,value);
        }
      }
      const response=await fetch(connection.baseUrl+"/api/v2/workflow/targets?"+query, {redirect:"error",signal:AbortSignal.timeout(10000),headers:{Authorization:"Bearer "+token}});
      return res.json(await boundedJson(response));
    } catch(error) { return editorError(res,error); }
  });

  // A duplicate must never select a winner by deployment order.
  function resolveEntry(handler) {
    const matches = entries.get(handler);
    return matches?.size === 1 ? matches.values().next().value : undefined;
  }

  function Event(config) {
    RED.nodes.createNode(this, config);
    const connection = RED.nodes.getNode(config.connection);
    const handler = config.handlerId || this.z;
    if (!connection || (config.handlerId && !/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/.test(handler))) {
      this.status({ fill: "red", shape: "ring", text: "Missing connection or invalid handler UUID" });
      return;
    }
    if (config.sourceRestricted && [config.sourceApp,config.sourcePage,config.sourceBinding,config.sourceRevision].some(value=>!value)) {
      this.status({fill:"red",shape:"ring",text:"Select a published binding"}); return;
    }
    const matches = entries.get(handler) || new Set();
    const entry = { node: this, connection, restricted:!!config.sourceRestricted, source: {appId:config.sourceApp, pageId:config.sourcePage, bindingId:config.sourceBinding, revision:config.sourceRevision} };
    matches.add(entry);
    entries.set(handler, matches);
    if (matches.size > 1) this.status({fill:"red",shape:"ring",text:"Duplicate handler"});
    this.on("close", () => {
      matches.delete(entry);
      if (!matches.size) entries.delete(handler);
      for (const [id, execution] of executions) if (execution.entry === entry) executions.delete(id);
    });
  }
  RED.nodes.registerType("panelion-event", Event);

  function authorized(entry, req) {
    const secret = entry.connection.credentials.ingress;
    const expected = Buffer.from("Bearer " + (secret || ""));
    const provided = Buffer.from(req.get("Authorization") || "");
    return secret && expected.length === provided.length && crypto.timingSafeEqual(expected, provided);
  }

  RED.httpNode.get("/panelion/execute/status", (req, res) => {
    res.set("Cache-Control","no-store");
    const {handler, executionId} = req.query;
    const entry = resolveEntry(handler);
    if (!entry || !authorized(entry,req)) return res.status(401).json({error:"Unauthorized"});
    const task = executions.get(executionId);
    if (!task || task.entry !== entry || task.handler !== handler || task.expires <= Date.now())
      return res.status(404).json({error:"Execution unavailable"});
    return res.json({accepted:true, handler, executionId, requestId:task.requestId});
  });

  RED.httpNode.get("/panelion/execute/manifest", (req, res) => {
    const entry = resolveEntry(req.query.handler);
    if (!entry) return res.status(404).json({error:"Flow unavailable"});
    if (!authorized(entry,req)) return res.status(401).json({error:"Unauthorized"});
    res.set("Cache-Control","no-store");
    return res.json({handler:req.query.handler,revision:deployment(RED),scope:"runtime-config"});
  });

  RED.httpNode.post("/panelion/execute", async (req, res) => {
    let body = req.body;
    // Custom httpNode routes do not inherit the HTTP In node's JSON parser.
    if (body === undefined) {
      if (!(req.get("Content-Type") || "").toLowerCase().startsWith("application/json")) {
        return res.status(415).json({ error: "JSON required" });
      }
      try {
        const chunks = [];
        let size = 0;
        for await (const chunk of req) {
          size += chunk.length;
          if (size > 131072) return res.status(413).json({ error: "Request too large" });
          chunks.push(chunk);
        }
        body = JSON.parse(Buffer.concat(chunks).toString("utf8"));
      } catch (_) {
        return res.status(400).json({ error: "Invalid JSON" });
      }
    }
    const entry = body && resolveEntry(body.handler);
    if (!entry) return res.status(404).json({ error: "Flow unavailable" });
    if (!authorized(entry,req)) {
      return res.status(401).json({ error: "Unauthorized" });
    }
    if (body.contractVersion !== "2" ||
        ![body.executionId, body.requestId].every(id => typeof id === "string" && id.length > 0 && id.length <= 256) ||
        typeof body.callbackKey !== "string" || !/^[A-Za-z0-9_-]{43}$/.test(body.callbackKey) ||
        !Array.isArray(body.outputs) || body.outputs.length < 1 || body.outputs.length > 64 ||
        !body.outputs.every(output => typeof output === "string" && output.length <= 256) ||
        !body.data || typeof body.data !== "object" || Array.isArray(body.data) ||
        Buffer.byteLength(JSON.stringify(body.data)) > 65536) {
      return res.status(400).json({ error: "Invalid execution" });
    }
    if (entry.restricted && (!body.source || Object.entries(entry.source).some(([key,value]) => !value || body.source[key] !== value))) {
      return res.status(409).json({error:"Published binding changed"});
    }
    if (body.workflowRevision != null && (!/^sha256:[0-9a-f]{64}$/.test(body.workflowRevision) || body.workflowRevision !== deployment(RED))) {
      entry.node.status({fill:"red",shape:"ring",text:"Workflow deployment changed"});
      return res.status(409).json({error:"Workflow deployment changed"});
    }
    const existing = executions.get(body.executionId);
    if (existing) {
      if (existing.entry !== entry || existing.requestId !== body.requestId || existing.handler !== body.handler)
        return res.status(409).json({error:"Execution identity changed"});
      return res.status(202).json({accepted:true});
    }
    if (executions.size >= 10000) return res.status(429).json({ error: "Execution capacity reached" });
    const expires = Date.parse(body.deadline);
    if (!Number.isFinite(expires) || expires <= Date.now() || expires > Date.now() + 3600000) {
      return res.status(400).json({ error: "Invalid deadline" });
    }
    executions.set(body.executionId, { key: body.callbackKey, requestId:body.requestId, entry, handler: body.handler,
      outputs: body.outputs, expires, sequence: 0, completed: false });
    // Secrets remain in the runtime registry, never on msg or in exported flow JSON.
    const context = { executionId: body.executionId, requestId: body.requestId };
    if (body.handler !== entry.node.z) context.handler = body.handler;
    entry.node.send({ payload: body.data, _panelion: context });
    return res.status(202).json({ accepted: true });
  });

  // Retry delivery of the exact same result, never the user's flow.
  async function deliver(id, execution, body) {
    const connection = execution.entry.connection;
    const url = connection.baseUrl + "/api/v2/workflow/executions/" + encodeURIComponent(id) + "/results";
    for (let attempt = 0; attempt < 3; attempt++) {
      const remaining = execution.expires - Date.now();
      if (remaining <= 0 || executions.get(id) !== execution) break;
      let response;
      try {
        response = await fetch(url, {method:"POST",redirect:"error",body,
          signal:AbortSignal.timeout(Math.min(10000,remaining)),
          headers:{"Content-Type":"application/json",Authorization:"Bearer "+connection.credentials.token,
            "X-Panelion-Execution-Key":execution.key}});
      } catch (_) {
        // The service may already have committed this result.
      }
      if (response) {
        await response.body?.cancel();
        if (response.ok) return;
        if (response.status < 500 && response.status !== 429)
          throw new Error("Panelion reply rejected: " + response.status);
      }
      const retryAfter = Number(response?.headers?.get("Retry-After") || 0);
      const delay = Math.max(250 * (attempt + 1), retryAfter * 1000);
      if (attempt === 2 || !Number.isFinite(delay) || Date.now() + delay >= execution.expires) break;
      await new Promise(resolve => setTimeout(resolve,delay));
    }
    throw new Error("Panelion reply unconfirmed");
  }

  function Reply(config) {
    RED.nodes.createNode(this, config);
    const node = this;
    node.on("input", async (msg, send, done) => {
      try {
        const id = msg._panelion && msg._panelion.executionId;
        const execution = executions.get(id);
        if (!execution || execution.entry.node.z !== node.z ||
            execution.handler !== (msg._panelion.handler ?? node.z) || execution.expires <= Date.now() || execution.completed || execution.sending) {
          throw new Error("Execution unavailable");
        }
        if (!execution.outputs.includes(config.output)) throw new Error("Output not authorized");
        if (!msg.payload || typeof msg.payload !== "object" || Array.isArray(msg.payload)) throw new Error("Reply must be a JSON object");
        const json = JSON.stringify(msg.payload);
        if (Buffer.byteLength(json) > 65536) throw new Error("Reply too large");
        const result = { id: crypto.randomUUID(), sequence: ++execution.sequence,
          kind: "COMPLETED", output: config.output, json };
        execution.sending = true;
        try {
          await deliver(id,execution,JSON.stringify(result));
        } finally {
          execution.sending = false;
        }
        execution.completed = true;
        execution.key = null;
        node.status({ fill: "green", shape: "dot", text: "Replied" });
        if (done) done();
      } catch (error) {
        node.status({ fill: "red", shape: "ring", text: "Reply failed" });
        if (done) done(error); else node.error(error.message);
      }
    });
  }
  RED.nodes.registerType("panelion-reply", Reply);
};
