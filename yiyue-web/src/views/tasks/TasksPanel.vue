<script setup lang="ts">
import { ref, reactive, onMounted, onUnmounted } from 'vue'
import { tasksApi, type Task, type Audit } from '../../apis/tasks'
import AuditRecords from './AuditRecords.vue'
const taskId = ref('')
const mode = ref('NOTIFICATION'),
  page = ref(1),
  total = ref(0),
  tasks = ref<Task[]>([]),
  audits = ref<Audit[]>([]),
  busy = ref(false),
  error = ref(''),
  notice = ref('')
const filter = reactive({ action: '', targetId: '', actorId: '' }),
  selected = ref<Task | null>(null),
  history = ref<Audit[]>([]),
  historyPage = ref(1),
  historyTotal = ref(0)
const labels: Record<string, string> = { PENDING: '待处理', PAUSED: '已暂停', DONE: '已完成' }
async function load() {
  if (mode.value === 'AUDIT') {
    const query: Record<string, string> = { page: String(page.value) }
    for (const [key, value] of Object.entries(filter)) if (value) query[key] = value
    const data = await tasksApi.audit(query)
    audits.value = data.records
    total.value = data.total
  } else {
    const data = await tasksApi.list(mode.value, page.value, taskId.value)
    tasks.value = data.records
    total.value = data.total
  }
}
async function run(fn: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    await fn()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '操作失败'
  } finally {
    busy.value = false
  }
}
function changeMode(value: string) {
  taskId.value = ''
  mode.value = value
  page.value = 1
  notice.value = ''
  void run(load)
}
function search() {
  page.value = 1
  void run(load)
}
function move(delta: number) {
  page.value += delta
  void run(load)
}
async function retry(task: Task) {
  if (!window.confirm('确认重置该失败任务的尝试次数并交给后台重试？')) return
  await run(async () => {
    await tasksApi.retry(task.kind, task.id)
    notice.value = '已安排后台重试'
    await load()
  })
}
async function loadHistory() {
  if (!selected.value) return
  const result = await tasksApi.history(selected.value.kind, selected.value.id, historyPage.value)
  history.value = result.records
  historyTotal.value = result.total
}
function open(task: Task) {
  selected.value = task
  historyPage.value = 1
  void run(loadHistory)
}
function moveHistory(delta: number) {
  historyPage.value += delta
  void run(loadHistory)
}
let timer: ReturnType<typeof setInterval>
onMounted(() => {
  void run(load)
  timer = setInterval(() => {
    if (!selected.value) void run(load)
  }, 5000)
})
onUnmounted(() => clearInterval(timer))
</script>
<template>
  <section class="panel task-panel">
    <div class="task-tabs">
      <button
        :class="{ primary: mode === 'NOTIFICATION' }"
        :disabled="busy"
        @click="changeMode('NOTIFICATION')"
      >
        通知任务</button
      ><button
        :class="{ primary: mode === 'REFUND' }"
        :disabled="busy"
        @click="changeMode('REFUND')"
      >
        退款任务</button
      ><button :class="{ primary: mode === 'AUDIT' }" :disabled="busy" @click="changeMode('AUDIT')">
        审计日志
      </button>
    </div>
    <p class="muted">
      仅当前机构。连续失败达到3次后暂停自动尝试，可人工安排重试；成功与人工重试重置本轮失败次数，历史记录保留。后台需保持启用；人工重试只安排任务，不直接执行退款或通知。
    </p>
    <p v-if="error" class="alert error" role="alert">{{ error }}</p>
    <p v-if="notice" class="alert success" role="status">{{ notice }}</p>
    <form v-if="mode === 'AUDIT'" class="audit-filters" @submit.prevent="search">
      <label
        >动作<input
          v-model="filter.action"
          maxlength="80"
          placeholder="如 BOOK 或 TASK_REFUND_FAILED" /></label
      ><label>目标ID<input v-model="filter.targetId" type="number" min="1" /></label
      ><label>账号ID<input v-model="filter.actorId" type="number" min="1" /></label
      ><button :disabled="busy">查询审计</button>
    </form>
    <form v-if="mode !== 'AUDIT'" class="audit-filters" @submit.prevent="search">
      <label>任务ID<input v-model="taskId" type="number" min="1" /></label
      ><button :disabled="busy">查询任务</button>
    </form>
    <AuditRecords v-if="mode === 'AUDIT'" :records="audits" /><template v-else
      ><article v-for="task in tasks" :key="task.id" class="task-row">
        <b>任务 #{{ task.id }} · {{ labels[task.status] }}</b>
        <p>本轮失败 {{ task.attempts }} 次 · {{ task.createdAt.replace('T', ' ') }}</p>
        <p v-if="task.lastError" class="muted">{{ task.lastError }}</p>
        <div class="task-tabs">
          <button :disabled="busy" @click="open(task)">执行记录</button
          ><button
            v-if="task.status !== 'DONE' && task.attempts > 0"
            class="primary"
            :disabled="busy"
            @click="retry(task)"
          >
            安排重试
          </button>
        </div>
      </article>
      <p v-if="!tasks.length">暂无任务。</p></template
    >
    <div class="pagination">
      <span>共 {{ total }} 条 · 第 {{ page }} 页</span
      ><button :disabled="busy || page === 1" @click="move(-1)">上一页</button
      ><button :disabled="busy || page * 20 >= total" @click="move(1)">下一页</button>
    </div>
  </section>
  <div v-if="selected" class="overlay">
    <section class="modal">
      <button class="close" aria-label="关闭执行记录" :disabled="busy" @click="selected = null">
        ×
      </button>
      <h2>任务 #{{ selected.id }} 执行记录</h2>
      <p v-if="error" class="alert error">{{ error }}</p>
      <AuditRecords :records="history" />
      <div class="pagination">
        <span>共 {{ historyTotal }} 条</span
        ><button :disabled="busy || historyPage === 1" @click="moveHistory(-1)">上一页</button
        ><button :disabled="busy || historyPage * 20 >= historyTotal" @click="moveHistory(1)">
          下一页
        </button>
      </div>
    </section>
  </div>
</template>
<style scoped>
.task-panel {
  padding: 24px;
}
.task-tabs {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}
.task-row {
  padding: 18px 0;
  border-top: 1px solid #e2e8f0;
  overflow-wrap: anywhere;
}
.audit-filters {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  align-items: end;
  margin: 20px 0;
}
.audit-filters label {
  flex: 1;
  min-width: 100px;
}
</style>
