"use strict";

// Executed in the Node-RED editor origin. No parent credentials or authority are accepted.
(function () {
  if (window.parent === window) return;
  if (window.__panelionEditorBridgeInstalled) return;
  window.__panelionEditorBridgeInstalled = true;
  let config, session, checking = false;
  const valid = (data, keys) => data && typeof data === "object" && !Array.isArray(data) &&
    Object.keys(data).sort().join(",") === keys && data.version === 1 &&
    typeof data.nonce === "string" && /^[0-9a-f]{32}$/.test(data.nonce);
  async function permission() {
    if (checking) return;
    checking = true;
    try {
      config = await $.ajax({url:"panelion/editor/embed-config",dataType:"json",timeout:8000});
      if (session && !config.origins.includes(session.origin)) {
        window.parent.postMessage({type:"panelion:unauthorized",version:1,nonce:session.nonce},session.origin);
        session = null;
      }
    } catch (_) {
      config = null;
      if (session) {
        window.parent.postMessage({type:"panelion:unauthorized",version:1,nonce:session.nonce},session.origin);
        session = null;
      }
    } finally { checking = false; }
  }
  window.addEventListener("message", function (event) {
    if (event.source !== window.parent || !config || !config.origins.includes(event.origin)) return;
    const data = event.data;
    if (data && data.type === "panelion:hello" && valid(data,"nonce,type,version")) {
      session = {origin:event.origin,nonce:data.nonce};
      window.parent.postMessage({type:"panelion:ready",version:1,nonce:data.nonce},event.origin);
    } else if (data && data.type === "panelion:context" && valid(data,"appId,nonce,pageId,type,version") &&
      session && session.origin === event.origin && session.nonce === data.nonce &&
      typeof data.appId === "string" && /^[A-Za-z0-9_-]{1,128}$/.test(data.appId) &&
      typeof data.pageId === "string" && /^[A-Za-z0-9_-]{0,128}$/.test(data.pageId)) {
      // Context is display-only. Resource discovery still requires the editor's own App grants.
      let banner=document.getElementById("panelion-creator-context");
      if (!banner) { banner=document.createElement("div");banner.id="panelion-creator-context";banner.setAttribute("role","status");
        banner.style.cssText="position:fixed;bottom:8px;left:220px;z-index:1000;background:#fff;padding:6px 12px;border:1px solid #ccc;pointer-events:none";document.body.appendChild(banner); }
      banner.textContent="Panelion App: "+data.appId+(data.pageId?" / Page: "+data.pageId:"");
    }
  });
  permission();
  const timer=setInterval(permission,5000);
  window.addEventListener("pagehide",function(){clearInterval(timer);session=null;config=null;});
})();
