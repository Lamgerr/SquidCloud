const CACHE_NAME = 'squidcloud-v14.0.35-1798367700000'; // Dynamic cache name

self.addEventListener('install', () => self.skipWaiting());

self.addEventListener('activate', (e) => {
  e.waitUntil((async () => {
    // Purge caches left behind by previous deployments so a stale shell/bundle
    // can never be served after a redeploy.
    const names = await caches.keys();
    await Promise.all(
      names.map((n) => (n !== CACHE_NAME ? caches.delete(n) : Promise.resolve()))
    );
    await self.clients.claim();
  })());
});

const metaCache = new Map();
const urlCache = new Map();
const decryptCache = new Map();
const inflight = new Map();
// v4 master keys are session-only, never written to IDB or cache.
const v4State = new Map();

const DB_NAME = 'sq-stream-v2';
const DB_VERSION = 1;

function openDB() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains('meta')) db.createObjectStore('meta');
      if (!db.objectStoreNames.contains('urls')) db.createObjectStore('urls');
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => { console.error('[SW] IDB open failed', req.error); reject(req.error); };
  });
}

async function idbGet(store, key) {
  try {
    const db = await openDB();
    return new Promise((res) => {
      const tx = db.transaction(store, 'readonly');
      const r = tx.objectStore(store).get(key);
      r.onsuccess = () => { db.close(); res(r.result || null); };
      r.onerror = () => { db.close(); res(null); };
    });
  } catch { return null; }
}

async function idbPut(store, key, val) {
  try {
    const db = await openDB();
    return new Promise((res) => {
      const tx = db.transaction(store, 'readwrite');
      tx.objectStore(store).put(val, key);
      tx.oncomplete = () => { db.close(); res(); };
      tx.onerror = () => { db.close(); res(); };
    });
  } catch (e) { console.warn('[SW] IDB write failed', e); }
}

async function getMeta(fileId) {
  if (metaCache.has(fileId)) return metaCache.get(fileId);
  const fromIdb = await idbGet('meta', fileId);
  if (fromIdb) { metaCache.set(fileId, fromIdb); return fromIdb; }
  return null;
}

async function getUrls(fileId) {
  if (urlCache.has(fileId)) return urlCache.get(fileId);
  const fromIdb = await idbGet('urls', fileId);
  if (fromIdb) { urlCache.set(fileId, fromIdb); return fromIdb; }
  return null;
}

async function aesGcmDecrypt(iv, encrypted, keyStr, aad) {
  const keyBytes = new TextEncoder().encode(keyStr.slice(0, 32).padEnd(32, '0'));
  const key = await crypto.subtle.importKey('raw', keyBytes, { name: 'AES-GCM', length: 256 }, false, ['decrypt']);
  const opts = { name: 'AES-GCM', iv };
  if (aad) opts.additionalData = aad;
  return crypto.subtle.decrypt(opts, key, encrypted);
}

