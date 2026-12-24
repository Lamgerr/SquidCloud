import React, { useSyncExternalStore } from 'react';

/**
 * File-type icon theme for the My Files browser.
 *
 * One squircle-ish folder and one paper-and-fold document per file type, tinted
 * by a palette (the Pebble colour variants). Icons are drawn here as original
 * vectors — the upstream Pebble icon theme is GPL-3.0 and cannot be bundled
 * into this product — but the palette names and the visual language match it,
 * and every glyph lives in `EMBLEMS`, so real assets can be dropped in later
 * without touching the pages.
 */

export type PaletteKey =
  | 'slate' | 'blue' | 'green' | 'orange' | 'pink'
  | 'purple' | 'red' | 'teal' | 'yellow';

export interface Palette {
  key: PaletteKey;
  label: string;
  /** folder body / file fold */
  base: string;
  /** folder back panel */
  deep: string;
  /** top highlight */
  light: string;
  /** folded corner of a document */
  fold: string;
}

export const PALETTES: Record<PaletteKey, Palette> = {
  slate: { key: 'slate', label: 'Pebble Slate', base: '#8E8E93', deep: '#636366', light: '#AEAEB2', fold: '#C7C7CC' },
  blue: { key: 'blue', label: 'Pebble Blue', base: '#3B82F6', deep: '#1D4ED8', light: '#93C5FD', fold: '#93C5FD' },
  green: { key: 'green', label: 'Pebble Green', base: '#22A06B', deep: '#15803D', light: '#86EFAC', fold: '#86EFAC' },
  orange: { key: 'orange', label: 'Pebble Orange', base: '#F97316', deep: '#C2410C', light: '#FDBA74', fold: '#FDBA74' },
  pink: { key: 'pink', label: 'Pebble Pink', base: '#EC4899', deep: '#BE185D', light: '#F9A8D4', fold: '#F9A8D4' },
  purple: { key: 'purple', label: 'Pebble Purple', base: '#8B5CF6', deep: '#6D28D9', light: '#C4B5FD', fold: '#C4B5FD' },
  red: { key: 'red', label: 'Pebble Red', base: '#EF4444', deep: '#B91C1C', light: '#FCA5A5', fold: '#FCA5A5' },
  teal: { key: 'teal', label: 'Pebble Teal', base: '#14B8A6', deep: '#0F766E', light: '#5EEAD4', fold: '#5EEAD4' },
  yellow: { key: 'yellow', label: 'Pebble Yellow', base: '#EAB308', deep: '#A16207', light: '#FDE047', fold: '#FDE047' },
};

export const PALETTE_ORDER: PaletteKey[] = [
  'slate', 'blue', 'green', 'orange', 'pink', 'purple', 'red', 'teal', 'yellow',
];

export const DEFAULT_PALETTE: PaletteKey = 'slate';

/* ── Persisted choice ─────────────────────────────────────── */

const STORAGE_KEY = 'sq.ui.fileIcons';
const EVENT = 'sq:file-icons';

const isPalette = (v: string | null): v is PaletteKey => !!v && v in PALETTES;

function read(): PaletteKey {
  try {
    const v = localStorage.getItem(STORAGE_KEY);
    if (isPalette(v)) return v;
  } catch { /* private mode */ }
  return DEFAULT_PALETTE;
}

let current: PaletteKey = read();
const listeners = new Set<() => void>();

function emit() {
  listeners.forEach((l) => l());
}

function sync() {
  const next = read();
  if (next !== current) {
    current = next;
    emit();
  }
}

export function setIconTheme(key: PaletteKey) {
  current = key;
  try { localStorage.setItem(STORAGE_KEY, key); } catch { /* private mode */ }
  emit();
}

export function useIconTheme(): Palette {
  const key = useSyncExternalStore(
    (cb) => {
      listeners.add(cb);
      window.addEventListener(EVENT, cb);
      window.addEventListener('storage', sync);
      return () => {
        listeners.delete(cb);
        window.removeEventListener(EVENT, cb);
        window.removeEventListener('storage', sync);
      };
    },
    () => current,
    () => DEFAULT_PALETTE,
  );
  return PALETTES[key] ?? PALETTES[DEFAULT_PALETTE];
}

