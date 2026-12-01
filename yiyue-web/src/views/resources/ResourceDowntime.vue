<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { resourcesApi, type Downtime } from '../../apis/resources'
const props = defineProps<{ resourceId: number }>()
const rows = ref<Downtime[]>([]),
  page = ref(1),
  total = ref(0),
  start = ref(''),
  end = ref(''),
  reason = ref(''),
  error = ref(''),
  busy = ref(false)

async function load() {
  const d = await resourcesApi.downtime(props.resourceId, page.value)
  rows.value = d.records
  total.value = d.total
}
async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await action()
    await load()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '操作失败'
  } finally {
    busy.value = false
  }
}
async function save() {
  await run(async () => {
    // 复用统一API与CSRF封装，时间按机构北京时间传输。
    await resourcesApi.addDowntime(props.resourceId, {
      startAt: start.value + ':00',
      endAt: end.value + ':00',
      reason: reason.value,
    })
    reason.value = ''
  })
}
async function cancel(id: number) {
  if (!confirm('确认取消不可用时段？取消后允许重新排班。')) return
  await run(async () => {
    await resourcesApi.cancelDowntime(props.resourceId, id)
  })
}
async function move(delta: number) {
  page.value += delta
  await run(async () => {})
}
onMounted(() => void run(async () => {}))
</script>
<template>
  <section class="downtime-panel">
    <h3>不可用时段</h3>
    <p>北京时间；已有排班须先停诊，相邻区间允许。取消记录保留。</p>
    <p v-if="error" role="alert">{{ error }}</p>
    <form @submit.prevent="save">
      <label>不可用开始<input v-model="start" type="datetime-local" required /></label
      ><label>不可用结束<input v-model="end" type="datetime-local" required /></label
      ><label>不可用原因<input v-model="reason" required maxlength="200" /></label
      ><button :disabled="busy">登记不可用时段</button>
    </form>
    <article v-for="r in rows" :key="r.id">
      <p>{{ r.startAt.replace('T', ' ') }} — {{ r.endAt.replace('T', ' ') }}</p>
      <p>{{ r.reason }} · {{ r.status === 'ACTIVE' ? '不可用' : '已取消' }}</p>
      <button v-if="r.status === 'ACTIVE'" :disabled="busy" @click="cancel(r.id)">
        取消不可用时段
      </button>
    </article>
    <div>
      <span>共{{ total }}条 · 第{{ page }}页</span
      ><button :disabled="busy || page === 1" @click="move(-1)">上一页</button
      ><button :disabled="busy || page * 20 >= total" @click="move(1)">下一页</button>
    </div>
  </section>
</template>
<style scoped>
.downtime-panel {
  padding: 16px;
  border: 1px solid #d8e1eb;
  margin: 12px 0;
  overflow-wrap: anywhere;
}
form {
  display: grid;
  gap: 12px;
}
article {
  border-top: 1px solid #d8e1eb;
  padding: 12px 0;
}
input {
  max-width: 100%;
  min-width: 0;
}
label {
  display: grid;
  gap: 6px;
}
</style>
