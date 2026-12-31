<script setup lang="ts">
type IconName =
  | 'image' | 'camera' | 'zoom-in' | 'zoom-out' | 'maximize' | 'rotate-left' | 'rotate-right' | 'crop' | 'undo' | 'redo' | 'sparkles' | 'stop'
  | 'grid'
  | 'message'
  | 'book'
  | 'mic'
  | 'scan'
  | 'note'
  | 'bot'
  | 'clock'
  | 'bell'
  | 'layers'
  | 'settings'
  | 'chevron'
  | 'menu'
  | 'search'
  | 'sun'
  | 'moon'
  | 'plus'
  | 'arrow'
  | 'check'
  | 'file'
  | 'play'
  | 'logout'
  | 'user'
  | 'globe'
  | 'wand'
  | 'lock'
  | 'info'
  | 'download'
  | 'upload'
  | 'trash'
  | 'refresh'
  | 'external'
  | 'database'
  | 'ellipsis' | 'pencil' | 'pin' | 'pin-off' | 'close' | 'panel-left' | 'arrow-up'
  | 'brain' | 'eye' | 'wrench' | 'zap' | 'paperclip' | 'map-pin'
  | 'cloud' | 'cloud-sun' | 'cloud-moon' | 'rain' | 'snow' | 'copy' | 'list' | 'mail' | 'inbox' | 'send' | 'flag' | 'lock-keyhole' | 'eye-off';

withDefaults(defineProps<{ name: IconName; size?: number }>(), { size: 18 });
</script>

