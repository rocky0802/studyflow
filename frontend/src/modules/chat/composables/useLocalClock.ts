import { onMounted, onUnmounted, ref } from 'vue';

export function useLocalClock() {
  const now = ref(new Date());
  let timer: number | undefined;
  const update = () => { now.value = new Date(); };
  onMounted(() => {
    update();
    timer = window.setInterval(update, 30_000);
    document.addEventListener('visibilitychange', update);
  });
  onUnmounted(() => {
    window.clearInterval(timer);
    document.removeEventListener('visibilitychange', update);
  });
  return now;
}
