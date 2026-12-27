import { useState } from 'react';
import ReactMarkdown from 'react-markdown';
import { ChevronDown, History, Sparkles } from '@/lib/icon-map';
import changelogRaw from '../../../CHANGELOG.md?raw';
import {
  latestRelease,
  parseChangelog,
  relativeDay,
  sortEntries,
} from '@/lib/changelog';

/* Reads the same CHANGELOG.md the release dialog announces from, so this page
   is never a second, staler copy of the release history. */
const ENTRIES = sortEntries(parseChangelog(changelogRaw));

const MD_CSS = `
.up-md{font-size:13px;line-height:1.7;color:rgba(232,231,225,.82)}
.up-md>:first-child{margin-top:0}
.up-md h3{margin:16px 0 8px;font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:10px;letter-spacing:.14em;text-transform:uppercase;color:#8d8f89;font-weight:500}
.up-md p{margin:0 0 8px}
.up-md p:last-child,.up-md ul:last-child{margin-bottom:0}
.up-md ul{list-style:none;margin:0 0 10px;padding:0}
.up-md li{position:relative;margin:0 0 7px;padding-left:15px}
.up-md li:last-child{margin-bottom:0}
.up-md li::before{content:'';position:absolute;left:2px;top:8px;width:4px;height:4px;border-radius:50%;background:#3d4340}
.up-md strong{color:#e8e7e1;font-weight:600}
.up-md a{color:#e8e7e1;text-decoration:underline;text-underline-offset:2px;text-decoration-color:rgba(232,231,225,.35)}
.up-md code{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:12px;background:rgba(232,231,225,.07);border:1px solid rgba(232,231,225,.1);border-radius:4px;padding:1px 5px}
.up-ver{flex:0 0 auto;white-space:nowrap;border:1px solid rgba(232,231,225,.16);border-radius:4px;padding:2px 6px;font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:11px;line-height:1.2;color:rgba(232,231,225,.8)}
.up-toggle{display:flex;width:100%;align-items:center;gap:12px;padding:12px 0;text-align:left;background:none;border:0;cursor:pointer;color:inherit}
.up-toggle:hover .up-name{color:#e8e7e1}
.up-name{font-size:13px;font-weight:500;color:rgba(232,231,225,.9)}
.up-date{margin-left:auto;font-size:12px;color:#8d8f89;white-space:nowrap}
.up-chev{height:14px;width:14px;color:#8d8f89;transition:transform .18s ease;flex:0 0 auto}
.up-chev[data-open='true']{transform:rotate(180deg)}
.up-body{padding:0 0 16px}
`;

export default function UpdatesSection() {
  const latest = latestRelease(ENTRIES);
  const earlier = ENTRIES.filter(
    (entry) => entry.version !== 'Unreleased' && entry.version !== latest?.version,
  );
  const [openVersion, setOpenVersion] = useState<string | null>(null);

  if (!latest) {
    return (
      <section className="tv-pod">
        <div className="tv-pod-b">
          <p className="tv-pod-sub">No release notes have been published yet.</p>
        </div>
      </section>
    );
  }

  return (
    <div className="tv-stack">
      <style>{MD_CSS}</style>

      <section className="tv-pod">
        <div className="tv-pod-h">
          <div className="tv-pod-heading">
            <h3 className="tv-pod-t">
              <Sparkles className="h-4 w-4" />
              <span>Latest release</span>
            </h3>
            <p className="tv-pod-sub">
              What changed in the newest build, taken from the changelog in the repository.
            </p>
          </div>
          <div className="tv-row-r">
            <span className="up-ver">v{latest.version}</span>
          </div>
        </div>
        <div className="tv-pod-b">
          <div className="up-date" style={{ marginLeft: 0, marginBottom: 10 }}>
            {relativeDay(latest.date) ?? latest.date ?? 'unreleased'}
          </div>
          <div className="up-md">
            <ReactMarkdown>{latest.body}</ReactMarkdown>
          </div>
        </div>
      </section>

      {earlier.length > 0 && (
        <section className="tv-pod">
          <div className="tv-pod-h">
            <div className="tv-pod-heading">
              <h3 className="tv-pod-t">
                <History className="h-4 w-4" />
                <span>Earlier releases</span>
              </h3>
              <p className="tv-pod-sub">Older entries, newest first. Open one to read it.</p>
            </div>
          </div>
          <div className="tv-pod-b">
            {earlier.map((entry, index) => {
              const open = openVersion === entry.version;
              return (
                <div
                  key={entry.version}
                  style={
                    index > 0
                      ? { borderTop: '1px solid rgba(232,231,225,0.09)' }
                      : undefined
                  }
                >
                  <button
                    type="button"
                    className="up-toggle"
                    aria-expanded={open}
                    aria-controls={`up-body-${entry.version}`}
                    onClick={() => setOpenVersion(open ? null : entry.version)}
                  >
                    <span className="up-ver">v{entry.version}</span>
                    <span className="up-name">
                      {open ? 'Hide details' : 'Show details'}
                    </span>
                    <span className="up-date">{relativeDay(entry.date) ?? entry.date}</span>
                    <ChevronDown className="up-chev" data-open={open} aria-hidden="true" />
                  </button>
                  {open && (
                    <div className="up-body up-md" id={`up-body-${entry.version}`}>
                      <ReactMarkdown>{entry.body}</ReactMarkdown>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </section>
      )}
    </div>
  );
}
