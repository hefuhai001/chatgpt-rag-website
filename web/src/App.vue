<script setup lang="ts">
import { onMounted } from 'vue'

import AppHeader from '@/components/AppHeader.vue'
import AppSidebar from '@/components/AppSidebar.vue'
import { useDocumentsStore } from '@/stores/documents'

const documents = useDocumentsStore()

onMounted(documents.load)
</script>

<template>
  <div class="flex h-dvh w-full overflow-hidden">
    <AppSidebar />

    <div class="relative flex min-w-0 flex-1 flex-col overflow-hidden bg-slate-50">
      <div
        class="pointer-events-none absolute -left-24 top-8 h-80 w-80 rounded-full bg-primary-400/20 blur-3xl"
      ></div>
      <div
        class="pointer-events-none absolute -right-28 bottom-0 h-96 w-96 rounded-full bg-primary-600/10 blur-3xl"
      ></div>

      <AppHeader />

      <RouterView />
    </div>
  </div>
</template>