async function decryptChunk(rawData, encryptionKey) {
  let bin;
  if (rawData instanceof ArrayBuffer) {
    bin = new Uint8Array(rawData);
  } else {
    bin = new Uint8Array(rawData);
  }
  if (bin.byteLength < 16) throw new Error('Data too small to decrypt');

  const dv = new DataView(bin.buffer, bin.byteOffset, bin.byteLength);
  const first4 = dv.getUint32(0, true);

  if (first4 > 0 && first4 < 1000 && first4 < bin.byteLength - 4) {
    let header = null;
    try {
      header = JSON.parse(new TextDecoder().decode(bin.slice(4, 4 + first4)));
    } catch {}
    if (header && header.version >= 2 && header.chunks > 0 && Array.isArray(header.ivs) && header.ivs.length >= header.chunks) {
      // (a1) Canonical framed v2 — v4 API / CLI uploads: per part
      // [u32 aadLen][aad][u32 encLen][enc], decrypted WITH aad, ivs are
      // number arrays in the JSON header. Mirrors decryptLargeData.
      try {
        const keyBytes = new TextEncoder().encode(encryptionKey.slice(0, 32).padEnd(32, '0'));
        const key = await crypto.subtle.importKey('raw', keyBytes, { name: 'AES-GCM', length: 256 }, false, ['decrypt']);
        let offset = 4 + first4;
        const parts = [];
        for (let i = 0; i < header.chunks; i++) {
          if (offset + 4 > bin.byteLength) throw new Error('bad aad framing');
          const aadLen = dv.getUint32(offset, true); offset += 4;
          if (aadLen > 4096 || offset + aadLen + 4 > bin.byteLength) throw new Error('bad aad framing');
          const aad = bin.slice(offset, offset + aadLen); offset += aadLen;
          const encLen = dv.getUint32(offset, true); offset += 4;
          if (encLen <= 0 || offset + encLen > bin.byteLength) throw new Error('bad enc framing');
          const enc = bin.slice(offset, offset + encLen); offset += encLen;
          const ivRaw = header.ivs[i];
          const iv = typeof ivRaw === 'string'
            ? Uint8Array.from(atob(ivRaw), c => c.charCodeAt(0))
            : new Uint8Array(ivRaw);
          if (iv.byteLength !== 12) throw new Error('bad iv');
          const plain = await crypto.subtle.decrypt(
            { name: 'AES-GCM', iv, additionalData: aad, tagLength: 128 }, key, enc);
          parts.push(new Uint8Array(plain));
        }
        const total = parts.reduce((s, p) => s + p.byteLength, 0);
        if (typeof header.totalSize === 'number' && header.totalSize > 0 && total !== header.totalSize) throw new Error('size mismatch');
        if (total === 0) throw new Error('empty plaintext');
        const out = new Uint8Array(total);
        let pos = 0;
        for (const p of parts) { out.set(p, pos); pos += p.byteLength; }
        return out.buffer;
      } catch {}
      // (a2) Legacy equal-slice v2 fallback (no per-part framing, no AAD).
      try {
        let offset = 4 + first4;
        const chunkSz = header.chunkSize || Math.ceil((bin.byteLength - offset) / header.chunks);
        const parts = [];
        for (let i = 0; i < header.chunks; i++) {
          const iv = typeof header.ivs[i] === 'string'
            ? Uint8Array.from(atob(header.ivs[i]), c => c.charCodeAt(0))
            : new Uint8Array(header.ivs[i]);
          const end = Math.min(offset + chunkSz, bin.byteLength);
          parts.push(new Uint8Array(await aesGcmDecrypt(iv, bin.slice(offset, end), encryptionKey)));
          offset = end;
        }
        const total = parts.reduce((s, p) => s + p.byteLength, 0);
        const out = new Uint8Array(total);
        let pos = 0;
        for (const p of parts) { out.set(p, pos); pos += p.byteLength; }
        return out.buffer;
      } catch {}
    }
  }

  try {
    const aadLen = dv.getUint32(0, true);
    const aad = bin.slice(4, 4 + aadLen);
    const iv = bin.slice(4 + aadLen, 4 + aadLen + 12);
    const enc = bin.slice(4 + aadLen + 12);
    return await aesGcmDecrypt(iv, enc, encryptionKey, aad);
  } catch (e1) {
    try {
      return await aesGcmDecrypt(bin.slice(0, 12), bin.slice(12), encryptionKey);
    } catch (e2) {
      throw new Error('Decrypt failed: ' + e1.message);
    }
  }
}

async function fetchDecrypt(fileId, chunkIdx, encryptionKey, urls) {
  const ck = `${fileId}:${chunkIdx}`;
  if (decryptCache.has(ck)) return decryptCache.get(ck);
  if (inflight.has(ck)) return inflight.get(ck);

  const p = (async () => {
    try {
      const url = urls[chunkIdx];
      if (!url) throw new Error('No URL for chunk ' + chunkIdx);
      const r = await fetch(url, { cache: 'no-store' });
      if (!r.ok) throw new Error('B2 ' + r.status);
      const buf = await r.arrayBuffer();
      const plain = await decryptChunk(buf, encryptionKey);
      decryptCache.set(ck, plain);
      if (decryptCache.size > 25) {
        const oldest = decryptCache.keys().next().value;
        if (oldest !== undefined) decryptCache.delete(oldest);
      }
      inflight.delete(ck);
      return plain;
    } catch (err) {
      inflight.delete(ck);
      throw err;
    }
  })();
  inflight.set(ck, p);
  return p;
}


/* ── E2E v4 byte-range decryption ── */
const SEALED_HEADER = 43;
const FRAME_OVERHEAD = 12 + 16; // IV + GCM tag

