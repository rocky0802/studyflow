import { nextTick, onUnmounted, ref, watch, type Ref } from 'vue';
import { hasModalOverlay } from '@/shared/directives/overlay';

/** Keyboard navigation for the notification bell popover. */
export function useNotificationDialog(open: Ref<boolean>, close: () => void) {
  const panel = ref<HTMLElement | null>(null);
  let previous: HTMLElement | null = null;
  const selector = 'button:not(:disabled), a[href], input:not(:disabled), select:not(:disabled), [tabindex="0"]';
  function onKey(event: KeyboardEvent) {
    if (!open.value || hasModalOverlay() || event.defaultPrevented) return;
    if (event.key === 'Escape') { event.preventDefault(); event.stopPropagation(); close(); }
    if (event.key !== 'Tab') return;
    const nodes = Array.from(panel.value?.querySelectorAll<HTMLElement>(selector) || []).filter(el => el.getClientRects().length);
    const first = nodes[0]; const last = nodes.at(-1);
    if (!first || !last) { event.preventDefault(); panel.value?.focus(); return; }
    if (event.shiftKey && (document.activeElement === first || !panel.value?.contains(document.activeElement))) { event.preventDefault(); last.focus(); }
    else if (!event.shiftKey && (document.activeElement === last || !panel.value?.contains(document.activeElement))) { event.preventDefault(); first.focus(); }
  }
  watch(open, async value => {
    if (value) {
      previous = document.activeElement instanceof HTMLElement ? document.activeElement : null;
      document.addEventListener('keydown', onKey, true);
      await nextTick();
      if (open.value) (panel.value?.querySelector<HTMLElement>(selector) || panel.value)?.focus();
    } else {
      document.removeEventListener('keydown', onKey, true);
      if (previous?.isConnected) previous.focus();
    }
  });
  onUnmounted(() => document.removeEventListener('keydown', onKey, true));
  return panel;
}
