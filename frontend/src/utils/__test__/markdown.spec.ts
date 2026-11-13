import { describe, expect, it } from 'vitest'

import { renderMarkdown } from '../markdown'

describe('utils/markdown', () => {
  it('空文本返回空串', () => {
    expect(renderMarkdown('')).toBe('')
  })

  it('渲染粗体、列表与行内代码', () => {
    const html = renderMarkdown('**注意**\n\n- 第一项\n- 第二项\n\n用 `pnpm dev` 启动')

    expect(html).toContain('<strong>注意</strong>')
    expect(html).toContain('<li>第一项</li>')
    expect(html).toContain('<li>第二项</li>')
    expect(html).toContain('<code>pnpm dev</code>')
  })

  it('单个换行渲染为换行标签（聊天场景）', () => {
    expect(renderMarkdown('第一行\n第二行')).toContain('<br>')
  })

  it('渲染代码块与表格', () => {
    const html = renderMarkdown('```bash\nmvn test\n```\n\n| 服务 | 端口 |\n| -- | -- |\n| 前端 | 5173 |')

    expect(html).toContain('<pre>')
    expect(html).toContain('mvn test')
    expect(html).toContain('<table>')
    expect(html).toContain('<th>服务</th>')
  })

  it('裸链接自动识别并统一新窗口打开', () => {
    const html = renderMarkdown('访问 https://example.com/docs 查看')

    expect(html).toContain('href="https://example.com/docs"')
    expect(html).toContain('target="_blank"')
    expect(html).toContain('rel="noopener noreferrer"')
  })

  it('显式链接也带上 target 与 rel', () => {
    const html = renderMarkdown('[文档](https://example.com)')

    expect(html).toContain('href="https://example.com"')
    expect(html).toContain('target="_blank"')
  })

  it('原始 HTML 只作为转义文本出现，不产生可执行元素或属性', () => {
    const html = renderMarkdown('<img src=x onerror="alert(1)">正文<script>alert(2)</script>')
    const container = document.createElement('div')
    container.innerHTML = html

    expect(container.querySelector('script')).toBeNull()
    expect(container.querySelector('img')).toBeNull()
    expect(container.querySelector('[onerror]')).toBeNull()
    expect(html).toContain('&lt;img')
    expect(container.textContent).toContain('正文')
  })

  it('javascript: 协议链接不会变成可点击链接', () => {
    const html = renderMarkdown('[点我](javascript:alert(1))')
    const container = document.createElement('div')
    container.innerHTML = html

    expect(container.querySelector('a')).toBeNull()
    expect(html).not.toMatch(/href="javascript:/)
  })

  it('转义后保留普通文本内容', () => {
    expect(renderMarkdown('退款政策 <b>不应该生效</b>')).toContain('退款政策')
  })
})
