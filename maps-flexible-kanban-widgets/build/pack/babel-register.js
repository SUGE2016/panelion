// mocha 用：让 packages/**/tests 里的 ESM 测试和被测源码在 Node 下直接跑。
require("@babel/register")({
  babelrc: false,
  configFile: false,
  ignore: [/node_modules/],
  presets: [[require.resolve("@babel/preset-env"), { targets: { node: "current" } }]],
});
