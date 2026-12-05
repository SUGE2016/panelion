"use strict";

// Use in settings.js as httpAdminMiddleware. Keep Node-RED adminAuth enabled separately.
module.exports = function embedSettings(origins) {
  if (!Array.isArray(origins) || origins.length > 16) throw new Error("Explicit Creator origins required");
  const allowed = origins.map(value => {
    const url = new URL(value);
    const local = ["localhost","127.0.0.1","[::1]"].includes(url.hostname);
    if (value !== url.origin || !(url.protocol === "https:" || local && url.protocol === "http:")) throw new Error("Invalid Creator origin");
    return url.origin;
  });
  return function (_req,res,next) {
    const policy = "frame-ancestors " + (allowed.length ? allowed.join(" ") : "'none'");
    const existing = res.getHeader("Content-Security-Policy");
    res.setHeader("Content-Security-Policy", existing ? [].concat(existing, policy) : policy);
    res.setHeader("Cache-Control","no-store");
    next();
  };
};
