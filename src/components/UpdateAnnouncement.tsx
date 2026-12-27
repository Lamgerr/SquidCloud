import { useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { motion, AnimatePresence, useReducedMotion } from 'framer-motion';
import { useLocation, useNavigate } from 'react-router-dom';
import ReactMarkdown from 'react-markdown';
import { X, ArrowRight, Github } from '@/lib/icon-map';
import changelogRaw from '../../CHANGELOG.md?raw';
import {
  latestRelease,
  markSeen,
  parseChangelog,
  readSeenVersion,
  releasesSince,
  relativeDay,
  type ChangelogEntry,
} from '@/lib/changelog';

/* Changelog is imported from the repo root at build time, so a release is
   announced by adding an entry to CHANGELOG.md — no second list to update. */
const ENTRIES = parseChangelog(changelogRaw);

/* Release notes belong inside the product. On marketing, auth, legal and share
   surfaces they read as stray text dropped over the page, so stay off them. */
const IN_APP = /^\/(dashboard|notes|settings|analytics|security|signals|storage|scripts|developer-api|webhooks|extensions|cc|cbcode|cb|workspace|repo|manage|profile|onboarding|cli|squidfs)(\/|$)/;

const CSS = `
.sq-wn-md{font-size:13px;line-height:1.7;color:rgba(232,231,225,.82)}
.sq-wn-md>:first-child{margin-top:0}
.sq-wn-md h3{margin:18px 0 8px;font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:10px;letter-spacing:.14em;text-transform:uppercase;color:#8d8f89;font-weight:500}
.sq-wn-md p{margin:0 0 10px}
.sq-wn-md p:last-child{margin-bottom:0}
.sq-wn-md ul{list-style:none;margin:0 0 12px;padding:0}
.sq-wn-md ul:last-child{margin-bottom:0}
.sq-wn-md li{position:relative;margin:0 0 8px;padding-left:16px}
.sq-wn-md li:last-child{margin-bottom:0}
.sq-wn-md li::before{content:'';position:absolute;left:2px;top:8px;width:4px;height:4px;border-radius:50%;background:#3d4340}
.sq-wn-md strong{color:#e8e7e1;font-weight:600}
.sq-wn-md a{color:#e8e7e1;text-decoration:underline;text-underline-offset:2px;text-decoration-color:rgba(232,231,225,.35)}
.sq-wn-md a:hover{text-decoration-color:#e8e7e1}
.sq-wn-md code{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:12px;background:rgba(232,231,225,.07);border:1px solid rgba(232,231,225,.1);border-radius:4px;padding:1px 5px}
.sq-wn-scroll{scrollbar-width:thin;scrollbar-color:rgba(232,231,225,.16) transparent}
.sq-wn-scroll::-webkit-scrollbar{width:8px}
.sq-wn-scroll::-webkit-scrollbar-thumb{background:rgba(232,231,225,.16);border-radius:99px}
`;

export default function UpdateAnnouncement() {
  const [open, setOpen] = useState(false);
  const [seen, setSeen] = useState<string | null>(() => readSeenVersion());
  const reduce = useReducedMotion();
  const navigate = useNavigate();
  const location = useLocation();
  const cardRef = useRef<HTMLDivElement>(null);
  const inApp = IN_APP.test(location.pathname);

  const latest = useMemo(() => latestRelease(ENTRIES), []);
  const unseen = useMemo<ChangelogEntry[]>(() => {
    if (!latest) return [];
    return releasesSince(ENTRIES, seen).slice(0, 3);
  }, [latest, seen]);

  useEffect(() => {
    let alive = true;
    if (!inApp || !latest || unseen.length === 0) return;
    const t = setTimeout(() => { if (alive) setOpen(true); }, 1400);
    return () => { alive = false; clearTimeout(t); };
  }, [inApp, latest, unseen.length]);

  const close = () => {
    if (latest) markSeen(latest.version);
    setSeen(latest?.version ?? null);
    setOpen(false);
  };

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') close(); };
    document.addEventListener('keydown', onKey);
    const prev = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    cardRef.current?.focus();
    return () => {
      document.removeEventListener('keydown', onKey);
      document.body.style.overflow = prev;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  const goNotes = () => {
    close();
    navigate('/help/docs/notes');
  };

  if (!open || !latest) return null;

  return createPortal(
    <AnimatePresence>
      <div
        className="fixed inset-0 z-[200] flex items-center justify-center p-4"
        role="presentation"
      >
        <motion.div
          className="absolute inset-0 bg-black/80 backdrop-blur-[2px]"
          onClick={close}
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          transition={{ duration: 0.22 }}
        />
        <style>{CSS}</style>
        <motion.div
          ref={cardRef}
          tabIndex={-1}
          role="dialog"
          aria-modal="true"
          aria-labelledby="sq-wn-title"
          className="relative z-10 flex max-h-[86vh] w-full max-w-[520px] flex-col overflow-hidden rounded-2xl border border-[rgba(232,231,225,0.14)] bg-[#0b0d0c] text-[#e8e7e1] shadow-[0_24px_60px_-12px_rgba(0,0,0,0.7)] outline-none"
          initial={reduce ? { opacity: 0 } : { opacity: 0, y: 24, scale: 0.98 }}
          animate={reduce ? { opacity: 1 } : { opacity: 1, y: 0, scale: 1 }}
          exit={reduce ? { opacity: 0 } : { opacity: 0, y: 10, scale: 0.99 }}
          transition={{ type: 'spring', stiffness: 340, damping: 28 }}
        >
          <header className="flex items-start justify-between gap-4 px-6 pt-6 sm:px-7">
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                <span className="font-mono text-[10px] uppercase tracking-[0.16em] text-[#8d8f89]">
                  Release notes
                </span>
                <span className="rounded-[3px] border border-[rgba(232,231,225,0.16)] px-1.5 py-0.5 font-mono text-[10px] leading-none text-[#e8e7e1]/80">
                  v{latest.version}
                </span>
                {relativeDay(latest.date) && (
                  <span className="text-[11px] text-[#8d8f89]">{relativeDay(latest.date)}</span>
                )}
              </div>
              <h2
                id="sq-wn-title"
                className="mt-2 truncate text-[22px] font-semibold leading-tight tracking-[-0.01em]"
              >
                What's new
              </h2>
              {unseen.length > 1 && (
                <p className="mt-1 text-[12px] text-[#8d8f89]">
                  {unseen.length} releases since your last visit
                </p>
              )}
            </div>
            <button
              onClick={close}
              aria-label="Close release notes"
              className="-mr-1.5 -mt-1 flex h-7 w-7 shrink-0 items-center justify-center rounded-[4px] text-[#8d8f89] transition-colors hover:bg-[rgba(232,231,225,0.07)] hover:text-[#e8e7e1] focus-visible:ring-1 focus-visible:ring-[rgba(232,231,225,0.4)]"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </header>

          <div className="sq-wn-scroll mt-4 flex-1 overflow-y-auto overscroll-contain px-6 pb-2 sm:px-7">
            {unseen.map((entry, index) => (
              <section
                key={entry.version}
                className={
                  index > 0
                    ? 'mt-6 border-t border-[rgba(232,231,225,0.09)] pt-5'
                    : undefined
                }
              >
                {unseen.length > 1 && (
                  <div className="mb-3 flex items-center justify-between">
                    <span className="font-mono text-[10px] uppercase tracking-[0.14em] text-[#8d8f89]">
                      v{entry.version}
                    </span>
                    {relativeDay(entry.date) && (
                      <span className="text-[11px] text-[#8d8f89]">{relativeDay(entry.date)}</span>
                    )}
                  </div>
                )}
                <div className="sq-wn-md">
                  <ReactMarkdown>{entry.body}</ReactMarkdown>
                </div>
              </section>
            ))}
          </div>

          <footer className="mt-3 flex items-center gap-2 border-t border-[rgba(232,231,225,0.09)] px-6 py-4 sm:px-7">
            <a
              href="https://github.com/Lamgerr/SquidCloud"
              target="_blank"
              rel="noreferrer"
              aria-label="SquidCloud on GitHub"
              className="flex h-9 w-9 items-center justify-center rounded-[4px] text-[#8d8f89] transition-colors hover:bg-[rgba(232,231,225,0.06)] hover:text-[#e8e7e1]"
            >
              <Github className="h-4 w-4" />
            </a>
            <div className="ml-auto flex items-center gap-2">
              <button
                onClick={close}
                className="h-9 rounded-[4px] px-3 text-[13px] font-medium text-[#8d8f89] transition-colors hover:text-[#e8e7e1]"
              >
                Got it
              </button>
              <button
                onClick={goNotes}
                style={{ backgroundColor: '#e8e7e1', color: '#0b0d0c' }}
                className="flex h-9 items-center gap-1.5 rounded-[4px] px-4 text-[13px] font-semibold transition-colors hover:brightness-95"
              >
                Patch notes
                <ArrowRight className="h-3.5 w-3.5" />
              </button>
            </div>
          </footer>
        </motion.div>
      </div>
    </AnimatePresence>,
    document.body
  );
}