/* ── File types ───────────────────────────────────────────── */

export type FileKind =
  | 'folder' | 'pdf' | 'doc' | 'sheet' | 'slides' | 'csv' | 'text' | 'markdown'
  | 'json' | 'code' | 'image' | 'design' | 'video' | 'audio' | 'archive'
  | 'font' | 'database' | 'app' | 'email' | 'calendar' | 'key' | 'model'
  | 'map' | 'link' | 'file';

const BY_EXT: Record<string, FileKind> = {
  pdf: 'pdf',
  doc: 'doc', docx: 'doc', odt: 'doc', rtf: 'doc', pages: 'doc',
  xls: 'sheet', xlsx: 'sheet', ods: 'sheet', numbers: 'sheet',
  ppt: 'slides', pptx: 'slides', odp: 'slides', key: 'slides',
  csv: 'csv', tsv: 'csv',
  txt: 'text', log: 'text',
  md: 'markdown', mdx: 'markdown',
  json: 'json', jsonc: 'json',
  js: 'code', mjs: 'code', cjs: 'code', ts: 'code', tsx: 'code', jsx: 'code',
  py: 'code', rb: 'code', go: 'code', rs: 'code', java: 'code', kt: 'code',
  c: 'code', h: 'code', cpp: 'code', cc: 'code', hpp: 'code', cs: 'code',
  php: 'code', sh: 'code', bash: 'code', zsh: 'code', sql: 'code',
  html: 'code', htm: 'code', css: 'code', scss: 'code', less: 'code',
  vue: 'code', svelte: 'code', swift: 'code', dart: 'code', lua: 'code',
  xml: 'code', yml: 'code', yaml: 'code', toml: 'code', ini: 'code',
  conf: 'code', env: 'code', gradle: 'code', make: 'code',
  jpg: 'image', jpeg: 'image', png: 'image', gif: 'image', webp: 'image',
  bmp: 'image', tif: 'image', tiff: 'image', heic: 'image', avif: 'image',
  svg: 'image', ico: 'image', raw: 'image',
  psd: 'design', ai: 'design', fig: 'design', sketch: 'design', xd: 'design',
  indd: 'design', afdesign: 'design', blend: 'design',
  mp4: 'video', mov: 'video', avi: 'video', mkv: 'video', webm: 'video',
  m4v: 'video', flv: 'video', wmv: 'video', mpg: 'video', mpeg: 'video',
  mp3: 'audio', wav: 'audio', flac: 'audio', aac: 'audio', ogg: 'audio',
  m4a: 'audio', aiff: 'audio', opus: 'audio', wma: 'audio',
  zip: 'archive', rar: 'archive', '7z': 'archive', tar: 'archive', gz: 'archive',
  tgz: 'archive', bz2: 'archive', xz: 'archive', iso: 'archive',
  ttf: 'font', otf: 'font', woff: 'font', woff2: 'font', eot: 'font',
  db: 'database', sqlite: 'database', sqlite3: 'database', mdb: 'database',
  accdb: 'database',
  exe: 'app', msi: 'app', apk: 'app', deb: 'app', rpm: 'app', appimage: 'app', dmg: 'app',
  eml: 'email', msg: 'email', mbox: 'email',
  ics: 'calendar', vcf: 'calendar',
  pem: 'key', p12: 'key', pfx: 'key', cer: 'key', crt: 'key', asc: 'key',
  obj: 'model', fbx: 'model', stl: 'model', gltf: 'model', glb: 'model',
  '3ds': 'model', dae: 'model',
  gpx: 'map', kml: 'map', kmz: 'map', geojson: 'map',
  url: 'link', webloc: 'link', lnk: 'link',
};

