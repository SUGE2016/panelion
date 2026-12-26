"use strict";
const crypto = require("node:crypto");

// Conservative runtime-wide digest: includes config nodes, links and subflows.
// Never includes credentials, display layout or the event's selected App snapshot.
module.exports = function deployment(RED) {
  const rows = [];
  RED.nodes.eachNode(node => {
    const row = { ...node };
    for (const key of ["x", "y", "w", "h", "info", "credentials"]) delete row[key];
    if (row.type === "panelion-event") {
      if (row.handlerId === "") delete row.handlerId; // Re-saving a legacy Event adds the editor default.
      for (const key of Object.keys(row)) if (key.startsWith("source")) delete row[key];
    }
    rows.push(row);
  });
  const canonical = value => {
    if (Array.isArray(value)) return value.map(canonical);
    if (value && typeof value === "object") return Object.fromEntries(Object.keys(value).sort().map(k => [k, canonical(value[k])]));
    return value;
  };
  rows.sort((a, b) => String(a.id).localeCompare(String(b.id), "en"));
  return "sha256:" + crypto.createHash("sha256").update(JSON.stringify(canonical(rows))).digest("hex");
};
