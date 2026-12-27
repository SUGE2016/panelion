import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { parseWidgetMeta } from '@/utils/parseWidgetMeta'

const metadata = {
  format: 'custom-element',
  runtime: 'vue3',
  tag: 'demo-widget',
  name: 'Demo',
  version: 'v1.0.0',
  emits: [{ name: 'ready' }],
  listens: [{ name: 'refresh' }],
}

describe('parseWidgetMeta', () => {
  it('accepts the exact bundled dashboard without evaluating it', () => {
    const source = readFileSync('../examples/dashboard.js', 'utf8')
    expect(parseWidgetMeta(source)).toMatchObject({
      tag: 'hqit-demo-dashboard',
      name: '通用生产看板',
      runtime: 'vue2',
    })
  })

  it('读取标准产物前导 JSON', () => {
    const head = JSON.stringify(metadata)
    const source = `${head.slice(0, -1)},install:function(){return {}}}`

    expect(parseWidgetMeta(source)).toEqual(metadata)
  })

  it('兼容 install 前后的空白', () => {
    const head = JSON.stringify(metadata)
    const source = `${head.slice(0, -1)},  install : function(){return {}}}`

    expect(parseWidgetMeta(source).tag).toBe('demo-widget')
  })

  it('拒绝非 JSON 元数据且不执行其中代码', () => {
    const testWindow = window as Window & { __widgetMetaExecuted?: boolean }
    testWindow.__widgetMetaExecuted = false
    const source = `({format:'custom-element',runtime:'vue3',tag:'x-demo',name:(window.__widgetMetaExecuted=true,'Demo'),install:function(){}})`

    expect(() => parseWidgetMeta(source)).toThrow('元件元数据不是有效 JSON')
    expect(testWindow.__widgetMetaExecuted).toBe(false)
  })

  it('拒绝缺少必要字段的元数据', () => {
    expect(() =>
      parseWidgetMeta('{"format":"custom-element","name":"Demo",install:function(){}}')
    ).toThrow('元件未声明 format / name / tag / runtime')
  })
})
