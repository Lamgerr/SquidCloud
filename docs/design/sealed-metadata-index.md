# Sealed metadata index

Replaces server-readable file metadata (`files.name`, `type`, `size`,
`parent_folder`, `tags`) with a client-owned, append-only encrypted index.

## What the server sees now

`public.files` holds 36 columns, and the first five carry the filename, MIME
type, byte size, folder path and user tags in plaintext. Any operator, any
support query, any backup dump reads every filename in the product. Zero
knowledge covers file content, not what the files are called.

## What the server sees after

Rows in `meta_segments` are opaque ciphertext with a keyed root hash:

```
epoch | root (HMAC) | prev_root | iv | payload (AES-GCM) | created_at
```

No name, no MIME type, no folder, no size, no blind index, no frequency hint.
The blob is padded to 4 KiB blocks so byte length does not narrow down entry
count either.

The server does enforce one property it can check without reading anything:
per user the chain is linear. A trigger rejects an append whose epoch is not
`head.epoch + 1` or whose `prev_root` is not `head.root`. Two devices cannot
fork the index, even maliciously, and a dishonest client cannot reinvent
history through the API.

## Chain and verification

```
root_n = HMAC(macKey, "seg|2|epoch|prev_root|iv|ciphertext")
```

`macKey` never leaves the device. The server can withhold segments, but it
cannot mint, alter, reorder or splice them without the HMAC failing. The client
pins `{ epoch, root }` locally after every commit and verifies on open:

| Server behaviour | Client result |
| --- | --- |
| returns an older epoch than pinned | `rollback` |
| same epoch, different root | `fork` |
| missing epoch in range | `gap` |
| altered ciphertext or header | `tamper` |

Rollback detection is what makes this different from "encrypted column": a
restored backup or a malicious operator rolling the table back is visible, not
silent.

## Keys

`HKDF-SHA256(master, salt="squidcloud-meta-index-v1", info="aes"|"mac")` yields
two non-extractable keys. The index key is purpose-bound and never the key that
protects file content.

## Cost, stated plainly

- Listing requires an unlocked vault. Decrypting names is the price of the
  server not having them. Cached decrypted state is kept per session.
- No server-side search, sort or pagination. The client replays segments and
  queries the resulting map in memory. Fine for thousands of entries; a
  hundred thousand would need segment pagination by folder.
- Every commit appends one segment; a checkpoint (full snapshot) is written
  every 50 epochs so opening does not replay unbounded history.
- Entry count leaks through segment count, not through segment size.

## Migration

Shadow mode: keep writing `files` rows while appending segments, so listing
keeps working. When a vault's chain covers every live `files` row, flip the
read path. `files.name` is then overwritten with a placeholder and the column
can be dropped. Nothing here writes to `files`.
