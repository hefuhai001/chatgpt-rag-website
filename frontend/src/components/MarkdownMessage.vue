<script setup lang="ts">
import { computed } from 'vue'

import { renderMarkdown } from '@/utils/markdown'

const props = withDefaults(
  defineProps<{
    text?: string
    /** user 气泡为深色底，需要浅色文字样式 */
    tone?: 'bot' | 'user'
    /** 正在流式输出时在文本末尾显示光标 */
    streaming?: boolean
  }>(),
  { text: '', tone: 'bot', streaming: false },
)

const html = computed(() => renderMarkdown(props.text))
</script>

<template>
  <div
    class="md-body"
    :class="[
      tone === 'user' ? 'md-body-user' : 'md-body-bot',
      streaming ? 'md-body-streaming' : '',
    ]"
    v-html="html"
  ></div>
</template>
