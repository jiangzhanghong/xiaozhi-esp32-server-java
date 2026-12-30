<template>
  <a-card :title="t('dashboard.week')" :bordered="false" class="weekly">
    <a-alert v-if="failed" type="error" :message="t('dashboard.getFailed')" />
    <div v-else class="days">
      <div v-for="day in days" :key="day.date" class="day">
        <strong>{{ day.date.slice(5) }}</strong>
        <div>{{ t('dashboard.messageCount') }} {{ day.messages }}</div>
        <a-progress :percent="100 * day.messages / peak" :show-info="false" size="small" />
        <div>{{ t('dashboard.activeDevices') }} {{ day.activeDevices }}</div>
        <div>Token {{ day.tokens ?? '—' }}</div>
        <div>{{ t('dashboard.latency') }} {{ day.firstTokenMs == null ? '—' : day.firstTokenMs + ' ms' }}</div>
      </div>
    </div>
  </a-card>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { queryWeeklyUsage, type DailyUsage } from '@/services/message'

const { t } = useI18n()
const days = ref<DailyUsage[]>([])
const failed = ref(false)
const peak = computed(() => Math.max(1, ...days.value.map(day => day.messages)))
onMounted(async () => {
  try {
    const res = await queryWeeklyUsage()
    if (res.code === 200) days.value = res.data
    else failed.value = true
  } catch {
    failed.value = true
  }
})
</script>

<style scoped>
.weekly { margin-bottom: 20px; }
.days { display: grid; grid-template-columns: repeat(7, minmax(136px, 1fr)); gap: 20px; overflow-x: auto; }
.day { line-height: 1.9; font-variant-numeric: tabular-nums; }
</style>
