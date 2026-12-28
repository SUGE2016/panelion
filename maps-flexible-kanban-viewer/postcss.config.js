module.exports = {
  plugins: {
    // CSS 和 JS 使用同一份 .browserslistrc。
    autoprefixer: {},
    // 引用自适应
    "postcss-pxtorem": {
      rootValue: 192, // 换算的基数
      // 布局走 rem；字号保持 CSS 像素，避免缩到亚像素后发糊
      propList: ["*", "!font-size"]
    },
  }
};
