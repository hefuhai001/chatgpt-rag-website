import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'

import MarkdownMessage from '../MarkdownMessage.vue'

describe('MarkdownMessage', () => {
  it('渲染粗体、列表与行内代码', () => {
    const wrapper = mount(MarkdownMessage, {
      props: { text: '**注意**：\n\n- 第一项\n- 第二项\n\n使用 `pnpm dev` 启动' },
    })

    expect(wrapper.find('strong').text()).toBe('注意')
    expect(wrapper.findAll('li')).toHaveLength(2)
    expect(wrapper.find('code').text()).toBe('pnpm dev')
  })

  it('渲染代码块与表格', () => {
    const wrapper = mount(MarkdownMessage, {
      props: { text: '```bash\nmvn test\n```\n\n| 服务 | 端口 |\n| -- | -- |\n| 后端 | 8080 |' },
    })

    expect(wrapper.find('pre code').text()).toContain('mvn test')
    expect(wrapper.findAll('th')).toHaveLength(2)
    expect(wrapper.findAll('td')).toHaveLength(2)
  })

  it('外链在新窗口打开', () => {
    const wrapper = mount(MarkdownMessage, { props: { text: '[文档](https://example.com)' } })
    const link = wrapper.find('a')

    expect(link.attributes('href')).toBe('https://example.com')
    expect(link.attributes('target')).toBe('_blank')
    expect(link.attributes('rel')).toBe('noopener noreferrer')
  })

  it('过滤原始 HTML 与脚本', () => {
    const wrapper = mount(MarkdownMessage, {
      props: { text: '<img src=x onerror="alert(1)">正文<script>alert(2)</script>' },
    })

    expect(wrapper.find('script').exists()).toBe(false)
    expect(wrapper.find('img').exists()).toBe(false)
    expect(wrapper.text()).toContain('正文')
  })

  it('用户气泡使用浅色样式类', () => {
    const wrapper = mount(MarkdownMessage, { props: { text: '你好', tone: 'user' } })
    expect(wrapper.classes()).toContain('md-body-user')
  })
})
