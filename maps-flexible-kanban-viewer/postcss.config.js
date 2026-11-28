module.exports = {
  plugins: {
    // 自动补全浏览器前缀
    autoprefixer: {
      overrideBrowserslist: [
        "Android 4.1",
        "iOS 7.1",
        "Chrome > 31",
        "ff > 31",
        "ie >= 8"
        //'last 2 versions', // 所有主流浏览器最近2个版本
      ],
      grid: true
    },
    // 引用自适应
    "postcss-pxtorem": {
      rootValue: 192, // 换算的基数
      // 布局走 rem；字号保持 CSS 像素，避免缩到亚像素后发糊
      propList: ["*", "!font-size"]
    },
  }
};
