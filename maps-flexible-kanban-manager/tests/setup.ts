import { afterEach } from 'vitest'

afterEach(() => {
  if (typeof sessionStorage?.clear === 'function') sessionStorage.clear()
  if (typeof localStorage?.clear === 'function') localStorage.clear()
})
