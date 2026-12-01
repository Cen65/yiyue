<script setup lang="ts">
import type { Audit } from '../../apis/tasks'
defineProps<{ records: Audit[] }>()
</script>
<template>
  <div>
    <article v-for="r in records" :key="r.id" class="audit-row">
      <b>{{ r.action }}</b>
      <p>审计 #{{ r.id }} · 账号 #{{ r.actorId }} · 目标 #{{ r.targetId }}</p>
      <small class="muted">{{ r.createdAt.replace('T', ' ') }}</small>
    </article>
    <p v-if="!records.length" class="muted">暂无审计记录。</p>
  </div>
</template>
<style scoped>
.audit-row {
  border-top: 1px solid #e2e8f0;
  padding: 16px 0;
  overflow-wrap: anywhere;
}
</style>
