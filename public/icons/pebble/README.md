# Pebble icons

All artwork here is from the Pebble Icon Theme by Aayush Shewale —
https://github.com/a-shewale/Pebble-Icon-Theme — licensed GPL-3.0
(https://www.gnu.org/licenses/gpl-3.0.html). Source for the licence is the
repository above. Files are the upstream SVGs with editor metadata
(Inkscape/Sodipodi nodes, comments) stripped; artwork is otherwise unchanged.

## `folder-<colour>.svg`

Upstream `Pebble-<Colour>/scalable/places/folder.svg`, one per palette the
dashboard offers.

## `files/<kind>.svg`

Upstream `Pebble/scalable/mimetypes/` art, one file per file kind the browser
recognises. Several upstream names are symlinks; the resolved artwork is stored
here, so each file is a complete SVG:

| kind | upstream |
| --- | --- |
| pdf | `application-pdf` |
| doc | `office-document` → `x-office-document` |
| sheet | `x-office-spreadsheet` |
| slides | `x-office-presentation` |
| csv | `x-office-spreadsheet` |
| text | `text-x-generic` |
| markdown | `text-markdown` |
| json | `text-x-generic` |
| code | `application-x-shellscript` |
| image | `image-x-generic` |
| design | `x-office-drawing` |
| video | `video-x-generic` |
| audio | `audio-x-generic` |
| archive | `application-7zip` |
| font | `font-x-generic` |
| database | `application-sql` |
| app | `application-x-executable` |
| email | `x-office-contact` |
| calendar | `x-office-spreadsheet` |
| key | `application-certificate` |
| model | `model` |
| map | `application-vector` |
| link | `inode-symlink` |
| file | `application-x-generic` |

The theme ships no calendar or map art, so those two borrow the closest
metaphor (a grid, a node diagram) rather than being drawn by hand.

`src/components/dashboard/file-icons.tsx` maps a file kind to one of these
files and renders it as an `<img>`; nothing is drawn in code.
