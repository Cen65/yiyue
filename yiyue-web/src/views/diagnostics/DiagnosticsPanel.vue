<script setup lang="ts">
import { ref, onMounted, onUnmounted } from 'vue'
import { diagnosticsApi, type Diagnostics } from '../../apis/diagnostics'
const data = ref<Diagnostics | null>(null),
  error = ref(''),
  busy = ref(false)
async function load() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    data.value = await diagnosticsApi.snapshot()
  } catch (e) {
    error.value = e instanceof Error ? e.message : '诊断不可用'
  } finally {
    busy.value = false
  }
}
let timer: ReturnType<typeof setInterval>
onMounted(() => {
  void load()
  timer = setInterval(() => void load(), 10000)
})
onUnmounted(() => clearInterval(timer))
</script>
<template>
  <section class="panel diagnostics-panel">
    <div class="section-heading">
      <h3>运行诊断</h3>
      <button :disabled="busy" @click="load">刷新诊断</button>
    </div>
    <p class="muted">
      每10秒采样。Mapper耗时包含调用与结果组装，不等同数据库纯执行时间；慢调用阈值200ms。计数为进程内累计，重启重置，不展示SQL正文、参数或患者信息。
    </p>
    <p v-if="error" class="alert error" role="alert">{{ error }}</p>
    <template v-if="data"
      ><div class="metrics">
        <div>
          <b>{{ data.poolActive }} / {{ data.poolTotal }}</b
          ><span>连接池活跃 / 总连接</span>
        </div>
        <div>
          <b>{{ data.poolWaiting }}</b
          ><span>等待连接线程</span>
        </div>
        <div>
          <b>{{ data.database.lockWaiters }}</b
          ><span>数据库锁等待会话</span>
        </div>
        <div>
          <b>{{ data.database.idleTransactions }}</b
          ><span>空闲事务</span>
        </div>
        <div>
          <b>{{ data.database.deadlocks }}</b
          ><span>数据库累计死锁</span>
        </div>
      </div>
      <p class="muted">
        采样 {{ data.sampledAt.replace('T', ' ') }} · 数据库其他活跃会话
        {{ data.database.activeConnections }}
      </p>
      <h3>Mapper调用摘要（最多50项，按最大耗时排序）</h3>
      <article v-for="m in data.mapperTimings" :key="m.statementId" class="timing-row">
        <b>{{ m.statementId }}</b>
        <p>调用 {{ m.calls }} · 失败 {{ m.failures }} · 慢调用 {{ m.slowCalls }}</p>
        <small>平均 {{ m.meanMillis.toFixed(2) }}ms · 最大 {{ m.maxMillis.toFixed(2) }}ms</small>
      </article></template
    >
  </section>
</template>
<style scoped>
.diagnostics-panel {
  padding: 24px;
}
.metrics {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 16px;
  margin: 20px 0;
}
.metrics div {
  background: #f4f7fa;
  padding: 16px;
}
.metrics b,
.metrics span {
  display: block;
}
.metrics b {
  font-size: 24px;
}
.metrics span {
  margin-top: 8px;
  font-size: 12px;
}
.timing-row {
  padding: 16px 0;
  border-top: 1px solid #e2e8f0;
  overflow-wrap: anywhere;
}
</style>