<template>
  <svg class="app-icon" :width="size" :height="size" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <template v-if="name === 'grid'"><rect x="3" y="3" width="7" height="7" rx="1" /><rect x="14" y="3" width="7" height="7" rx="1" /><rect x="3" y="14" width="7" height="7" rx="1" /><rect x="14" y="14" width="7" height="7" rx="1" /></template>
    <template v-else-if="name === 'message'"><path d="M20 11.5a7.5 7.5 0 0 1-8 7.5 8.2 8.2 0 0 1-3.6-.8L4 20l1.2-3.5A7.1 7.1 0 0 1 4.5 12 7.5 7.5 0 0 1 12 4.5a7.5 7.5 0 0 1 8 7Z" /><path d="M8.5 12h.01M12 12h.01M15.5 12h.01" /></template>
    <template v-else-if="name === 'book'"><path d="M4 5.5A2.5 2.5 0 0 1 6.5 3H20v16H6.5A2.5 2.5 0 0 0 4 21.5Z" /><path d="M4 5.5v16M8 7h8M8 11h8" /></template>
    <template v-else-if="name === 'mic'"><rect x="8" y="3" width="8" height="12" rx="4" /><path d="M5 11a7 7 0 0 0 14 0M12 18v3M8 21h8" /></template>
    <template v-else-if="name === 'scan'"><path d="M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3" /><path d="M7 12h10" /></template>
    <template v-else-if="name === 'note'"><path d="M6 3h9l3 3v15H6z" /><path d="M15 3v4h4M9 12h6M9 16h4" /></template>
    <template v-else-if="name === 'bot'"><rect x="4" y="7" width="16" height="12" rx="3" /><path d="M12 3v4M8 12h.01M16 12h.01M8 16h8" /></template>
    <template v-else-if="name === 'clock'"><circle cx="12" cy="12" r="8.5" /><path d="M12 7v5l3 2" /></template>
    <template v-else-if="name === 'bell'"><path d="M18 9a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4" /></template>
    <template v-else-if="name === 'layers'"><rect x="4" y="4" width="7" height="7" rx="1" /><rect x="13" y="13" width="7" height="7" rx="1" /><path d="m13 7 4 4M7 13l4 4" /></template>
    <template v-else-if="name === 'settings'"><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.9l.1.1-1.8 1.8-.1-.1a1.7 1.7 0 0 0-1.9-.3 1.7 1.7 0 0 0-1 1.5v.1h-2.5v-.1a1.7 1.7 0 0 0-1-1.5 1.7 1.7 0 0 0-1.9.3l-.1.1-1.8-1.8.1-.1A1.7 1.7 0 0 0 8 15a1.7 1.7 0 0 0-1.5-1H6.4v-2.5h.1a1.7 1.7 0 0 0 1.5-1 1.7 1.7 0 0 0-.3-1.9l-.1-.1 1.8-1.8.1.1a1.7 1.7 0 0 0 1.9.3 1.7 1.7 0 0 0 1-1.5v-.1h2.5v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.9-.3l.1-.1 1.8 1.8-.1.1a1.7 1.7 0 0 0-.3 1.9 1.7 1.7 0 0 0 1.5 1h.1V14h-.1a1.7 1.7 0 0 0-1.5 1Z" /></template>
    <template v-else-if="name === 'chevron'"><path d="m6 9 6 6 6-6" /></template>
    <template v-else-if="name === 'menu'"><path d="M4 7h16M4 12h16M4 17h16" /></template>
    <template v-else-if="name === 'search'"><circle cx="10.8" cy="10.8" r="6.8" /><path d="m16 16 4.5 4.5" /></template>
    <template v-else-if="name === 'sun'"><circle cx="12" cy="12" r="3.5" /><path d="M12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4" /></template>
    <template v-else-if="name === 'moon'"><path d="M20 15.3A8.5 8.5 0 0 1 8.7 4a8.6 8.6 0 1 0 11.3 11.3Z" /></template>
    <template v-else-if="name === 'plus'"><path d="M12 5v14M5 12h14" /></template>
    <template v-else-if="name === 'arrow'"><path d="M5 12h13M13 6l6 6-6 6" /></template>
    <template v-else-if="name === 'check'"><path d="m5 12 4 4L19 6" /></template>
    <template v-else-if="name === 'file'"><path d="M6 3h8l4 4v14H6z" /><path d="M14 3v5h5M9 13h6M9 17h4" /></template>
    <template v-else-if="name === 'play'"><path d="m9 6 8 6-8 6z" /></template>
    <template v-else-if="name === 'logout'"><path d="M10 5H5v14h5M14 8l4 4-4 4M18 12H9" /></template>
    <template v-else-if="name === 'user'"><circle cx="12" cy="8" r="3.5" /><path d="M5 20a7 7 0 0 1 14 0" /></template>
    <template v-else-if="name === 'wand'"><path d="m3 18 12-12 3 3L6 21H3zM12 9l3 3M5 3v5M2.5 5.5h5M19 14v5M16.5 16.5h5M20 2v3M18.5 3.5h3"/></template>
    <template v-else-if="name === 'globe'"><circle cx="12" cy="12" r="9" /><path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18" /></template>
    <template v-else-if="name === 'lock'"><rect x="5" y="10" width="14" height="11" rx="2" /><path d="M8 10V7a4 4 0 1 1 8 0v3M12 14v3" /></template>
    <template v-else-if="name === 'info'"><circle cx="12" cy="12" r="9" /><path d="M12 11v5M12 8h.01" /></template>
    <template v-else-if="name === 'download'"><path d="M12 3v12M7 10l5 5 5-5M4 20h16" /></template>
    <template v-else-if="name === 'upload'"><path d="M12 16V4M7 9l5-5 5 5M4 20h16" /></template>
    <template v-else-if="name === 'trash'"><path d="M4 7h16M10 11v6M14 11v6M6 7l1 14h10l1-14M9 7V4h6v3" /></template>
    <template v-else-if="name === 'refresh'"><path d="M20 7v5h-5M4 17v-5h5" /><path d="M5.6 9a7 7 0 0 1 11.6-2L20 12M4 12l2.8 5a7 7 0 0 0 11.6-2" /></template>
    <template v-else-if="name === 'external'"><path d="M14 4h6v6M20 4l-9 9" /><path d="M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" /></template>
    <template v-else-if="name === 'database'"><ellipse cx="12" cy="5" rx="8" ry="3" /><path d="M4 5v14c0 1.7 3.6 3 8 3s8-1.3 8-3V5M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3" /></template>
    <!-- Lucide SVG geometry, ISC license; see src/assets/icons/LICENSE-lucide. -->
    <template v-else-if="name === 'image'"><rect x="3" y="3" width="18" height="18" rx="2" /><circle cx="8.5" cy="8.5" r="1.5" /><path d="m21 15-5-5L5 21" /></template>
    <template v-else-if="name === 'camera'"><path d="M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3z" /><circle cx="12" cy="13" r="3" /></template>
    <template v-else-if="name === 'zoom-in' || name === 'zoom-out'"><circle cx="10.5" cy="10.5" r="7.5" /><path d="m16 16 5 5M7 10.5h7" /><path v-if="name === 'zoom-in'" d="M10.5 7v7" /></template>
    <template v-else-if="name === 'maximize'"><path d="M8 3H3v5M16 3h5v5M21 16v5h-5M8 21H3v-5" /></template>
    <template v-else-if="name === 'rotate-left'"><path d="M3 10a9 9 0 1 1 2.7 8.4M3 4v6h6" /></template>
    <template v-else-if="name === 'rotate-right'"><path d="M21 10a9 9 0 1 0-2.7 8.4M21 4v6h-6" /></template>
    <template v-else-if="name === 'crop'"><path d="M6 3v12a3 3 0 0 0 3 3h12M3 6h12a3 3 0 0 1 3 3v12" /></template>
    <template v-else-if="name === 'undo'"><path d="M3 7v6h6M3 13c0-5 6-8 11-6s6 9 2 13" /></template>
    <template v-else-if="name === 'redo'"><path d="M21 7v6h-6M21 13c0-5-6-8-11-6S4 16 8 20" /></template>
    <template v-else-if="name === 'sparkles'"><path d="m12 3 2.5 6.5L21 12l-6.5 2.5L12 21l-2.5-6.5L3 12l6.5-2.5ZM20 2v4M18 4h4" /></template>
    <template v-else-if="name === 'stop'"><rect x="5" y="5" width="14" height="14" rx="2" /></template>
    <template v-else-if="name === 'ellipsis'"><circle cx="12" cy="12" r="1" /><circle cx="19" cy="12" r="1" /><circle cx="5" cy="12" r="1" /></template>
    <template v-else-if="name === 'pencil'"><path d="m16 3 5 5-13 13H3v-5Z M14 5l5 5" /></template>
    <template v-else-if="name === 'pin'"><path d="M16 9V3H8v6l-3 3v3h14v-3l-3-3M12 15v7" /></template>
    <template v-else-if="name === 'pin-off'"><path d="m2 2 20 20M16 9V3H8v1M8 8v1l-3 3v3h10M12 15v7" /></template>
    <template v-else-if="name === 'close'"><path d="m18 6-12 12M6 6l12 12" /></template>
    <template v-else-if="name === 'panel-left'"><rect width="18" height="18" x="3" y="3" rx="2" /><path d="M9 3v18" /></template>
    <template v-else-if="name === 'arrow-up'"><path d="m5 12 7-7 7 7M12 19V5" /></template>
    <template v-else-if="name === 'brain'"><path d="M12 18V5a3 3 0 0 0-5.8-1A4 4 0 0 0 4 11a4 4 0 0 0 1 7.8A4 4 0 0 0 12 18a4 4 0 0 0 7 .8A4 4 0 0 0 20 11a4 4 0 0 0-2.2-7A3 3 0 0 0 12 5M8 8a4 4 0 0 1-4 3M16 8a4 4 0 0 0 4 3M8 15a4 4 0 0 0-3 4M16 15a4 4 0 0 1 3 4" /></template>
    <template v-else-if="name === 'eye'"><path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12" /><circle cx="12" cy="12" r="3" /></template>
    <template v-else-if="name === 'wrench'"><path d="m14.7 6.3 3 3 3.6-3.6a6 6 0 0 1-7.8 7.8l-7 7a2.1 2.1 0 0 1-3-3l7-7a6 6 0 0 1 7.8-7.8Z" /></template>
    <template v-else-if="name === 'zap'"><path d="m13 2-3 8h8L11 22l3-8H6Z" /></template>
    <template v-else-if="name === 'paperclip'"><path d="m21 11-9 9a6 6 0 0 1-8.5-8.5L13 2a4 4 0 0 1 5.7 5.7L9 17.5a2 2 0 0 1-2.8-2.8L15 6" /></template>
    <template v-else-if="name === 'map-pin'"><path d="M20 10c0 5-8 12-8 12S4 15 4 10a8 8 0 1 1 16 0Z" /><circle cx="12" cy="10" r="3" /></template>
    <template v-else-if="name === 'cloud'"><path d="M20 16.6A5 5 0 0 0 18 7h-1.3a8 8 0 1 0-14 8.8A5 5 0 0 0 6 18h12a5 5 0 0 0 2-1.4Z" /></template>
    <template v-else-if="name === 'cloud-sun'"><path d="M12 2v2M4.9 4.9l1.4 1.4M2 12h2M19.1 4.9l-1.4 1.4M9 8a4 4 0 0 1 7 3M7 20h12a4 4 0 0 0 0-8h-1a6 6 0 0 0-11-1 4.5 4.5 0 0 0 0 9Z" /></template>
    <template v-else-if="name === 'cloud-moon'"><path d="M10 3a6 6 0 0 0 8 7M10 3a6 6 0 0 1-7 8M7 20h12a4 4 0 0 0 0-8h-1a6 6 0 0 0-11-1 4.5 4.5 0 0 0 0 9Z" /></template>
    <template v-else-if="name === 'rain'"><path d="M20 15a4 4 0 0 0-2-7h-1A7 7 0 1 0 4 15M8 16l-1 4M13 16l-1 4M18 16l-1 4" /></template>
    <template v-else-if="name === 'snow'"><path d="M20 14a4 4 0 0 0-2-7h-1A7 7 0 1 0 4 14M8 17h.01M16 17h.01M12 21h.01M12 17h.01M8 21h.01M16 21h.01" /></template>
    <template v-else-if="name === 'copy'"><rect width="14" height="14" x="8" y="8" rx="2" /><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2" /></template>
    <template v-else-if="name === 'list'"><path d="M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01" /></template>
    <template v-else-if="name === 'mail'"><rect x="3" y="5" width="18" height="14" rx="2" /><path d="m3 7 9 6 9-6" /></template>
    <template v-else-if="name === 'inbox'"><path d="M3 13l3-8h12l3 8v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1zM3 13h5l2 3h4l2-3h5" /></template>
    <template v-else-if="name === 'send'"><path d="m22 2-7 20-4-9-9-4zM22 2 11 13" /></template>
    <template v-else-if="name === 'flag'"><path d="M5 22V4" /><path class="app-icon-flag-shape" d="M5 4c5-4 9 4 15 0v10c-6 4-10-4-15 0" /></template>
    <template v-else-if="name === 'lock-keyhole'"><rect x="5" y="10" width="14" height="11" rx="2" /><path d="M8 10V7a4 4 0 1 1 8 0v3M12 14v3" /></template>
    <template v-else-if="name === 'eye-off'"><path d="m3 3 18 18M10.6 10.6a2 2 0 0 0 2.8 2.8M9.9 5.3A10.8 10.8 0 0 1 12 5c6.5 0 10 7 10 7a17.7 17.7 0 0 1-3.1 4.1M6.6 6.6C3.8 8.5 2 12 2 12s3.5 7 10 7a10.8 10.8 0 0 0 2.1-.2" /></template>
  </svg>
</template>
