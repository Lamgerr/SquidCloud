/**
 * Share helpers for the web build, backed by the Web Share API where the
 * browser offers it. Native share sheets belong to the native shells in
 * `native/`, which call the platform share intent directly.
 */

const webShare = (): typeof navigator.share | undefined =>
  typeof navigator !== 'undefined' && 'share' in navigator ? navigator.share.bind(navigator) : undefined;

const isCancel = (e: unknown): boolean =>
  !!e && typeof e === 'object' && (e as { name?: string }).name === 'AbortError';

export const canShare = async (): Promise<boolean> => {
  try {
    return !!webShare() && navigator.canShare({ url: location.href });
  } catch {
    return false;
  }
};

export const shareLink = async (url: string, title?: string, text?: string): Promise<boolean> => {
  const share = webShare();
  if (!share) return false;
  try {
    await share({ url, title: title || 'Share', text: text || url });
    return true;
  } catch (e) {
    if (!isCancel(e)) console.error('Share failed:', e);
    return false;
  }
};

export const shareFile = async (fileUrl: string, title?: string, text?: string): Promise<boolean> => {
  const share = webShare();
  if (!share) return false;
  try {
    const res = await fetch(fileUrl);
    const blob = await res.blob();
    const file = new File([blob], title || 'shared-file', { type: blob.type || 'application/octet-stream' });
    if (navigator.canShare?.({ files: [file] })) {
      await share({ files: [file], title: title || 'Share File', text: text || 'Check out this file' });
    } else {
      await share({ url: fileUrl, title: title || 'Share File', text: text || 'Check out this file' });
    }
    return true;
  } catch (e) {
    if (!isCancel(e)) console.error('Share failed:', e);
    return false;
  }
};

export const shareText = async (text: string, title?: string): Promise<boolean> => {
  const share = webShare();
  if (!share) return false;
  try {
    await share({ text, title: title || 'Share' });
    return true;
  } catch (e) {
    if (!isCancel(e)) console.error('Share failed:', e);
    return false;
  }
};
