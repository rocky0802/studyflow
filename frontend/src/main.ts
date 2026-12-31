import { createApp } from 'vue';
import { createPinia } from 'pinia';
import { router } from '@/router';
import App from './App.vue';
import { useSettingsStore } from '@/modules/settings/stores/settings.store';
import '@/shared/styles/global.css';
import { dialogOverlay, overlay } from '@/shared/directives/overlay';

const pinia = createPinia();
const app = createApp(App).use(pinia);
app.directive('overlay', overlay).directive('dialog-overlay', dialogOverlay);
useSettingsStore(pinia);
app.use(router);
void router.isReady().then(() => app.mount('#app'));
