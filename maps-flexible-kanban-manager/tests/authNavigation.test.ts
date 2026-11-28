import { describe, expect, it } from 'vitest'
import {
  buildLoginHash,
  buildSsoReturnUrl,
  cleanLoginQuery,
  getPostLoginLocation,
  isSafeInternalRoute,
} from '@/utils/authNavigation'

describe('auth navigation', () => {
  it('只接受站内重定向地址', () => {
    expect(isSafeInternalRoute('/widgets?embed=1')).toBe(true)
    expect(isSafeInternalRoute('//evil.example/path')).toBe(false)
    expect(isSafeInternalRoute('https://evil.example/path')).toBe(false)
  })

  it('登录后恢复原页面及 embed 参数', () => {
    expect(getPostLoginLocation({ redirect: '/groups?embed=1' }, '/widgets')).toBe('/groups?embed=1')
    expect(getPostLoginLocation({ embed: '1', lang: 'en' }, '/widgets')).toEqual({
      path: '/widgets',
      query: { embed: '1', lang: 'en' },
    })
  })

  it('401 跳登录时保存原始 hash', () => {
    expect(buildLoginHash('#/widgets?embed=1&lang=zh')).toBe(
      '#/login?redirect=%2Fwidgets%3Fembed%3D1%26lang%3Dzh&embed=1&lang=zh'
    )
  })

  it('SSO 回跳保留登录上下文并移除旧回调凭据', () => {
    const result = buildSsoReturnUrl(
      'https://demo.example/manager/#/login?embed=1&redirect=%2Fwidgets%3Fembed%3D1&sso_token=old'
    )
    expect(result).toContain('#/login?')
    expect(result).toContain('embed=1')
    expect(result).toContain('redirect=%2Fwidgets%3Fembed%3D1')
    expect(result).not.toContain('sso_token')
  })

  it('清理 SSO 回调参数时保留嵌入上下文', () => {
    expect(cleanLoginQuery({ sso_token: 'secret', user_id: '1', embed: '1', redirect: '/widgets?embed=1' })).toEqual({
      embed: '1',
      redirect: '/widgets?embed=1',
    })
  })
})