function b64ToBytes(s) {
  const bin = atob(s);
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

async function v4FileKey(v4) {
  const material = await crypto.subtle.importKey('raw', v4.master, { name: 'HKDF' }, false, ['deriveKey']);
  const info = new TextEncoder().encode(`squidcloud/e2e-v4/file|${v4.userId}|${v4.fileId}`);
  return crypto.subtle.deriveKey(
    { name: 'HKDF', hash: 'SHA-256', salt: b64ToBytes(v4.saltB64), info },
    material,
    { name: 'AES-GCM', length: 256 },
    false,
    ['decrypt'],
  );
}

function v4Aad(v4, index, total) {
  return new TextEncoder().encode(
    `e2e-v4|${v4.userId}|${v4.fileId}|${v4.saltB64}|1|${index}|${total}`,
  );
}

async function fetchV4Range(fileId, meta, v4, urls, startByte, endByte) {
  const chunkSize = v4.chunkSize;
  const total = v4.totalChunks;
  if (!chunkSize || !total) return null;
  const last = Math.min(total - 1, Math.floor((meta.fileSize - 1) / chunkSize));
  const firstFrame = Math.floor(startByte / chunkSize);
  const lastFrame = endByte === undefined ? last : Math.min(last, Math.floor(endByte / chunkSize));
  if (firstFrame > lastFrame) return null;

  const key = await v4FileKey(v4);
  const pieces = [];

  for (let i = firstFrame; i <= lastFrame; i++) {
    const plainLen = Math.min(chunkSize, meta.fileSize - i * chunkSize);
    const sealedStart = SEALED_HEADER + i * (chunkSize + FRAME_OVERHEAD);
    const sealedLen = FRAME_OVERHEAD + plainLen;
    const c0 = Math.floor(sealedStart / meta.chunkSize);
    const c1 = Math.floor((sealedStart + sealedLen - 1) / meta.chunkSize);

    const part = new Uint8Array(sealedLen);
    let filled = 0;
    for (let c = c0; c <= c1; c++) {
      if (!urls[c]) return null; // chunks still being prepared — caller retries
      const r = await fetch(urls[c], { cache: 'no-store' });
      if (!r.ok) throw new Error('B2 ' + r.status);
      const bytes = new Uint8Array(await r.arrayBuffer());
      const from = Math.max(0, sealedStart - c * meta.chunkSize);
      const to = Math.min(bytes.length, sealedStart + sealedLen - c * meta.chunkSize);
      for (let b = from; b < to; b++) part[filled++] = bytes[b];
    }
    if (filled !== sealedLen) return null;

    const iv = part.slice(0, 12);
    const ciphertext = part.slice(12);
    const plain = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv, additionalData: v4Aad(v4, i, total), tagLength: 128 },
      key,
      ciphertext,
    );
    pieces.push(new Uint8Array(plain));
  }

  const totalPlain = pieces.reduce((n, p) => n + p.length, 0);
  const out = new Uint8Array(totalPlain);
  let off = 0;
  for (const p of pieces) { out.set(p, off); off += p.length; }
  const from = startByte - firstFrame * chunkSize;
  const to = endByte === undefined ? out.length : Math.min(out.length, endByte - firstFrame * chunkSize + 1);
  return out.slice(from, to);
}

