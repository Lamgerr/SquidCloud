/**
 * Platform shim for the web build.
 *
 * SquidCloud no longer ships a Capacitor shell: the native apps live in
 * `native/` (Compose Multiplatform UI, universal TS backend) and have their
 * own platform layer (haptics, status bar, splash). This module keeps the
 * old exported surface so existing web callers keep compiling, backed by
 * plain web APIs. Everything here is a no-op or a browser fallback — the
 * web app is the only thing this code runs in.
 */

export const isNativePlatform = (): boolean => false;

export const getPlatform = (): string => {
  if (typeof navigator === 'undefined') return 'web';
  const ua = navigator.userAgent;
  if (/Android/i.test(ua)) return 'android';
  if (/iPhone|iPad|iPod/i.test(ua)) return 'ios';
  return 'web';
};

export const initMobileApp = async (): Promise<void> => {
  // Web build: nothing to hide or restyle. Native shells own their chrome.
};

const vibrate = (pattern: number | number[]): void => {
  try {
    navigator.vibrate?.(pattern);
  } catch {
    // unsupported — ignore
  }
};

export const haptics = {
  light: async (): Promise<void> => vibrate(10),
  medium: async (): Promise<void> => vibrate(20),
  heavy: async (): Promise<void> => vibrate(40),
  vibrate: async (duration: number = 300): Promise<void> => vibrate(duration),
  selection: async (): Promise<void> => vibrate(5),
};

export const statusBar = {
  setStyle: async (_style: 'light' | 'dark'): Promise<void> => {},
  setBackgroundColor: async (_color: string): Promise<void> => {},
  show: async (): Promise<void> => {},
  hide: async (): Promise<void> => {},
};

export const splashScreen = {
  show: async (): Promise<void> => {},
  hide: async (): Promise<void> => {},
};
