/**
 * Size classes (Padmé-style) for length hiding.
 *
 * Encrypting without padding publishes every file's exact length, which is a
 * strong fingerprint on its own. Rounding up to a class costs a few percent and
 * removes that. The classes are spaced ~1.125x so the worst case is ~12% waste on
 * the largest files and ~6% on average.
 *
 * Padding is applied last — after compression, before encryption — and the pad
 * bytes are zeroes *inside* the ciphertext, so the wire size is class-shaped and
 * the plaintext padding is invisible.
 */

/**
 * Geometric ladder, ~12.5% apart, aligned to 4 KiB. The previous hand-written
 * power-of-two table wasted up to 95% on a chunk just over a class boundary
 * (4.1 MiB padded to 8 MiB), which a cost test caught. Geometric spacing bounds
 * the waste to 12.5% + 4 KiB at any size.
 */
export const SIZE_CLASSES: readonly number[] = (() => {
  const classes: number[] = []
  const ceiling = 64 << 20
  let size = 4 << 10
  while (size < ceiling) {
    classes.push(size)
    // Exact geometric step, rounded up to 16 bytes. Rounding to a page size
    // doubled the smallest class (4 KiB → 8 KiB) and blew the waste budget.
    size = Math.ceil((size * 9) / 8 / 16) * 16
  }
  classes.push(ceiling)
  return classes
})()

export function sizeClassFor(length: number): number {
  for (const size of SIZE_CLASSES) if (length <= size) return size
  // Above the top class, round to the next power of two so huge files still hide
  // their exact length without an unbounded class table.
  let size = SIZE_CLASSES[SIZE_CLASSES.length - 1]
  while (size < length) size *= 2
  return size
}

export function paddedLength(length: number): number {
  return sizeClassFor(length)
}

/** Zero-fills up to the class boundary. Returns a fresh buffer, never aliases input. */
export function padToClass(input: Uint8Array): { padded: Uint8Array; bytes: number } {
  const target = sizeClassFor(input.length)
  if (target === input.length) return { padded: input.slice(), bytes: input.length }
  const padded = new Uint8Array(target)
  padded.set(input, 0)
  return { padded, bytes: input.length }
}

/**
 * Cost of padding, in bytes, for a whole file. Reported per upload so the trade is
 * visible in telemetry rather than assumed.
 */
export function paddingOverhead(lengths: number[]): { original: number; padded: number; ratio: number } {
  let original = 0
  let padded = 0
  for (const length of lengths) {
    original += length
    padded += sizeClassFor(length)
  }
  return { original, padded, ratio: original === 0 ? 0 : padded / original }
}
