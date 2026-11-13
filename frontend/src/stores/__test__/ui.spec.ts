import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

import { useUiStore } from '../ui'

describe('stores/ui', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  it('侧边栏抽屉默认关闭', () => {
    expect(useUiStore().sidebarOpen).toBe(false)
  })

  it('openSidebar 打开抽屉', () => {
    const ui = useUiStore()

    ui.openSidebar()

    expect(ui.sidebarOpen).toBe(true)
  })

  it('closeSidebar 关闭抽屉', () => {
    const ui = useUiStore()
    ui.openSidebar()

    ui.closeSidebar()

    expect(ui.sidebarOpen).toBe(false)
  })
})