const BY_MIME: Array<[RegExp, FileKind]> = [
  [/^image\/svg/, 'image'],
  [/^image\//, 'image'],
  [/^video\//, 'video'],
  [/^audio\//, 'audio'],
  [/^font\//, 'font'],
  [/pdf/, 'pdf'],
  [/msword|wordprocessing|opendocument\.text/, 'doc'],
  [/ms-excel|spreadsheet|csv/, 'sheet'],
  [/ms-powerpoint|presentation/, 'slides'],
  [/zip|compressed|archive|x-tar|x-7z|x-rar/, 'archive'],
  [/json/, 'json'],
  [/markdown/, 'markdown'],
  [/^text\/csv/, 'csv'],
  [/^text\//, 'text'],
];

export function fileKind(name: string, mime?: string | null): FileKind {
  const ext = name.includes('.') ? name.split('.').pop()!.toLowerCase() : '';
  if (ext && BY_EXT[ext]) return BY_EXT[ext];
  if (mime) {
    for (const [re, kind] of BY_MIME) if (re.test(mime)) return kind;
  }
  return 'file';
}

export const KIND_COLOR: Record<FileKind, string> = {
  folder: '#8E8E93',
  pdf: '#E5484D',
  doc: '#2F6FED',
  sheet: '#1F9D55',
  slides: '#F76B15',
  csv: '#12A594',
  text: '#7C7C82',
  markdown: '#6E56CF',
  json: '#C99A06',
  code: '#0B7285',
  image: '#8E4EC6',
  design: '#D6409F',
  video: '#E93D82',
  audio: '#F5A524',
  archive: '#A1704A',
  font: '#7048E8',
  database: '#1098AD',
  app: '#495057',
  email: '#3E63DD',
  calendar: '#E8590C',
  key: '#C9A227',
  model: '#5C7CFA',
  map: '#2B8A3E',
  link: '#4C6EF5',
  file: '#868E96',
};

/** Emblems are drawn in a 24×24 box translated to (12,19) on the 48 canvas. */
const Stroke: React.FC<{
  color?: string; children: React.ReactNode; fill?: string; stroke?: string;
}> = ({ color, children, fill = 'none', stroke }) => (
  <g
    transform="translate(12 19)"
    fill={fill}
    stroke={stroke ?? color}
    strokeWidth="2"
    strokeLinecap="round"
    strokeLinejoin="round"
  >
    {children}
  </g>
);

const EMBLEMS: Record<FileKind, (color: string) => React.ReactNode> = {
  folder: () => null,
  pdf: (c) => (
    <g transform="translate(12 19)">
      <path d="M4 1.5h9l5 5v16H4z" fill={c} />
      <path d="M8 10.5h6M8 15h6M8 19.5h4" stroke="#fff" strokeWidth="1.8" strokeLinecap="round" />
    </g>
  ),
  doc: (c) => (
    <Stroke color={c}>
      <path d="M3 4h18M3 10.5h18M3 17h11" />
      <path d="M3 4h18" strokeWidth="3" />
    </Stroke>
  ),
  sheet: (c) => (
    <Stroke color={c}>
      <path d="M3 4h18v16H3zM3 9.3h18M3 14.6h18M9 4v16M15 4v16" strokeWidth="1.8" />
    </Stroke>
  ),
  slides: (c) => (
    <Stroke fill={c} stroke="none">
      <rect x="3" y="13" width="4.5" height="7" rx="1" />
      <rect x="9.8" y="9" width="4.5" height="11" rx="1" />
      <rect x="16.6" y="4" width="4.5" height="16" rx="1" />
    </Stroke>
  ),
  csv: (c) => (
    <Stroke color={c}>
      <path d="M3 4h18v16H3zM3 11.3h18M11 4v16" strokeWidth="1.8" />
      <circle cx="16.5" cy="16" r="1.6" fill={c} stroke="none" />
    </Stroke>
  ),
  text: (c) => (
    <Stroke color={c}>
      <path d="M4 5h16M4 11h16M4 17h9" />
    </Stroke>
  ),
  markdown: (c) => (
    <Stroke color={c}>
      <rect x="2.5" y="6" width="19" height="12" rx="3" strokeWidth="1.8" />
      <path d="M6 15V9l3 3 3-3v6M17 9v6M14.5 13L17 15.5 19.5 13" strokeWidth="1.7" />
    </Stroke>
  ),
  json: (c) => (
    <Stroke color={c}>
      <path d="M9.5 3c-2.5 0-2.5 2-2.5 4s0 3.2-3 4.5c3 1.3 3 2.5 3 4.5s0 4 2.5 4" />
      <path d="M14.5 3c2.5 0 2.5 2 2.5 4s0 3.2 3 4.5c-3 1.3-3 2.5-3 4.5s0 4-2.5 4" />
    </Stroke>
  ),
  code: (c) => (
    <Stroke color={c}>
      <path d="M9 5L3 12l6 7M15 5l6 7-6 7" />
    </Stroke>
  ),
  image: (c) => (
    <Stroke color={c}>
      <rect x="2.5" y="4.5" width="19" height="15" rx="3" strokeWidth="1.8" />
      <circle cx="8" cy="10" r="1.9" fill={c} stroke="none" />
      <path d="M4.5 18l5.5-6 4 4 2.5-2.5 3 3.5" strokeWidth="1.8" />
    </Stroke>
  ),
  design: (c) => (
    <Stroke color={c}>
      <path d="M12 2.5l7.5 8-7.5 11-7.5-11z" />
      <path d="M12 2.5v19" strokeWidth="1.5" />
      <circle cx="12" cy="12" r="2.2" fill={c} stroke="none" />
    </Stroke>
  ),
  video: (c) => (
    <Stroke color={c}>
      <rect x="2.5" y="4.5" width="19" height="15" rx="3" strokeWidth="1.8" />
      <path d="M10 9l6 3-6 3z" fill={c} stroke="none" />
    </Stroke>
  ),
  audio: (c) => (
    <Stroke color={c}>
      <path d="M9.5 17V6.5l9-2v10" />
      <circle cx="7" cy="17.5" r="2.8" fill={c} stroke="none" />
      <circle cx="16" cy="15.5" r="2.8" fill={c} stroke="none" />
    </Stroke>
  ),
  archive: (c) => (
    <Stroke color={c}>
      <rect x="4" y="3" width="16" height="18" rx="2.5" strokeWidth="1.8" />
      <path d="M12 3v4M12 9v2.5M12 14v2" />
      <rect x="9.8" y="16.5" width="4.4" height="3.2" rx="1" fill={c} stroke="none" />
    </Stroke>
  ),
  font: (c) => (
    <Stroke color={c}>
      <path d="M5.5 19L12 4l6.5 15M8.5 14h7" />
    </Stroke>
  ),
  database: (c) => (
    <Stroke color={c}>
      <ellipse cx="12" cy="6.5" rx="8" ry="3.2" />
      <path d="M4 6.5v11c0 1.8 3.6 3.2 8 3.2s8-1.4 8-3.2v-11" />
      <path d="M4 12c0 1.8 3.6 3.2 8 3.2s8-1.4 8-3.2" strokeWidth="1.5" />
    </Stroke>
  ),
  app: (c) => (
    <Stroke color={c}>
      <rect x="3" y="3" width="18" height="18" rx="5" strokeWidth="1.8" />
      <circle cx="8.5" cy="8.5" r="1.8" fill={c} stroke="none" />
      <circle cx="15.5" cy="8.5" r="1.8" fill={c} stroke="none" />
      <circle cx="8.5" cy="15.5" r="1.8" fill={c} stroke="none" />
      <circle cx="15.5" cy="15.5" r="1.8" fill={c} stroke="none" />
    </Stroke>
  ),
  email: (c) => (
    <Stroke color={c}>
      <rect x="2.5" y="5" width="19" height="14" rx="3" strokeWidth="1.8" />
      <path d="M3.5 7l8.5 6 8.5-6" strokeWidth="1.8" />
    </Stroke>
  ),
  calendar: (c) => (
    <Stroke color={c}>
      <rect x="3" y="5" width="18" height="16" rx="3" strokeWidth="1.8" />
      <path d="M3 10h18M8 3v4M16 3v4" />
    </Stroke>
  ),
  key: (c) => (
    <Stroke color={c}>
      <circle cx="8" cy="16" r="3.6" />
      <path d="M10.6 13.4L20 4M15.5 4.5l4 4M13 7l3.5 3.5" />
    </Stroke>
  ),
  model: (c) => (
    <Stroke color={c}>
      <path d="M12 2.5l8.5 4.8v9.4L12 21.5 3.5 16.7V7.3z" strokeWidth="1.8" />
      <path d="M12 2.5v19M3.5 7.3L12 12l8.5-4.7" strokeWidth="1.5" />
    </Stroke>
  ),
  map: (c) => (
    <Stroke color={c}>
      <path d="M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2z" strokeWidth="1.8" />
      <path d="M9 4v14M15 6v14" strokeWidth="1.5" />
    </Stroke>
  ),
  link: (c) => (
    <Stroke color={c}>
      <path d="M9.5 12h5M10.5 8H8a4 4 0 000 8h2.5M13.5 8H16a4 4 0 010 8h-2.5" />
    </Stroke>
  ),
  file: (c) => (
    <Stroke color={c}>
      <path d="M5 3h8l5 5v14H5z" />
      <path d="M13 3v5h5" strokeWidth="1.5" />
    </Stroke>
  ),
};

/* ── Icons ────────────────────────────────────────────────── */

export const FolderIcon: React.FC<{ size: number; palette: Palette; className?: string }> = ({ size, palette, className }) => (
  <svg width={size} height={size} viewBox="0 0 48 48" aria-hidden="true" focusable="false" className={className} style={{ flex: 'none' }}>
    <path
      d="M3 15.5A5.5 5.5 0 018.5 10h9.1c1.6 0 3.1.65 4.2 1.8l2 2.2H39.5a5.5 5.5 0 015.5 5.5v18a5.5 5.5 0 01-5.5 5.5h-31A5.5 5.5 0 013 37.5z"
      fill={palette.deep}
    />
    <path d="M3 21h42v16.5A5.5 5.5 0 0139.5 43h-31A5.5 5.5 0 013 37.5z" fill={palette.base} />
    <path d="M3 21h42v3.4H3z" fill={palette.light} opacity="0.55" />
  </svg>
);

export const FileTypeIcon: React.FC<{ size: number; kind: FileKind; palette: Palette; className?: string }> = ({
  size, kind, palette, className,
}) => {
  const color = KIND_COLOR[kind] ?? KIND_COLOR.file;
  return (
    <svg width={size} height={size} viewBox="0 0 48 48" aria-hidden="true" focusable="false" className={className} style={{ flex: 'none' }}>
      <path
        d="M11.5 4h16.2L40 16.3V41a3 3 0 01-3 3H11.5a3 3 0 01-3-3V7a3 3 0 013-3z"
        fill="#F4F4F6"
      />
      <path d="M11.5 4h16.2L40 16.3V41a3 3 0 01-3 3H11.5a3 3 0 01-3-3V7a3 3 0 013-3z" fill={palette.base} opacity="0.08" />
      <path d="M27.7 4L40 16.3h-9.3a3 3 0 01-3-3z" fill={palette.fold} />
      {EMBLEMS[kind]?.(color)}
    </svg>
  );
};

/** One icon per entry, so pages do not branch on folder-vs-file. */
export const EntryIcon: React.FC<{
  size: number; name: string; mime?: string | null; isFolder: boolean; className?: string;
}> = ({ size, name, mime, isFolder, className }) => {
  const palette = useIconTheme();
  return isFolder
    ? <FolderIcon size={size} palette={palette} className={className} />
    : <FileTypeIcon size={size} kind={fileKind(name, mime)} palette={palette} className={className} />;
};
