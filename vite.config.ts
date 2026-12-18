import { defineConfig } from "vite";
import react from "@vitejs/plugin-react-swc";
import path from "path";
import { componentTagger } from "lovable-tagger";
import wasm from "vite-plugin-wasm";
import topLevelAwait from "vite-plugin-top-level-await";
import { viteStaticCopy } from 'vite-plugin-static-copy';

// Vendor chunking must never split packages that import each other at module-init
// time. `@base-ui/react` constructs `@base-ui/utils`'s Timeout while its module is
// evaluating; if those land in different chunks the binding is still undefined and
// the app dies with "TypeError: <name> is not a constructor". Matching on the bare
// substring "react" also drags `@base-ui/react` into vendor-react, so match exact
// package directories instead.
function manualChunks(id: string) {
  if (!id.includes('node_modules')) return;
  if (id.includes('@base-ui')) return 'vendor-base-ui';
  if (id.includes('framer-motion')) return 'vendor-motion';
  if (id.includes('@tanstack')) return 'vendor-query';
  if (id.includes('@supabase')) return 'vendor-supabase';
  if (/node_modules\/(react|react-dom|scheduler)\//.test(id)) return 'vendor-react';
  return 'vendor';
}

export default defineConfig(({ mode }) => ({
  server: {
    host: "::",
    port: 8080,
  },
  plugins: [
    wasm(),
    topLevelAwait(),
    react(),
    mode === 'development' && componentTagger(),
  ].filter(Boolean),
  resolve: {
    alias: {
      "@": path.resolve(__dirname, "./src"),
      "sde": path.resolve(__dirname, "./packages/sde/src"),
      path: "path-browserify",
      fs: "browserify-fs",
    },
  },
  define: {
    global: 'globalThis',
  },
  optimizeDeps: {
    include: ['buffer', 'pdfjs-dist'],
    exclude: [
      // Exclude all level-* packages that cause module externalization warnings
      'level-js',
      'levelup',
      'leveldown',
      'level-sublevel',
      'level-blobs',
      'level-filesystem',
      'deferred-leveldown',
      'abstract-leveldown',
      'fwd-stream',
      'concat-stream',
    ]
  },
  assetsInclude: ['**/*.pdf', '**/*.wasm'],
  worker: {
    format: 'es',
    plugins: () => [wasm(), topLevelAwait()]
  },
  base: '/',
  build: {
    outDir: 'dist',
    assetsDir: 'assets',
    emptyOutDir: true,
    sourcemap: false,
    reportCompressedSize: false,
    minify: 'esbuild',
    target: 'es2020',
    rollupOptions: {
      external: [
      // Mark Node.js built-ins as external since we're building for browser
        'util',
        'events',
        'stream',
        'path',
        'fs',
        'buffer',
        // SDE substrates — Node-only, not bundled in browser
        'bittorrent-dht',
      ],
      output: {
        manualChunks,
        assetFileNames: (assetInfo) => {
          if (!assetInfo.name) {
            return 'assets/[name]-[hash][extname]';
          }

          const info = assetInfo.name.split('.');
          const ext = info[info.length - 1];
          if (/\.(css)$/.test(assetInfo.name)) {
            return `assets/[name]-[hash].css`;
          }
          return `assets/[name]-[hash].${ext}`;
        },
        chunkFileNames: 'assets/[name]-[hash].js',
        entryFileNames: 'assets/[name]-[hash].js',
      }
    }
  }
}));
