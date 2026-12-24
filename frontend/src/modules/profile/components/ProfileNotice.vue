<script setup lang="ts">
import AppIcon from '@/shared/components/AppIcon.vue';
defineProps<{ error?: string; loading?: boolean }>();
defineEmits<{ retry: [] }>();
</script>
<template><div v-if="loading" class="pf-notice" role="status"><span class="pf-spinner" />正在加载账户信息…</div><div v-else-if="error" class="pf-notice pf-error" role="alert"><AppIcon name="info" :size="17" /><span>{{ error }}</span><RouterLink v-if="error.includes('登录已过期')" to="/login?reauth=1" class="pf-link">重新登录</RouterLink><button v-else class="pf-link" type="button" @click="$emit('retry')">重试</button></div></template>
