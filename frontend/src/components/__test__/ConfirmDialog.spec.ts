import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'

import ConfirmDialog from '../ConfirmDialog.vue'

const wrappers: VueWrapper[] = []

function mountDialog(props: Record<string, unknown> = {}) {
  const wrapper = mount(ConfirmDialog, {
    props: { open: true, title: '确定删除？', ...props },
    attachTo: document.body,
    global: { directives: { icon: {} } },
  })
  wrappers.push(wrapper)
  return wrapper
}

function dialog() {
  return document.querySelector('[role="dialog"]')
}

function dialogButtons() {
  return Array.from(document.querySelectorAll('[role="dialog"] button'))
}

function click(element: Element | null | undefined) {
  element?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
}

function pressEscape() {
  document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
}

describe('ConfirmDialog', () => {
  beforeEach(() => {
    document.body.innerHTML = ''
  })

  afterEach(() => {
    for (const wrapper of wrappers.splice(0)) wrapper.unmount()
    document.body.innerHTML = ''
  })

  it('未打开时不渲染对话框', () => {
    mountDialog({ open: false })

    expect(dialog()).toBeNull()
  })

  it('展示标题、描述与默认按钮文案', () => {
    mountDialog({ description: '删除后不可恢复' })

    expect(dialog()?.textContent).toContain('确定删除？')
    expect(dialog()?.textContent).toContain('删除后不可恢复')
    expect(dialogButtons().map((button) => button.textContent?.trim())).toEqual(['取消', '确认'])
  })

  it('支持自定义按钮文案与非危险样式', () => {
    mountDialog({ confirmText: '清空', cancelText: '返回', danger: false })

    expect(dialogButtons().map((button) => button.textContent?.trim())).toEqual(['返回', '清空'])
    expect(dialog()?.innerHTML).toContain('bg-primary-50')
  })

  it('点击确认按钮触发 confirm', async () => {
    const wrapper = mountDialog()

    click(dialogButtons()[1])
    await nextTick()

    expect(wrapper.emitted('confirm')).toHaveLength(1)
    expect(wrapper.emitted('cancel')).toBeUndefined()
  })

  it('点击取消按钮触发 cancel', async () => {
    const wrapper = mountDialog()

    click(dialogButtons()[0])
    await nextTick()

    expect(wrapper.emitted('cancel')).toHaveLength(1)
  })

  it('点击遮罩也会关闭', async () => {
    const wrapper = mountDialog()

    click(dialog()?.firstElementChild)
    await nextTick()

    expect(wrapper.emitted('cancel')).toHaveLength(1)
  })

  it('按 Escape 关闭并阻止默认行为', async () => {
    const wrapper = mountDialog()
    const event = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true })

    document.dispatchEvent(event)
    await nextTick()

    expect(event.defaultPrevented).toBe(true)
    expect(wrapper.emitted('cancel')).toHaveLength(1)
  })

  it('其他按键不关闭对话框', async () => {
    const wrapper = mountDialog()

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await nextTick()

    expect(wrapper.emitted('cancel')).toBeUndefined()
  })

  it('未打开时按 Escape 不触发事件', async () => {
    const wrapper = mountDialog({ open: false })

    pressEscape()
    await nextTick()

    expect(wrapper.emitted('cancel')).toBeUndefined()
  })

  it('处理中禁用关闭操作并显示进度文案', async () => {
    const wrapper = mountDialog({ loading: true })

    expect(dialog()?.textContent).toContain('处理中…')
    expect(dialogButtons()[0]?.hasAttribute('disabled')).toBe(true)
    expect(dialogButtons()[1]?.hasAttribute('disabled')).toBe(true)

    click(dialogButtons()[0])
    click(dialog()?.firstElementChild)
    pressEscape()
    await nextTick()

    expect(wrapper.emitted('cancel')).toBeUndefined()
  })

  it('打开时把焦点放到取消按钮，避免误触删除', async () => {
    const wrapper = mountDialog({ open: false })

    await wrapper.setProps({ open: true })
    await flushPromises()

    expect(document.activeElement).toBe(dialogButtons()[0])
  })

  it('卸载后移除全局键盘监听', async () => {
    const wrapper = mountDialog()
    wrapper.unmount()

    pressEscape()
    await nextTick()

    expect(wrapper.emitted('cancel')).toBeUndefined()
  })
})
