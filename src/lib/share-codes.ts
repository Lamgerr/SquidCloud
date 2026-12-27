// Access codes for share links. 12 characters from a 31-symbol alphabet is
// ~59 bits: far past guessable even without the attempt caps the server
// enforces. Avoids look-alike characters so codes survive being read aloud.
export const MIN_ACCESS_CODE_LENGTH = 10;
const ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';

export function generateAccessCode(length = 12): string {
  const out: string[] = [];
  const limit = 256 - (256 % ALPHABET.length);
  while (out.length < length) {
    const bytes = crypto.getRandomValues(new Uint8Array(length * 2));
    for (const byte of bytes) {
      if (byte >= limit) continue;
      out.push(ALPHABET[byte % ALPHABET.length]);
      if (out.length === length) break;
    }
  }
  return out.join('');
}

export interface AccessCodeStrength {
  bits: number;
  label: 'too short' | 'weak' | 'fair' | 'strong';
  acceptable: boolean;
}

export function assessAccessCode(code: string): AccessCodeStrength {
  const value = code.trim();
  const digitsOnly = /^[0-9]+$/.test(value);
  const pool = digitsOnly
    ? 10
    : /^[a-z0-9]+$/i.test(value)
      ? 36
      : 62;
  const bits = value.length === 0 ? 0 : Math.round(value.length * Math.log2(pool));
  const acceptable = value.length >= MIN_ACCESS_CODE_LENGTH && !digitsOnly && bits >= 45;
  const label: AccessCodeStrength['label'] = !acceptable
    ? value.length < MIN_ACCESS_CODE_LENGTH ? 'too short' : 'weak'
    : bits >= 60 ? 'strong' : 'fair';
  return { bits, label, acceptable };
}
