import DOMPurify from 'dompurify'
import MarkdownIt from 'markdown-it'

/**
 * 消息内容 Markdown 渲染
 * - html: false 不解析原始 HTML，避免模型输出中的 HTML 注入
 * - linkify: true 自动识别裸链接
 * - breaks: true 单个换行即换行（贴近聊天场景）
 */
const md = new MarkdownIt({
  html: false,
  linkify: true,
  breaks: true,
  typographer: false,
})

const defaultLinkOpen = md.renderer.rules.link_open

// 外链统一新窗口打开
md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
  tokens[idx]?.attrSet('target', '_blank')
  tokens[idx]?.attrSet('rel', 'noopener noreferrer')
  return defaultLinkOpen
    ? defaultLinkOpen(tokens, idx, options, env, self)
    : self.renderToken(tokens, idx, options)
}

/** 把 Markdown 文本转成可安全用于 v-html 的字符串 */
export function renderMarkdown(text: string): string {
  if (!text) return ''
  return DOMPurify.sanitize(md.render(text), { ADD_ATTR: ['target'] })
}
