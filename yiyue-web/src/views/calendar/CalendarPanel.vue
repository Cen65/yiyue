<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { calendarApi, type ResourceBooking } from '../../apis/calendar'
import type { Schedule, Catalog } from '../../types'
import { timeLabel } from '../../utils/format'
const props = defineProps<{ catalog: Catalog }>()
function iso(date: Date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}
function offset(day: string, n: number) {
  const date = new Date(day + 'T12:00:00')
  date.setDate(date.getDate() + n)
  return iso(date)
}
const from = ref(iso(new Date())),
  campus = ref(''),
  mode = ref('schedules'),
  page = ref(1),
  total = ref(0),
  busy = ref(false),
  error = ref(''),
  schedules = ref<Schedule[]>([]),
  resources = ref<ResourceBooking[]>([])
const days = computed(() => Array.from({ length: 7 }, (_, i) => offset(from.value, i)))
const cards = computed(() =>
  mode.value === 'schedules'
    ? schedules.value.map((s) => ({
        id: s.id,
        title:
          props.catalog.doctors.find((d) => d.id === s.doctorId)?.name || `医生 #${s.doctorId}`,
        detail: `排班 #${s.id} · ${props.catalog.campuses.find((c) => c.id === s.campusId)?.name || '院区'}`,
        startAt: s.startAt,
        endAt: s.endAt,
        status: s.status === 'STOPPED' ? '已停诊' : '开放',
      }))
    : resources.value.map((r) => ({
        id: r.id,
        title: r.name,
        detail: `${r.kind === 'ROOM' ? '诊室' : '设备'} · 排班 #${r.scheduleId}`,
        startAt: r.startAt,
        endAt: r.endAt,
        status: r.status === 'ACTIVE' ? '占用' : '已释放',
      })),
)
function items(day: string) {
  return cards.value.filter(
    (c) => c.startAt < offset(day, 1) + 'T00:00:00' && c.endAt > day + 'T00:00:00',
  )
}
async function load() {
  if (busy.value || !from.value) return
  busy.value = true
  error.value = ''
  try {
    const query: Record<string, string> = {
      from: from.value,
      to: offset(from.value, 7),
      page: String(page.value),
    }
    if (campus.value) query.campusId = campus.value
    if (mode.value === 'schedules') {
      const data = await calendarApi.schedules(query)
      schedules.value = data.records
      total.value = data.total
    } else {
      const data = await calendarApi.resources(query)
      resources.value = data.records
      total.value = data.total
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '日历读取失败'
  } finally {
    busy.value = false
  }
}
function search() {
  page.value = 1
  void load()
}
function week(delta: number) {
  from.value = offset(from.value, delta * 7)
  search()
}
function changeMode(value: string) {
  mode.value = value
  search()
}
function move(delta: number) {
  page.value += delta
  void load()
}
onMounted(() => void load())
</script>
<template>
  <section class="panel calendar-panel">
    <div class="calendar-actions">
      <button
        :class="{ primary: mode === 'schedules' }"
        :disabled="busy"
        @click="changeMode('schedules')"
      >
        医生排班日历</button
      ><button
        :class="{ primary: mode === 'resources' }"
        :disabled="busy"
        @click="changeMode('resources')"
      >
        资源占用日历
      </button>
    </div>
    <form class="calendar-actions" @submit.prevent="search">
      <label>起始日期（7天）<input v-model="from" type="date" required /></label
      ><label
        >日历院区<select v-model="campus">
          <option value="">全部院区</option>
          <option v-for="c in catalog.campuses" :key="c.id" :value="String(c.id)">
            {{ c.name }}
          </option>
        </select></label
      ><button :disabled="busy">查询日历</button
      ><button type="button" :disabled="busy" @click="week(-1)">前7天</button
      ><button type="button" :disabled="busy" @click="week(1)">后7天</button>
    </form>
    <p class="muted">
      北京时间。仅显示当前分页20条记录，按起始时间排列；资源按整场排班独占，释放记录保留。
    </p>
    <p v-if="error" class="alert error" role="alert">{{ error }}</p>
    <div class="calendar-grid">
      <section v-for="day in days" :key="day" class="calendar-day">
        <h3>{{ day.slice(5) }}</h3>
        <article v-for="card in items(day)" :key="card.id" class="calendar-card">
          <b>{{ card.title }}</b>
          <p>{{ timeLabel(card.startAt) }}—{{ timeLabel(card.endAt) }}</p>
          <p>{{ card.detail }}</p>
          <small>{{ card.status }}</small>
        </article>
        <p v-if="!items(day).length" class="muted">本页无记录</p>
      </section>
    </div>
    <div class="pagination">
      <span>共 {{ total }} 条 · 第 {{ page }} 页</span
      ><button :disabled="busy || page === 1" @click="move(-1)">上一页</button
      ><button :disabled="busy || page * 20 >= total" @click="move(1)">下一页</button>
    </div>
  </section>
</template>
<style scoped>
.calendar-panel {
  padding: 24px;
}
.calendar-actions {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  align-items: end;
  margin-bottom: 20px;
}
.calendar-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  border: 1px solid #e2e8f0;
}
.calendar-day {
  padding: 10px;
  border-right: 1px solid #e2e8f0;
  min-width: 0;
  overflow-wrap: anywhere;
}
.calendar-day h3 {
  font-size: 14px;
}
.calendar-card {
  background: #f4f7fa;
  border-left: 3px solid #317295;
  padding: 10px;
  margin: 12px 0;
  font-size: 12px;
}
.calendar-card p {
  margin: 6px 0;
}
@media (max-width: 1000px) {
  .calendar-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 560px) {
  .calendar-grid {
    grid-template-columns: 1fr;
  }
}
</style>
