import type { Directive } from 'vue';

type Close = () => void;
type Entry = { element: HTMLElement; panel: HTMLElement; close: Close; restore: HTMLElement | null };
const stack: Entry[] = [];
const entries = new WeakMap<HTMLElement, { entry: Entry; cleanup: Close }>();
const focusableSelector = 'a[href],button,input,select,textarea,summary,[tabindex],[contenteditable=true]';
const tabbable = (el: HTMLElement) => [...el.querySelectorAll<HTMLElement>(focusableSelector)]
  .filter(node => node.tabIndex >= 0 && !node.matches(':disabled') && !node.closest('[inert]') && node.getClientRects().length);
const top = () => stack.at(-1);
function focus(entry: Entry) { (entry.panel.querySelector<HTMLElement>('[autofocus]') || tabbable(entry.panel)[0] || entry.panel).focus(); }
function nativeModal() { return document.querySelector('dialog:modal'); }
export function hasModalOverlay() { return !!(top() || nativeModal()); }

function keydown(event: KeyboardEvent) {
  const active = top();
  if (!active || nativeModal() || event.defaultPrevented) return;
  if (event.key === 'Escape') { event.preventDefault(); event.stopImmediatePropagation(); active.close(); }
  if (event.key !== 'Tab') return;
  const items = tabbable(active.panel), first = items[0], last = items.at(-1);
  if (!first || !active.panel.contains(document.activeElement) || (event.shiftKey ? document.activeElement === first : document.activeElement === last)) {
    event.preventDefault(); (event.shiftKey ? last || active.panel : first || active.panel).focus();
  }
}
function focusin(event: FocusEvent) {
  const active = top();
  if (active && !nativeModal() && !active.panel.contains(event.target as Node)) focus(active);
}

// Existing backdrop components keep their styling and own their save/discard policy.
export const overlay: Directive<HTMLElement, Close> = {
  mounted(element, binding) {
    const panel = element.querySelector<HTMLElement>('[aria-modal=true]') ?? element.firstElementChild as HTMLElement | null;
    if (!panel) return;
    if (!panel.hasAttribute('tabindex')) panel.tabIndex = -1;
    const entry: Entry = { element, panel, close: binding.value, restore: document.activeElement instanceof HTMLElement ? document.activeElement : null };
    let pointerStartedOutside = false;
    const onDown = (event: PointerEvent) => { pointerStartedOutside = event.target === element; };
    const onClick = (event: MouseEvent) => { if (top() === entry && !nativeModal() && event.target === element && (pointerStartedOutside || event.detail === 0)) entry.close(); };
    element.addEventListener('pointerdown', onDown);
    element.addEventListener('click', onClick);
    entries.set(element, { entry, cleanup: () => {
      element.removeEventListener('pointerdown', onDown);
      element.removeEventListener('click', onClick);
      const wasTop = top() === entry;
      stack.splice(stack.indexOf(entry), 1);
      if (!stack.length) {
        document.removeEventListener('keydown', keydown);
        document.removeEventListener('focusin', focusin);
        document.documentElement.classList.remove('has-overlay');
      }
      queueMicrotask(() => {
        const next = top();
        if (!wasTop || nativeModal()) return;
        if (entry.restore?.isConnected && (!next || next.panel.contains(entry.restore))) entry.restore.focus();
        else if (next) focus(next);
      });
    } });
    if (!stack.length) {
      document.addEventListener('keydown', keydown);
      document.addEventListener('focusin', focusin);
      document.documentElement.classList.add('has-overlay');
    }
    stack.push(entry);
    queueMicrotask(() => { if (top() === entry && !nativeModal()) focus(entry); });
  },
  updated(element, binding) { const item = entries.get(element); if (item) item.entry.close = binding.value; },
  beforeUnmount(element) { entries.get(element)?.cleanup(); entries.delete(element); },
};

function outside(dialog: HTMLElement, event: MouseEvent) {
  const rect = dialog.getBoundingClientRect();
  return event.target === dialog && (event.clientX < rect.left || event.clientX >= rect.right || event.clientY < rect.top || event.clientY >= rect.bottom);
}
const nativeHandlers = new WeakMap<HTMLDialogElement, { close: Close; cleanup: Close }>();
export const dialogOverlay: Directive<HTMLDialogElement, Close | undefined> = {
  mounted(dialog, binding) {
    const close = () => nativeHandlers.get(dialog)?.close();
    let pointerStartedOutside = false;
    const down = (event: PointerEvent) => { pointerStartedOutside = outside(dialog, event); };
    const click = (event: MouseEvent) => { if (pointerStartedOutside && outside(dialog, event)) close(); };
    const cancel = (event: Event) => { event.preventDefault(); close(); };
    dialog.addEventListener('pointerdown', down);
    dialog.addEventListener('click', click);
    dialog.addEventListener('cancel', cancel);
    nativeHandlers.set(dialog, { close: binding.value ?? (() => dialog.close()), cleanup: () => {
      dialog.removeEventListener('pointerdown', down);
      dialog.removeEventListener('click', click);
      dialog.removeEventListener('cancel', cancel);
    } });
  },
  updated(dialog, binding) { const item = nativeHandlers.get(dialog); if (item) item.close = binding.value ?? (() => dialog.close()); },
  beforeUnmount(dialog) { nativeHandlers.get(dialog)?.cleanup(); nativeHandlers.delete(dialog); },
};
