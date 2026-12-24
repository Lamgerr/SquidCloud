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
  /** folder body, document body bottom */
  base: string;
  /** folder tab, document fold */
  deep: string;
  /** top of the vertical body gradient */
  light: string;
  /** emblem colour on this body */
  ink: string;
}

export const PALETTES: Record<PaletteKey, Palette> = {
  slate:  { key: 'slate',  label: 'Pebble Slate',  base: '#BCBFC0', deep: '#5C6164', light: '#DADDDE', ink: '#4A4E50' },
  blue:   { key: 'blue',   label: 'Pebble Blue',   base: '#3584E4', deep: '#1A5FB4', light: '#A4CAEE', ink: '#FFFFFF' },
  green:  { key: 'green',  label: 'Pebble Green',  base: '#2EC27E', deep: '#26A269', light: '#8FF0A4', ink: '#0C4A30' },
  orange: { key: 'orange', label: 'Pebble Orange', base: '#FF7800', deep: '#C64600', light: '#FFBE6F', ink: '#5B2F00' },
  pink:   { key: 'pink',   label: 'Pebble Pink',   base: '#CB619F', deep: '#9C3D74', light: '#DD8ABA', ink: '#FFFFFF' },
  purple: { key: 'purple', label: 'Pebble Purple', base: '#C061CB', deep: '#613583', light: '#DC8ADD', ink: '#FFFFFF' },
  red:    { key: 'red',    label: 'Pebble Red',    base: '#E01B24', deep: '#A51D2D', light: '#F66151', ink: '#FFFFFF' },
  teal:   { key: 'teal',   label: 'Pebble Teal',   base: '#17AFAF', deep: '#138282', light: '#99F1F1', ink: '#0B4D4D' },
  yellow: { key: 'yellow', label: 'Pebble Yellow', base: '#F6C42D', deep: '#CD9C09', light: '#FAE38F', ink: '#5A4300' },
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

const mix = (a: string, b: string, t: number): string => {
  const parse = (h: string) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16));
  const [r1, g1, b1] = parse(a);
  const [r2, g2, b2] = parse(b);
  const c = (x: number, y: number) => Math.round(x + (y - x) * t).toString(16).padStart(2, '0');
  return `#${c(r1, r2)}${c(g1, g2)}${c(b1, b2)}`;
};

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

/** Emblems are drawn in a 24×24 box translated to (20,20) on the 64 canvas. */
const Stroke: React.FC<{
  color?: string; children: React.ReactNode; fill?: string; stroke?: string;
}> = ({ color, children, fill = 'none', stroke }) => (
  <g
    transform="translate(20 20)"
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
    <Stroke color={c}>
      <path d="M5 2.5h10.5L19 6v15.5H5z" strokeWidth="1.9" />
      <path d="M8.5 10.5h7M8.5 15h7M8.5 19.5h4" strokeWidth="1.9" />
    </Stroke>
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
  <img
    src={`/icons/pebble/folder-${palette.key}.svg`}
    width={size}
    height={size}
    alt=""
    draggable={false}
    className={className}
    style={{ flex: 'none', display: 'block' }}
  />
);

/** Relative luminance, so the emblem stays legible on pale sheets. */
const luminance = (hex: string): number => {
  const [r, g, b] = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};

const SHEET = 'M19 5.5h16.5L49 18.5v36a4 4 0 0 1-4 4H19a4 4 0 0 1-4-4v-45a4 4 0 0 1 4-4z';
const FOLD = 'M35.5 5.5L49 18.5H39.5a4 4 0 0 1-4-4z';

/**
 * Documents are cut from the same stock as the folders: a glossy body with a
 * top-lit gradient, a folded corner and a soft inner shadow. The body takes the
 * file type's colour so a sheet is recognisable at 28px in the list view, and
 * the emblem is knocked out in whichever ink reads against it.
 */
export const FileTypeIcon: React.FC<{ size: number; kind: FileKind; className?: string }> = ({
  size, kind, className,
}) => {
  const key = kind === 'folder' ? 'file' : kind;
  const base = KIND_COLOR[key] ?? KIND_COLOR.file;
  const gid = `df-sheet-${key}`;
  const sid = `df-sheet-shade-${key}`;
  const ink = luminance(base) > 0.56 ? mix(base, '#000000', 0.74) : '#ffffff';
  return (
    <svg width={size} height={size} viewBox="0 0 64 64" aria-hidden="true" focusable="false" className={className} style={{ flex: 'none' }}>
      <defs>
        <linearGradient id={gid} x1="0" y1="0" x2="0.28" y2="1">
          <stop offset="0" stopColor={mix('#ffffff', base, 0.52)} />
          <stop offset="0.52" stopColor={mix('#ffffff', base, 0.12)} />
          <stop offset="1" stopColor={base} />
        </linearGradient>
        <linearGradient id={sid} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0.5" stopColor="rgba(0,0,0,0)" />
          <stop offset="1" stopColor="rgba(0,0,0,.24)" />
        </linearGradient>
      </defs>
      {/* the folder art fills its box more than a sheet does, so scale the whole
          sheet about the centre to keep list rows optically balanced */}
      <g transform="translate(32 32) scale(1.1) translate(-32 -32)">
        <path d={SHEET} fill={`url(#${gid})`} />
        <path d={SHEET} fill={`url(#${sid})`} />
        <path d={SHEET} fill="none" stroke={mix(base, '#000000', 0.22)} strokeWidth="1" />
        <path d={FOLD} fill={mix(base, '#000000', 0.34)} />
        <path d="M17 6.6h16" stroke="rgba(255,255,255,.55)" strokeWidth="1.4" strokeLinecap="round" />
        {EMBLEMS[key]?.(ink)}
      </g>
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
    : <FileTypeIcon size={size} kind={fileKind(name, mime)} className={className} />;
};
