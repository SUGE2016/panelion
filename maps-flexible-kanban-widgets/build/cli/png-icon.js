const fs = require("fs");
const zlib = require("zlib");

function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(zlib.crc32(body) >>> 0);
  return Buffer.concat([len, body, crc]);
}

function canvasToPng(pixels, width, height) {
  const raw = Buffer.alloc((1 + width * 3) * height);
  for (let y = 0; y < height; y += 1) {
    const row = y * (1 + width * 3);
    raw[row] = 0;
    for (let x = 0; x < width; x += 1) {
      const i = row + 1 + x * 3;
      const [r, g, b] = pixels[y][x];
      raw[i] = r;
      raw[i + 1] = g;
      raw[i + 2] = b;
    }
  }
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 2;
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk("IHDR", ihdr),
    chunk("IDAT", zlib.deflateSync(raw)),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

function solidPng(width, height, r, g, b) {
  const pixels = [];
  for (let y = 0; y < height; y += 1) {
    const row = [];
    for (let x = 0; x < width; x += 1) row.push([r, g, b]);
    pixels.push(row);
  }
  return canvasToPng(pixels, width, height);
}

function writeSolidIcon(file, r, g, b) {
  fs.writeFileSync(file, solidPng(74, 74, r, g, b));
}

const TONES = {
  B: [52, 120, 198],
  default: [71, 85, 105],
};

function makeCanvas(width, height, rgb) {
  const pixels = [];
  for (let y = 0; y < height; y += 1) {
    const row = [];
    for (let x = 0; x < width; x += 1) row.push(rgb.slice());
    pixels.push(row);
  }
  const ink = [255, 255, 255];
  const set = (x, y, color) => {
    if (x < 0 || y < 0 || x >= width || y >= height) return;
    pixels[y][x] = (color || ink).slice();
  };
  const fillRect = (x, y, w, h, color) => {
    for (let yy = y; yy < y + h; yy += 1) {
      for (let xx = x; xx < x + w; xx += 1) set(xx, yy, color);
    }
  };
  const strokeRect = (x, y, w, h, t, color) => {
    fillRect(x, y, w, t, color);
    fillRect(x, y + h - t, w, t, color);
    fillRect(x, y, t, h, color);
    fillRect(x + w - t, y, t, h, color);
  };
  const fillCircle = (cx, cy, r, color) => {
    const r2 = r * r;
    for (let yy = -r; yy <= r; yy += 1) {
      for (let xx = -r; xx <= r; xx += 1) {
        if (xx * xx + yy * yy <= r2) set(cx + xx, cy + yy, color);
      }
    }
  };
  const strokeCircle = (cx, cy, r, t, color) => {
    const outer = r * r;
    const inner = (r - t) * (r - t);
    for (let yy = -r; yy <= r; yy += 1) {
      for (let xx = -r; xx <= r; xx += 1) {
        const d = xx * xx + yy * yy;
        if (d <= outer && d >= inner) set(cx + xx, cy + yy, color);
      }
    }
  };
  return { width, height, pixels, set, fillRect, strokeRect, fillCircle, strokeCircle };
}

function paintGlyph(ctx, glyph) {
  const { fillRect, strokeRect, fillCircle, strokeCircle } = ctx;
  switch (glyph) {
    case "card":
      strokeRect(16, 18, 42, 38, 3);
      fillRect(16, 18, 42, 10);
      fillRect(22, 36, 18, 3);
      fillRect(22, 44, 12, 3);
      break;
    case "table":
      strokeRect(16, 18, 42, 38, 3);
      fillRect(16, 28, 42, 3);
      fillRect(29, 18, 3, 38);
      fillRect(42, 18, 3, 38);
      break;
    case "menu":
      fillRect(18, 22, 38, 6);
      fillRect(18, 34, 38, 6);
      fillRect(18, 46, 28, 6);
      break;
    case "select":
      strokeRect(16, 26, 42, 22, 3);
      fillRect(48, 34, 0, 0);
      fillRect(34, 34, 10, 3);
      fillRect(36, 37, 6, 3);
      fillRect(38, 40, 2, 3);
      break;
    case "iframe":
      strokeRect(14, 16, 46, 42, 3);
      fillRect(14, 16, 46, 10);
      fillRect(18, 20, 4, 3);
      fillRect(24, 20, 4, 3);
      strokeRect(20, 32, 34, 20, 2);
      break;
    case "datetime":
    case "clock":
      strokeCircle(37, 37, 20, 3);
      fillRect(36, 24, 3, 14);
      fillRect(36, 36, 12, 3);
      break;
    case "switch":
      fillRect(16, 30, 42, 16);
      fillCircle(48, 38, 10);
      fillCircle(48, 38, 6, [52, 120, 198]);
      break;
    case "kpi":
      strokeRect(14, 22, 20, 30, 3);
      strokeRect(40, 16, 20, 36, 3);
      fillRect(18, 40, 12, 8);
      fillRect(44, 28, 12, 18);
      break;
    case "chart":
    case "bar":
      fillRect(16, 42, 10, 16);
      fillRect(32, 28, 10, 30);
      fillRect(48, 20, 10, 38);
      break;
    case "line":
      fillRect(16, 48, 42, 3);
      fillRect(16, 36, 10, 3);
      fillRect(26, 28, 10, 3);
      fillRect(36, 34, 10, 3);
      fillRect(46, 20, 10, 3);
      break;
    case "pie":
      fillCircle(37, 37, 18);
      for (let a = 0; a < 20; a += 1) {
        fillRect(36 + a, 37 - a, 2, 2, [52, 120, 198]);
      }
      break;
    case "list":
      fillRect(16, 20, 6, 6);
      fillRect(26, 21, 32, 4);
      fillRect(16, 34, 6, 6);
      fillRect(26, 35, 32, 4);
      fillRect(16, 48, 6, 6);
      fillRect(26, 49, 24, 4);
      break;
    case "hub":
      fillCircle(37, 22, 6);
      fillCircle(22, 48, 6);
      fillCircle(52, 48, 6);
      fillRect(30, 28, 3, 16);
      fillRect(40, 28, 3, 16);
      fillRect(26, 46, 22, 3);
      break;
    case "search":
      strokeCircle(32, 32, 12, 3);
      fillRect(42, 44, 12, 4);
      break;
    case "heatmap":
      fillRect(16, 16, 18, 18);
      fillRect(40, 16, 18, 18);
      fillRect(16, 40, 18, 18);
      fillRect(40, 40, 18, 18);
      break;
    case "button":
      fillRect(14, 28, 46, 18);
      fillRect(22, 34, 20, 6);
      break;
    case "scan":
      fillRect(16, 16, 14, 3);
      fillRect(16, 16, 3, 14);
      fillRect(44, 16, 14, 3);
      fillRect(55, 16, 3, 14);
      fillRect(16, 55, 14, 3);
      fillRect(16, 44, 3, 14);
      fillRect(44, 55, 14, 3);
      fillRect(55, 44, 3, 14);
      fillRect(32, 32, 10, 10);
      break;
    case "light":
      fillCircle(37, 30, 12);
      fillRect(31, 44, 12, 6);
      fillRect(33, 52, 8, 4);
      break;
    case "feed":
      strokeRect(18, 16, 38, 16, 2);
      strokeRect(18, 36, 38, 16, 2);
      fillRect(22, 20, 18, 3);
      fillRect(22, 40, 22, 3);
      break;
    case "title":
      fillRect(14, 22, 46, 8);
      fillRect(14, 38, 30, 4);
      fillRect(14, 48, 22, 4);
      break;
    case "filter":
      fillRect(16, 18, 42, 6);
      fillRect(22, 28, 30, 6);
      fillRect(30, 38, 14, 6);
      fillRect(34, 48, 6, 10);
      break;
    case "image":
      strokeRect(16, 20, 42, 34, 3);
      fillCircle(28, 32, 5);
      fillRect(20, 44, 10, 6);
      fillRect(28, 38, 16, 12);
      break;
    case "gauge":
      strokeCircle(37, 42, 20, 3);
      fillRect(16, 42, 42, 16, TONES.default);
      fillRect(36, 28, 3, 14);
      break;
    default:
      strokeRect(18, 18, 38, 38, 4);
      fillRect(28, 28, 18, 18);
  }
}

function glyphPng(tone, glyph, size) {
  const rgb = TONES[tone] || TONES.default;
  const ctx = makeCanvas(size, size, rgb);
  paintGlyph(ctx, glyph);
  return canvasToPng(ctx.pixels, size, size);
}

function writeGlyphIcon(file, tone, glyph) {
  fs.writeFileSync(file, glyphPng(tone || "default", glyph || "default", 74));
}

module.exports = { solidPng, writeSolidIcon, glyphPng, writeGlyphIcon, TONES };
