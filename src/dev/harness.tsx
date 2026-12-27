/* Dev-only harness: mounts the real app on /dashboard with a fake Supabase
   client so every tab can be screenshotted headlessly. Not part of the build.
   Query flags: ?still (no motion), ?tab=files|trash|... (clicked by the driver),
   ?scale=compact|default|large (page zoom override),
   ?route=/settings/account (mount any route instead of /dashboard). */
import React from 'react';
import { createRoot } from 'react-dom/client';
import '@/index.css';
import '@/styles/all-pages-clean.css';
import App from '@/App';

const params = new URLSearchParams(location.search);
const STILL = params.has('still');
const SCALE = params.get('scale');

if (SCALE) document.documentElement.dataset.scale = SCALE;

const ROUTE = params.get('route') || '/dashboard';
const rest = new URLSearchParams(location.search);
rest.delete('route');
const query = rest.toString();
history.replaceState({}, '', ROUTE + (query ? `?${query}` : '') + location.hash);

createRoot(document.getElementById('root')!).render(
  <>
    {STILL && <style>{'*{animation:none!important;transition:none!important;caret-color:transparent!important}'}</style>}
    <App />
  </>,
);
