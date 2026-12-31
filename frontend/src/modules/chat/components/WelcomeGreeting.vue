<script setup lang="ts">
import { formatBusinessTime } from '@/shared/utils/businessTime';
import { computed } from 'vue';
import { storeToRefs } from 'pinia';
import { useUserStore } from '@/modules/auth/stores/user.store';
import { useLocalClock } from '../composables/useLocalClock';
import { greetingForHour } from '../utils/greeting';

const now = useLocalClock();
const { displayName: nickname } = storeToRefs(useUserStore());
const greeting = computed(() => greetingForHour(Number(formatBusinessTime(now.value,'time').slice(0,2))));
</script>
<template>
  <div class="welcome-greeting">
    <h2>{{ greeting }}<template v-if="nickname">，<span :title="nickname">{{ nickname }}</span></template><template v-else>，今天想学习什么？</template></h2>
    <p>每一次探索，都是一次新的成长。</p>
  </div>
</template>
<style scoped>
.welcome-greeting{max-width:100%;text-align:center}.welcome-greeting h2{margin:0;color:var(--text);font-size:var(--font-size-4xl);font-weight:var(--font-weight-semibold);line-height:var(--line-height-tight);letter-spacing:var(--letter-spacing-normal);overflow-wrap:anywhere}.welcome-greeting h2 span{display:inline-block;max-width:min(16ch,65vw);overflow:hidden;text-overflow:ellipsis;vertical-align:bottom;white-space:nowrap}.welcome-greeting p{margin:10px 0 0;color:var(--text-soft);font-size:var(--font-size-md);line-height:var(--line-height-normal);}
</style>
