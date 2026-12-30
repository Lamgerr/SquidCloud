# Changelog

Every shipped release, newest first. The in-app "What's new" dialog renders the
top entry from this file, so a release is announced by adding it here.

Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), sections
being `Added`, `Changed`, `Fixed` and `Security`. Older releases (13.0.119 and
below) are catalogued on the patch notes page.

## [14.0.42] - 2026-12-30

### Changed

- **An apology to our users.** We changed the native auth page’s OAuth buttons
  without being asked to. The page was already working, and the new labels made
  a familiar sign-in surface feel cramped and different for no benefit. We are
  sorry for disturbing your experience. The labels are removed and the buttons
  are icon-only again.

### Fixed

- Restored the native auth OAuth row to the established icon-only design.
- Corrected the Discord mark so it renders as the proper brand icon instead of a
  malformed glyph on Android.

## [14.0.37] - 2026-12-27

### Fixed

- A locked vault now asks for the password before it touches storage. Preview
  and download both fetched the file first and only checked the vault after
  the bytes arrived, so a locked vault surfaced whatever the provider said
  ("missing chunk index", a 403) and never showed the unlock prompt.
- The preview's identity bar reserves its strip for viewers that ship their own
  top bar — PDF tools, the text and markdown editor, the video player and the
  EPUB reader — instead of drawing over them.

### Changed

- File and folder action menus read the row they were opened on: an already
  shared file offers "Manage sharing…" with its state, and Move/Delete are
  only offered for files this account owns.

## [14.0.35] - 2026-12-27

### Changed

- The Files tab opens in **grid** layout on desktop as well as mobile. The
  list and compact views are still one click away in the toolbar and the
  `g` shortcut.

### Fixed

- Video playback now recovers by itself. A stream that failed to seed was
  remembered for the rest of the session, so every retry reused the
  `managed_key` placeholder instead of the file key and failed the same way
  until the page was reloaded. Retries re-read the key, and a seed without a
  usable key is no longer handed to the service worker.
- The source-quality badge reads the decoded resolution instead of a string,
  so it shows 1080p/720p/SD rather than always "Source".

### Added

- A failed stream is now diagnosable: video errors report the media error
  code, network and ready state through client telemetry, and the service
  worker logs the error name (an `OperationError` used to log as an empty
  message).

## [14.0.34] - 2026-12-27

### Changed

- **Signals** is rebuilt. The bell opens a panel that stays in the window at
  any width, with an unread count, a mark-all-read action and per-row clear.
  The Signals page groups by day, tags each row with its type, and filters by
  All, Unread and Urgent with live counts.
- Opening a file shows one vault prompt, not three. A locked vault no longer
  queues a BYOK key prompt behind it, and closing the prompt no longer opens a
  second copy of it.

### Fixed

- The dashboard no longer shows two scrollbars side by side: the document
  hands scrolling to the app shell.

## [13.0.133] - 2026-12-27

### Changed

- Shared is a real table now: each link shows its name, state, when it was
  shared, and view/download counts, with the same row menu the file list uses.
- Settings flattens the embedded encryption and developer panels into the page
  instead of stacking a card inside a card.

### Fixed

- Shared row menus opened past the right edge of the window, leaving only a
  sliver visible.
- A shared folder showed the word "Folder" instead of its name when the folder
  lookup was filtered out of the links query.

## [13.0.128] - 2026-12-27

### Added

- Account settings gains an **Updates** section: the newest release, and older
  ones you can open in place.
- Release notes support markdown — headings, lists, inline code and links all
  render instead of showing as raw text.

### Changed

- The "What's new" dialog is rebuilt around this changelog. A version pill, a
  relative date and a scrollable body replace the fixed heading and hardcoded
  four-line list, and it now opens only when a release is newer than the one
  you last saw.

## [13.0.127] - 2026-12-27

### Fixed

- The dashboard no longer opens blank. A hook dependency array read `user`
  before that value was declared, which threw at mount; the page now renders.
- Release notes for this build are read from this file instead of a hardcoded
  list, so the dialog and the shipped version can no longer disagree.

### Changed

- CI fails on any "used before declaration" type error. The old typecheck ran
  against a solution tsconfig that covered zero files, so nothing was checked.

## [13.0.125] - 2026-12-27

### Changed

- Region checks now answer from one server-side evaluator. Signup applies the
  allowlist and refuses an unlisted country; an open session honours explicit
  blocks only, so an existing user is never locked out by a country that the
  allowlist has simply not listed yet.
- File names are sealed client-side into an encrypted index that the dashboard
  prefers over stored row names, falling back when the index cannot be opened.

### Security

- Removed the master-key fallback derived from the service role key across the
  vault paths. The migration tool keeps it; everything else now requires the
  wrapping key, so the service role alone no longer opens file keys.
- Upload policy is scoped to the caller's own folder, `encrypted_keys` is no
  longer publicly readable, and realtime carries only the tables the app uses.
- New invariant: no function callable by an anonymous client may write.
