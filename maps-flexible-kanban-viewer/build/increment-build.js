/**
 * 每次正式构建自增 src/buildNumber.js，页脚展示 v{package.version}.{build}。
 */
const fs = require("fs");
const path = require("path");

const file = path.resolve(__dirname, "../src/buildNumber.js");
let current = 0;
try {
  current = Number(require(file)) || 0;
} catch (error) {
  current = 0;
}
fs.writeFileSync(file, `module.exports = ${current + 1};\n`);
