/* Dev-only fake of the Supabase client. Not part of the build.
   Implements just enough of the query builder for the dashboard tabs so the
   real components can mount with believable rows. */

const DAY = 864e5;
const now = Date.now();
const iso = (daysAgo: number, hours = 0) => new Date(now - daysAgo * DAY - hours * 36e5).toISOString();

const UID = 'u-1';
const WS = 'w-1';

let seq = 0;
const id = (p: string) => `${p}-${++seq}`;

type Row = Record<string, any>;

const fid = (n: number) => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;

const FOLDERS: Row[] = ['Design', 'Invoices 2026', 'Product shots', 'Contracts', 'Archive'].map((name, i) => ({
  id: id('fld'),
  name,
  path: name,
  parent_id: null,
  user_id: UID,
  workspace_id: WS,
  created_at: iso(i + 1),
  updated_at: iso(i + 1),
}));

const FILE_NAMES: Array<[string, string, number]> = [
  ['Quarterly report.pdf', 'application/pdf', 2418000],
  ['Brand guide.pdf', 'application/pdf', 8140000],
  ['Launch deck.pptx', 'application/vnd.openxmlformats-officedocument.presentationml.presentation', 1835008],
  ['Roadmap.docx', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', 84396],
  ['Budget 2026.xlsx', 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', 240022],
  ['contacts.csv', 'text/csv', 9124],
  ['hero-shot.jpg', 'image/jpeg', 3128000],
  ['product-grid.png', 'image/png', 1284000],
  ['logo-mark.svg', 'image/svg+xml', 12400],
  ['onboarding.mp4', 'video/mp4', 24117248],
  ['standup.m4a', 'audio/mp4', 921600],
  ['release.zip', 'application/zip', 8388608],
  ['screens.psd', 'image/vnd.adobe.photoshop', 41943040],
  ['Inter.woff2', 'font/woff2', 98304],
  ['README.md', 'text/markdown', 3410],
  ['config.json', 'application/json', 820],
  ['deploy.ts', 'text/plain', 5396],
  ['notes.txt', 'text/plain', 1240],
  ['backup.sqlite', 'application/x-sqlite3', 204800],
  ['Installer.dmg', 'application/x-apple-diskimage', 52428800],
  ['mystery.bin', 'application/octet-stream', 4096],
];

const FILES: Row[] = FILE_NAMES.map(([name, type, size], i) => ({
  id: fid(i + 1),
  name,
  type,
  size,
  storage_path: `${UID}/${name}`,
  parent_id: i % 6 === 0 ? FOLDERS[0].id : i % 7 === 0 ? FOLDERS[1].id : null,
  user_id: UID,
  workspace_id: WS,
  encrypted: i % 4 === 0,
  shared: i % 5 === 0,
  is_deleted: false,
  deleted_at: null,
  created_at: iso((i * 3) % 40, i),
  updated_at: iso((i * 2) % 30, i),
}));

/* One v4-sealed row so the vault-locked preview path can be exercised. */
FILES.push({
  id: fid(999),
  name: 'vault-sealed.pdf',
  type: 'application/pdf',
  size: 480000,
  storage_path: `${UID}/vault-sealed.pdf`,
  parent_id: null,
  user_id: UID,
  workspace_id: WS,
  encrypted: true,
  encryption_key: 'e2e_v4',
  shared: false,
  is_deleted: false,
  deleted_at: null,
  tags: [JSON.stringify({
    v4: { fileId: fid(999), saltB64: 'AAAAAAAAAAAAAAAAAAAAAA==', originalSize: 480000, originalName: 'vault-sealed.pdf', originalType: 'application/pdf', version: 4, userId: UID },
  })],
  created_at: iso(0, 1),
  updated_at: iso(0, 1),
});

const TRASHED: Row[] = ['Old contract.pdf', 'Screenshot 2025-11-02.png', 'draft.docx', 'temp.zip'].map((name, i) => ({
  id: fid(100 + i + 1),
  name,
  type: ['application/pdf', 'image/png', 'application/vnd.openxmlformats-officedocument.wordprocessingml.document', 'application/zip'][i],
  size: [1240000, 480000, 34000, 2000000][i],
  storage_path: `${UID}/trash/${name}`,
  parent_id: null,
  user_id: UID,
  workspace_id: WS,
  original_parent_folder: i % 2 ? 'Contracts' : null,
  is_deleted: true,
  deleted_at: iso(i + 2),
  created_at: iso(60 + i),
  updated_at: iso(i + 2),
}));

const SHARES: Row[] = [
  { id: id('shr'), file_id: fid(1), folder_id: null, user_id: UID, workspace_id: WS, shared_with_email: 'ana@studio.co', permission: 'view', created_at: iso(2), expires_at: null, is_active: true, share_token: 'tok1' },
  { id: id('shr'), file_id: null, folder_id: FOLDERS[0].id, user_id: UID, workspace_id: WS, shared_with_email: 'team@studio.co', permission: 'edit', created_at: iso(5), expires_at: iso(-9), is_active: true, share_token: 'tok2' },
  { id: id('shr'), file_id: fid(7), folder_id: null, user_id: UID, workspace_id: WS, shared_with_email: 'press@daily.com', permission: 'view', created_at: iso(11), expires_at: null, is_active: true, share_token: 'tok3' },
  { id: id('shr'), file_id: fid(12), folder_id: null, user_id: UID, workspace_id: WS, shared_with_email: 'client@acme.io', permission: 'view', created_at: iso(20), expires_at: null, is_active: true, share_token: 'tok4' },
];

const TABLE: Record<string, Row[]> = {
  files: [...FILES, ...TRASHED],
  folders: FOLDERS,
  shares: SHARES,
  profiles: [
    {
      id: UID,
      email: 'lamger@squidcloud.io',
      full_name: 'lamger',
      is_premium: true,
      tier: 'supporter-plus',
      avatar_url: null,
      storage_used: 734003200,
      storage_limit: null,
      onboarding_complete: true,
      master_key_set: true,
      encryption_enabled: true,
      created_at: iso(400),
      updated_at: iso(1),
    },
  ],
  workspaces: [
    { id: WS, name: 'Personal', owner_id: UID, created_at: iso(300) },
    { id: 'w-2', name: 'Studio', owner_id: UID, created_at: iso(120) },
  ],
  workspace_members: [{ id: id('wm'), workspace_id: WS, user_id: UID, role: 'owner' }],
  storage_providers: [
    { id: 'sp-1', user_id: UID, provider_type: 'squidcloud', display_name: 'SquidCloud', is_active: true, created_at: iso(300) },
    { id: 'sp-2', user_id: UID, provider_type: 's3', display_name: 'Custom Bucket', is_active: false, created_at: iso(90) },
  ],
  file_requests: [
    { id: id('fr'), user_id: UID, workspace_id: WS, title: 'Brand assets drop', description: 'Send the logo files', folder_id: FOLDERS[0].id, token: 'req1', is_active: true, max_files: 10, expires_at: iso(-7), created_at: iso(3), submissions_count: 4 },
    { id: id('fr'), user_id: UID, workspace_id: WS, title: 'Tax documents', description: null, folder_id: null, token: 'req2', is_active: true, max_files: null, expires_at: null, created_at: iso(16), submissions_count: 0 },
  ],
  file_request_submissions: [],
  activity_log: [],
  notifications: [],
  signals: [
    { id: id('sg'), user_id: UID, service_id: 'cloudbliss', type: 'share_downloaded', severity: 'info',
      title: "Shared file downloaded: 'a.png'", body: 'Someone downloaded your shared file.',
      link: '/dashboard?tab=shared', data: {}, read_at: null, created_at: iso(-0.2) },
    { id: id('sg'), user_id: UID, service_id: 'cloudbliss', type: 'share_viewed', severity: 'info',
      title: "Shared file viewed: 'a.png'", body: 'Someone opened your shared link.',
      link: '/dashboard?tab=shared', data: {}, read_at: null, created_at: iso(-0.4) },
    { id: id('sg'), user_id: UID, service_id: 'cloudbliss', type: 'file_shared', severity: 'info',
      title: 'Share link created', body: 'Your file share link is ready to send.',
      link: '/dashboard?tab=shared', data: {}, read_at: null, created_at: iso(-0.6) },
    { id: id('sg'), user_id: UID, service_id: 'squidveil', type: 'password_changed', severity: 'warning',
      title: 'Password changed', body: 'Your account password was changed from a new device.',
      link: '/security', data: {}, read_at: iso(-25), created_at: iso(26) },
    { id: id('sg'), user_id: UID, service_id: 'cloudbliss', type: 'import_completed', severity: 'info',
      title: 'Import completed', body: '12 files imported from CloudBliss.',
      link: '/dashboard', data: {}, read_at: iso(-70), created_at: iso(72) },
  ],
};

type Mode = 'many' | 'single' | 'maybeSingle';

function rowsFor(table: string, filters: Array<[string, string, any]>) {
  let rows = (TABLE[table] ?? []).slice();
  for (const [op, col, val] of filters) {
    if (op === 'eq') rows = rows.filter((r) => r[col] === val);
    else if (op === 'neq') rows = rows.filter((r) => r[col] !== val);
    else if (op === 'is') rows = rows.filter((r) => (val === null ? r[col] == null : r[col] === val));
    else if (op === 'in') rows = rows.filter((r) => (val as any[]).includes(r[col]));
    else if (op === 'not') rows = rows.filter((r) => r[col] != null);
  }
  return rows;
}

function resolve(table: string, filters: Array<[string, string, any]>, mode: Mode) {
  const rows = rowsFor(table, filters);
  if (mode === 'single') {
    return {
      data: rows[0] ?? null,
      error: rows.length ? null : { message: 'JSON object requested, no rows returned', code: 'PGRST116' },
      count: rows.length,
      status: 200,
      statusText: 'OK',
    };
  }
  if (mode === 'maybeSingle') return { data: rows[0] ?? null, error: null, count: rows.length, status: 200, statusText: 'OK' };
  return { data: rows, error: null, count: rows.length, status: 200, statusText: 'OK' };
}

function builder(table: string) {
  const filters: Array<[string, string, any]> = [];
  let mode: Mode = 'many';

  const api: any = new Proxy(
    {},
    {
      get(_t, prop: string | symbol) {
        if (prop === 'then') {
          return (ok: any, fail: any) => Promise.resolve(resolve(table, filters, mode)).then(ok, fail);
        }
        if (prop === 'catch' || prop === 'finally') return undefined;
        if (prop === 'single') return () => { mode = 'single'; return api; };
        if (prop === 'maybeSingle') return () => { mode = 'maybeSingle'; return api; };
        if (
          prop === 'eq' || prop === 'neq' || prop === 'is' || prop === 'in' || prop === 'not' ||
          prop === 'gt' || prop === 'gte' || prop === 'lt' || prop === 'lte' || prop === 'like' ||
          prop === 'ilike' || prop === 'contains' || prop === 'overlaps'
        ) {
          return (col: string, val: any) => { filters.push([String(prop), col, val]); return api; };
        }
        return () => api;
      },
    },
  );
  return api;
}

const emptyResult = { data: [], error: null, count: 0, status: 200, statusText: 'OK' };

const RPC_RESULT: Record<string, any> = {
  get_storage_stats: { used: 734003200, limit: null, files: 21, folders: 5 },
  permanently_delete_file: true,
  restore_from_trash: true,
  move_to_trash: true,
};


/* Believable bytes per extension so previews can be exercised end to end. */
const SVG_ART = `<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="800">
<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">
<stop offset="0" stop-color="#1d2b24"/><stop offset="1" stop-color="#0b0d0c"/></linearGradient></defs>
<rect width="1200" height="800" fill="url(#g)"/>
<circle cx="420" cy="380" r="210" fill="none" stroke="#86c3a1" stroke-width="3" opacity=".7"/>
<circle cx="760" cy="440" r="130" fill="none" stroke="#e8e7e1" stroke-width="2" opacity=".35"/>
<text x="60" y="720" fill="#e8e7e1" font-family="system-ui" font-size="46" opacity=".8">SquidCloud</text>
</svg>`;

const MD = `# Release notes

The **rework drop** is live. Files open again, transfers are faster, and the
vault can now be unlocked with a passkey.

## What changed

- Books work end to end: reliable catalog, covers, free editions only
- Transfers redesigned in Blackox, our shared design language
- Old files open again — every path uses one encryption format

> Encryption stays client side. Nothing readable ever leaves the device.

| Surface | Status |
| --- | --- |
| Files | shipped |
| Transfers | shipped |
| Vault | shipped |

\`\`\`ts
const vault = await unlockVault({ passkey: true });
console.log(vault.keyBytes.length);
\`\`\`

Inline maths: $E = mc^2$ and a display block:

$$\int_0^1 x^2 dx = \frac{1}{3}$$
`;

const TXT = `Sprint 24 — standup notes

1. Preview modal now renders text, markdown and images with real viewers.
2. Vault passkeys wrap the master key with the WebAuthn PRF output.
3. Context menus are one component, used by every list and grid.

Open questions
- Do we keep the legacy RES54 read path for another release?
- Should sharing default to view-only?

Owner: lamger
Updated: today
`;

const TS_SRC = `import { parseChunkMetadata } from '@/lib/file-metadata';

interface Chunk { repo: string; path: string }

export async function resolveChunks(rows: unknown[]): Promise<Chunk[]> {
  const out: Chunk[] = [];
  for (const row of rows) {
    const meta = parseChunkMetadata(row);
    if (!meta?.chunks) continue;
    for (const c of meta.chunks) out.push({ repo: c.repo ?? 'b2', path: c.path });
  }
  return out;
}
`;

const CSV = `name,type,size,owner
Quarterly report.pdf,application/pdf,2418000,lamger
hero-shot.jpg,image/jpeg,3128000,lamger
README.md,text/markdown,3410,lamger
`;

const devBlob = (path: string): Blob => {
  const ext = (path.split('.').pop() || '').toLowerCase();
  if (ext === 'svg') return new Blob([SVG_ART], { type: 'image/svg+xml' });
  if (ext === 'md') return new Blob([MD], { type: 'text/markdown' });
  if (ext === 'txt' || ext === 'log') return new Blob([TXT], { type: 'text/plain' });
  if (ext === 'ts' || ext === 'js' || ext === 'json' || ext === 'sql' || ext === 'css' || ext === 'html')
    return new Blob([ext === 'json' ? '{\n  "name": "squidcloud",\n  "private": true\n}\n' : TS_SRC], { type: 'text/plain' });
  if (ext === 'csv') return new Blob([CSV], { type: 'text/csv' });
  if (ext === 'png' || ext === 'jpg' || ext === 'jpeg') {
    return new Blob([SVG_ART.replace('image/svg+xml', 'image/svg+xml')], { type: 'image/svg+xml' });
  }
  return new Blob(['dev'], { type: 'application/octet-stream' });
};

export const supabase: any = {
  from: (table: string) => builder(table),
  rpc: async (name: string) => ({ data: RPC_RESULT[name] ?? true, error: null, status: 200, statusText: 'OK' }),
  auth: {
    getUser: async () => ({ data: { user: { id: UID, email: 'lamger@squidcloud.io', user_metadata: { full_name: 'lamger' } } }, error: null }),
    getSession: async () => ({ data: { session: { access_token: 'dev-token', user: { id: UID, email: 'lamger@squidcloud.io' } } }, error: null }),
    onAuthStateChange: () => ({ data: { subscription: { unsubscribe() {} } } }),
    signOut: async () => ({ error: null }),
    setSession: async () => ({ error: null }),
    refreshSession: async () => ({ data: { session: null }, error: null }),
  },
  storage: {
    from: () => ({
      upload: async () => ({ data: { path: 'dev/upload' }, error: null }),
      download: async (path: string) => ({ data: devBlob(path), error: null }),
      remove: async () => ({ data: [], error: null }),
      list: async () => emptyResult,
      getPublicUrl: () => ({ data: { publicUrl: '' } }),
      createSignedUrl: async () => ({ data: { signedUrl: '' }, error: null }),
    }),
    listBuckets: async () => emptyResult,
  },
  channel: () => {
    const ch: any = {
      on: () => ch,
      subscribe: (cb?: any) => { cb?.('SUBSCRIBED'); return ch; },
      unsubscribe: () => ch,
      send: async () => ({ error: null }),
      track: async () => ({ error: null }),
    };
    return ch;
  },
  removeChannel: () => {},
  functions: { invoke: async () => ({ data: null, error: null }) },
};
