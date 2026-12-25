import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react-swc';
import path from 'path';
import wasm from 'vite-plugin-wasm';
import topLevelAwait from 'vite-plugin-top-level-await';

/* Dev-only build of the harness page. Aliases the Supabase client and the auth
   context to local fakes so the real dashboard mounts signed in. */
export default defineConfig({
  plugins: [wasm(), topLevelAwait(), react()],
  resolve: {
    alias: [
      { find: /^@\/integrations\/supabase\/client$/, replacement: path.resolve(__dirname, 'src/dev/mock-supabase.ts') },
      { find: /^@\/contexts\/AuthContext$/, replacement: path.resolve(__dirname, 'src/dev/mock-auth.tsx') },
      { find: /^\.\/AuthContext$/, replacement: path.resolve(__dirname, 'src/dev/mock-auth.tsx') },
      { find: '@', replacement: path.resolve(__dirname, './src') },
      { find: 'sde', replacement: path.resolve(__dirname, './packages/sde/src') },
      { find: 'path', replacement: 'path-browserify' },
      { find: 'fs', replacement: 'browserify-fs' },
    ],
  },
  define: { global: 'globalThis' },
  build: {
    outDir: '/tmp/harness-dist',
    emptyOutDir: true,
    rollupOptions: { input: path.resolve(__dirname, 'harness.html') },
  },
  server: { host: '0.0.0.0', port: 12002 },
});