function findChunk(chunks, fileSize, chunkSize, startByte) {
  if (!Number.isFinite(chunkSize) || chunkSize <= 0 || !Number.isFinite(startByte) || startByte < 0) {
    console.warn('[SW] invalid chunk layout', { chunkSize, startByte, chunks: chunks?.length, fileSize });
    return null;
  }
  let off = 0;
  for (let i = 0; i < chunks.length; i++) {
    const sz = i === chunks.length - 1 ? (fileSize % chunkSize || chunkSize) : chunkSize;
    if (startByte >= off && startByte < off + sz) return { idx: chunks[i].index, off };
    off += sz;
  }
  return null;
}

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url);
  // Never intercept third-party requests (IPFS gateways, Supabase, etc.) —
  // the SW cache only holds same-origin entries, so a cross-origin fallback
  // would resolve to undefined and crash respondWith.
  if (url.origin !== self.location.origin) return;
  if (!url.pathname.startsWith('/virtual-stream/')) {
    // The app shell and hashed assets must always come from the network so a
    // redeploy never serves a stale HTML referencing purged bundle hashes.
    // Assets are hashed and can be served from the network directly (no SW hop needed).
    // The SW must NOT intercept /assets/ because Firefox can fail the SW's fetch for
    // these requests where Chrome handles them gracefully, causing a permanent fatal error.
    if (url.pathname.startsWith('/assets/')) return; // skip SW entirely for assets
    if (event.request.mode === 'navigate') {
      event.respondWith(fetch(event.request, {cache: 'no-store'}));
    } else {
      event.respondWith(fetch(event.request, {cache: 'no-store'}).catch(() => caches.match(event.request).then((r) => r || new Response('offline', { status: 503 }))));
    }
    return;
  }

  const fileId = url.pathname.split('/').pop();
  const rangeHeader = event.request.headers.get('range');

  event.respondWith((async () => {
    try {
      const meta = await getMeta(fileId);
      if (!meta) { console.warn('[SW] no metadata for', fileId.slice(0, 8)); return new Response('No metadata', { status: 503 }); }
      const urls = await getUrls(fileId);
      if (!urls) { console.warn('[SW] no chunk urls for', fileId.slice(0, 8)); return new Response('No URLs', { status: 503 }); }

      let startByte = 0;
      let endByte;
      if (rangeHeader) {
        const m = rangeHeader.match(/bytes=(\d+)-(\d*)/);
        if (m) { startByte = parseInt(m[1], 10); if (m[2]) endByte = parseInt(m[2], 10); }
      }

      let sliced;
      const v4 = v4State.get(fileId);
      if (meta.encryptionKey === 'e2e_v4' && !v4) {
        return new Response('Vault key not available for this stream', { status: 503, headers: { 'Retry-After': '1' } });
      }
      if (v4) {
        const v4Slice = await fetchV4Range(fileId, meta, v4, urls, startByte, endByte);
        if (!v4Slice) {
          return new Response('Chunks not ready', { status: 503, headers: { 'Retry-After': '1' } });
        }
        sliced = v4Slice;
      } else {
        const t = findChunk(meta.chunks, meta.fileSize, meta.chunkSize, startByte);
        if (!t) return new Response('Range OOB', { status: 416 });
        if (!urls[t.idx]) {
          console.warn('[SW] chunk not ready', t.idx, 'for', fileId.slice(0, 8));
          return new Response('Chunk not ready', { status: 503, headers: { 'Retry-After': '1' } });
        }
        const plain = await fetchDecrypt(fileId, t.idx, meta.encryptionKey, urls);
        const locStart = startByte - t.off;
        const locEnd = endByte !== undefined ? Math.min(plain.byteLength - 1, endByte - t.off) : plain.byteLength - 1;
        sliced = plain.slice(locStart, locEnd + 1);
      }
      const respEnd = startByte + sliced.byteLength - 1;

      return new Response(sliced, {
        status: 206,
        headers: {
          'Content-Type': meta.fileType || 'video/mp4',
          'Accept-Ranges': 'bytes',
          'Content-Range': `bytes ${startByte}-${respEnd}/${meta.fileSize}`,
          'Content-Length': String(sliced.byteLength),
          'Cache-Control': 'no-store',
        },
      });
    } catch (err) {
      // OperationError carries an empty message, which made streaming failures
      // undiagnosable from the page console; always show the error name.
      const detail = `${err?.name || 'Error'}: ${err?.message || 'no message'}`;
      console.error('[SW] stream failed', detail, 'for', fileId.slice(0, 8));
      return new Response('Error: ' + detail, { status: 500 });
    }
  })());
});

self.addEventListener('message', (event) => {
  const d = event.data;
  if (!d) return;

  if (d.type === 'SET_META') {
    metaCache.set(d.fileId, d.meta);
    idbPut('meta', d.fileId, d.meta);
  }

  if (d.type === 'SET_V4') {
    v4State.set(d.fileId, d.v4); // memory only — never persisted
  }

  if (d.type === 'SET_URLS') {
    const existing = urlCache.get(d.fileId) || {};
    const merged = { ...existing, ...d.urls };
    urlCache.set(d.fileId, merged);
    idbPut('urls', d.fileId, merged);
  }

  if (d.type === 'PREFETCH') {
    (async () => {
      const meta = await getMeta(d.fileId);
      const urls = await getUrls(d.fileId);
      if (!meta || !urls) return;
      for (const idx of d.indices) {
        if (urls[idx] && !decryptCache.has(`${d.fileId}:${idx}`)) {
          fetchDecrypt(d.fileId, idx, meta.encryptionKey, urls).catch(() => {});
          await new Promise(r => setTimeout(r, 80));
        }
      }
    })();
  }
});
