// PostCSS 配置
// 统一 rem 转换逻辑：设计基准 1920px，1rem = 100px

const plugins = process.env.VITEST
  ? {}
  : {
      tailwindcss: {},
      autoprefixer: {},
      // px 转 rem 插件配置
      'postcss-pxtorem': {
        // 根元素字体大小，对应 1920px 下的 100px
        rootValue: 16,
        // 转换精度，保留 6 位小数
        unitPrecision: 6,
        // 需要转换的属性，* 表示所有属性
        propList: ['*'],
        // 选择器黑名单，这些选择器中的 px 不会被转换
        selectorBlackList: [],
        // 是否替换而不是添加备用属性
        replace: true,
        // 是否允许在媒体查询中转换 px
        mediaQuery: false,
        // 小于等于 1px 的值不转换
        minPixelValue: 2,
        // 排除的文件（可选，Element Plus 的样式让它自己用 rem）
        exclude: /node_modules/i,
      },
    }

export default {
  plugins,
}
