<script setup lang="ts">
import { computed, ref } from 'vue'

import AdminDocumentsPanel from '@/components/admin/AdminDocumentsPanel.vue'
import AdminRolesPanel from '@/components/admin/AdminRolesPanel.vue'
import AdminSuggestedQuestionsPanel from '@/components/admin/AdminSuggestedQuestionsPanel.vue'
import AdminUsersPanel from '@/components/admin/AdminUsersPanel.vue'

const panels = [
  { key: 'documents', label: '知识库文档', icon: 'folder-open', component: AdminDocumentsPanel },
  { key: 'questions', label: '推荐问题', icon: 'help-circle', component: AdminSuggestedQuestionsPanel },
  { key: 'users', label: '用户管理', icon: 'users', component: AdminUsersPanel },
  { key: 'roles', label: '角色管理', icon: 'shield-check', component: AdminRolesPanel },
] as const

const active = ref<string>('documents')

const current = computed(() => panels.find((panel) => panel.key === active.value) ?? panels[0])
</script>

<template>
  <div class="relative z-10 flex-1 overflow-x-hidden overflow-y-auto px-4 py-6 lg:px-10 lg:py-8">
    <div class="mx-auto w-full max-w-5xl space-y-6">
      <nav
        class="flex flex-wrap items-center gap-1 rounded-2xl border border-slate-200 bg-white p-1.5 shadow-sm"
      >
        <button
          v-for="panel in panels"
          :key="panel.key"
          type="button"
          class="flex items-center gap-2 rounded-xl px-4 py-2 text-sm font-medium transition"
          :class="
            active === panel.key
              ? 'bg-primary-500 text-white shadow-sm shadow-primary-500/30'
              : 'text-slate-500 hover:bg-slate-50 hover:text-slate-700'
          "
          @click="active = panel.key"
        >
          <span
            v-icon="panel.icon"
            class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"
          ></span>
          {{ panel.label }}
        </button>
      </nav>

      <component :is="current.component" />
    </div>
  </div>
</template>
