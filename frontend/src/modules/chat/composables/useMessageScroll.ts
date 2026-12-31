import { nextTick, ref, watch, type Ref } from 'vue';
import type { ChatMessage } from './useChatConversations';

export function useMessageScroll(currentId: Ref<string>, messages: Ref<ChatMessage[]>) {
  const messageList = ref<HTMLElement>();
  const followLatest = ref(true);
  const positioning = ref(true);
  let previousTop = 0;
  let anchor: { node:HTMLElement; top:number } | undefined;

  function follow() {
    const el = messageList.value;
    if (!el) return;
    if (!followLatest.value) {
      // Late image/Markdown layout above a prepended page must not displace the old first row.
      if (anchor && el.contains(anchor.node)) {
        el.scrollTop += anchor.node.offsetTop - anchor.top;
        anchor.top = anchor.node.offsetTop;
        previousTop = el.scrollTop;
      }
      return;
    }
    el.scrollTop = el.scrollHeight;
    previousTop = el.scrollTop;
  }
  function scrollToLatest() {
    anchor = undefined;
    followLatest.value = true;
    follow();
  }
  function onMessageScroll() {
    const el = messageList.value;
    if (!el || positioning.value) return;
    if (el.scrollTop !== previousTop) anchor = undefined;
    const remaining = el.scrollHeight - el.clientHeight - el.scrollTop;
    if (el.scrollTop < previousTop && remaining > 1) followLatest.value = false;
    else if (el.scrollTop > previousTop || remaining <= 1) followLatest.value = remaining <= 96;
    previousTop = el.scrollTop;
  }
  watch(currentId, () => { anchor = undefined; positioning.value = followLatest.value = true; }, { flush:'sync' });
  watch(messageList, (el, _, cleanup) => {
    positioning.value = true;
    if (!el) return;
    const align = () => { if (el === messageList.value) follow(); };
    const observer = typeof ResizeObserver === 'undefined' ? undefined : new ResizeObserver(align);
    observer?.observe(el);
    if (el.firstElementChild) observer?.observe(el.firstElementChild);
    el.addEventListener('load', align, true);
    const reveal = () => {
      if (el !== messageList.value) return;
      follow();
      positioning.value = false;
    };
    // The template ref is assigned after patching. Measure before the first visible paint.
    const frame = window.requestAnimationFrame?.(reveal);
    if (frame === undefined) reveal();
    cleanup(() => {
      if (frame !== undefined) window.cancelAnimationFrame(frame);
      observer?.disconnect();
      el.removeEventListener('load', align, true);
    });
  }, { flush:'post' });
  watch(() => [messages.value.length, messages.value.at(-1)?.text, messages.value.at(-1)?.reasoning], follow, { flush:'post' });

  async function prepend(load:()=>Promise<void>) {
    const el=messageList.value;
    if (!el) return;
    followLatest.value=false;
    const node=el.querySelector('article');
    anchor=node ? {node,top:node.offsetTop} : undefined;
    await load();
    await nextTick();
    if (el===messageList.value && anchor?.node===node) follow();
  }
  return { messageList, followLatest, positioning, scrollToLatest, onMessageScroll, prepend };
}
