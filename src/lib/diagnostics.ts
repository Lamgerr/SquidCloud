/**
 * Diagnostics ring buffers for bug reports. Installed once at boot, kept small
 * on purpose: a report should carry the last few seconds of trouble, not a
 * transcript of the whole session.
 */

export interface ConsoleEntry {
  level: 'error' | 'warn';
  message: string;
  at: string;
}

export interface NetworkEntry {
  method: string;
  url: string;
  status: number | null;
  ms: number;
  at: string;
  error?: string;
}

export interface DiagnosticsSnapshot {
  capturedAt: string;
  route: string;
  build: string | null;
  console: ConsoleEntry[];
  network: NetworkEntry[];
  device: Record<string, unknown>;
}

const CONSOLE_LIMIT = 40;
const NETWORK_LIMIT = 60;
const MESSAGE_LIMIT = 300;
const URL_LIMIT = 180;

const consoleBuffer: ConsoleEntry[] = [];
const networkBuffer: NetworkEntry[] = [];
let installed = false;

/* Query strings can carry tokens and keys, so only the path is kept. */
function safeUrl(raw: string): string {
  try {
    const url = new URL(raw, window.location.origin);
    const path = url.origin === window.location.origin ? url.pathname : `${url.origin}${url.pathname}`;
    const params = [...url.searchParams.keys()];
    return `${path}${params.length ? `?${params.join(',')}` : ''}`.slice(0, URL_LIMIT);
  } catch {
    return String(raw).split('?')[0].slice(0, URL_LIMIT);
  }
}

function clip(value: unknown, limit = MESSAGE_LIMIT): string {
  const text = typeof value === 'string' ? value : (() => {
    try {
      return JSON.stringify(value);
    } catch {
      return String(value);
    }
  })();
  return text.replace(/\s+/g, ' ').trim().slice(0, limit);
}

function pushConsole(level: ConsoleEntry['level'], parts: unknown[]) {
  const message = parts.map((part) => (part instanceof Error ? `${part.name}: ${part.message}` : clip(part))).join(' ');
  if (!message) return;
  consoleBuffer.push({ level, message: message.slice(0, MESSAGE_LIMIT), at: new Date().toISOString() });
  if (consoleBuffer.length > CONSOLE_LIMIT) consoleBuffer.splice(0, consoleBuffer.length - CONSOLE_LIMIT);
}

function pushNetwork(entry: NetworkEntry) {
  networkBuffer.push(entry);
  if (networkBuffer.length > NETWORK_LIMIT) networkBuffer.splice(0, networkBuffer.length - NETWORK_LIMIT);
}

function deviceInfo(): Record<string, unknown> {
  const nav = navigator as Navigator & {
    deviceMemory?: number;
    connection?: { effectiveType?: string; downlink?: number; rtt?: number };
  };
  return {
    userAgent: nav.userAgent.slice(0, 240),
    platform: nav.platform || 'unknown',
    language: nav.language,
    languages: (nav.languages || []).slice(0, 5).join(','),
    timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
    screen: `${window.screen.width}x${window.screen.height} @${window.devicePixelRatio}x`,
    viewport: `${window.innerWidth}x${window.innerHeight}`,
    colorScheme: window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light',
    reducedMotion: window.matchMedia?.('(prefers-reduced-motion: reduce)').matches,
    cores: nav.hardwareConcurrency ?? null,
    memoryGb: nav.deviceMemory ?? null,
    connection: nav.connection?.effectiveType ?? null,
    online: nav.onLine,
    cookiesEnabled: nav.cookieEnabled,
    referrer: document.referrer ? safeUrl(document.referrer) : null,
    visibility: document.visibilityState,
    standalone: window.matchMedia?.('(display-mode: standalone)').matches,
  };
}

async function buildVersion(): Promise<string | null> {
  try {
    const res = await fetch('/version.json', { cache: 'no-store' });
    if (!res.ok) return null;
    const data = await res.json();
    return typeof data?.version === 'string' ? data.version : null;
  } catch {
    return null;
  }
}

export function startDiagnostics(): void {
  if (installed || typeof window === 'undefined') return;
  installed = true;

  for (const level of ['error', 'warn'] as const) {
    const original = console[level].bind(console);
    console[level] = (...args: unknown[]) => {
      pushConsole(level, args);
      original(...args);
    };
  }

  window.addEventListener('error', (event) => {
    pushConsole('error', [`uncaught ${event.message}`, `${event.filename}:${event.lineno}`]);
  });
  window.addEventListener('unhandledrejection', (event) => {
    const reason = event.reason instanceof Error ? `${event.reason.name}: ${event.reason.message}` : event.reason;
    pushConsole('error', ['unhandled rejection', reason]);
  });

  const originalFetch = window.fetch?.bind(window);
  if (originalFetch) {
    window.fetch = async (input: RequestInfo | URL, init?: RequestInit) => {
      const started = performance.now();
      const method = (init?.method || (input instanceof Request ? input.method : 'GET')).toUpperCase();
      const url = safeUrl(typeof input === 'string' ? input : input instanceof URL ? input.href : input.url);
      try {
        const response = await originalFetch(input, init);
        if (!response.ok || response.status >= 400) {
          pushNetwork({ method, url, status: response.status, ms: Math.round(performance.now() - started), at: new Date().toISOString() });
        }
        return response;
      } catch (error) {
        pushNetwork({
          method,
          url,
          status: null,
          ms: Math.round(performance.now() - started),
          at: new Date().toISOString(),
          error: clip(error instanceof Error ? error.message : error, 120),
        });
        throw error;
      }
    };
  }
}

export async function collectDiagnostics(): Promise<DiagnosticsSnapshot> {
  return {
    capturedAt: new Date().toISOString(),
    route: `${window.location.pathname}${window.location.search}`.slice(0, 300),
    build: await buildVersion(),
    console: consoleBuffer.slice(-CONSOLE_LIMIT),
    network: networkBuffer.slice(-NETWORK_LIMIT),
    device: deviceInfo(),
  };
}

export function diagnosticsSummary(snapshot: DiagnosticsSnapshot): string {
  const errors = snapshot.console.filter((entry) => entry.level === 'error').length;
  const failed = snapshot.network.length;
  return `${errors} console error${errors === 1 ? '' : 's'} · ${failed} failed request${failed === 1 ? '' : 's'} · device info`;
}
