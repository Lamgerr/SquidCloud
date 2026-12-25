/** Shared chrome for the vault unlock / create dialogs. */
export const VAULT_DIALOG_CSS = `
.vu-root{position:fixed;inset:0;z-index:2147483600;display:grid;place-items:center;
  background:rgba(3,4,3,.76);backdrop-filter:blur(8px);padding:20px}
.vu-card{width:min(380px,100%);border-radius:22px;padding:26px;display:grid;justify-items:center;gap:10px;text-align:center;
  color:var(--sa-text,#e8e7e1);font-family:var(--sa-f,-apple-system,system-ui,sans-serif)}
.vu-glass{background:linear-gradient(180deg,var(--sa-bg-4,#1b201d),var(--sa-bg-2,#0e1110));
  border:1px solid var(--sa-line,#1f2221);
  box-shadow:inset 0 1px 0 rgba(232,231,225,.07),0 30px 70px -24px rgba(0,0,0,.95)}
.vu-ico{width:44px;height:44px;display:grid;place-items:center;border-radius:14px;
  border:1px solid var(--sa-line,#1f2221);background:var(--sa-bg-3,#141816);color:var(--sa-text,#e8e7e1)}
.vu-card h2{margin:0;font-size:18px;font-weight:500;letter-spacing:-.02em}
.vu-card p{margin:0;font-size:13px;line-height:1.5;color:var(--sa-mute,#8d8f89)}
.vu-card input{width:100%;height:46px;padding:0 14px;margin-top:6px;border:1px solid var(--sa-line,#1f2221);
  border-radius:999px;background:var(--sa-bg,#090b0a);color:var(--sa-text,#e8e7e1);outline:none;font:400 14px/1 inherit}
.vu-card input:focus{border-color:var(--sa-text,#e8e7e1)}
.vu-passkey{width:100%;height:46px;margin-top:6px;display:inline-flex;align-items:center;justify-content:center;gap:9px;
  border:1px solid rgba(232,231,225,.18);border-radius:999px;cursor:pointer;font-size:13.5px;font-weight:500;
  color:#0b0c0b;background:#e8e7e1;transition:transform .16s ease,background .16s ease}
.vu-passkey:hover{background:#f4f3ee}
.vu-passkey:active{transform:scale(.985)}
.vu-passkey:disabled{opacity:.6;cursor:default}
.vu-link{border:0;background:none;color:var(--sa-mute,#8d8f89);font-size:12px;cursor:pointer;padding:2px 4px;
  text-decoration:underline;text-underline-offset:3px;text-decoration-color:rgba(232,231,225,.22)}
.vu-link:hover{color:var(--sa-text,#e8e7e1)}
.vu-link:disabled{opacity:.5;cursor:default}
.vu-err{font-size:12px;color:#e8a0a0}
.vu-actions{display:flex;gap:8px;width:100%;margin-top:8px}
.vu-actions button{flex:1;height:40px;border:1px solid var(--sa-line,#1f2221);border-radius:999px;
  background:transparent;color:var(--sa-mute,#8d8f89);cursor:pointer;font-size:13px;transition:color .18s,background .18s}
.vu-actions button:hover{color:var(--sa-text,#e8e7e1);background:var(--sa-bg-3,#141816)}
.vu-actions .vu-primary{background:linear-gradient(180deg,var(--sa-bg-4,#1b201d),var(--sa-bg-3,#141816));
  color:var(--sa-text,#e8e7e1);box-shadow:inset 0 1px 0 rgba(232,231,225,.07)}
.vu-actions button:disabled{opacity:.4}
.vu-foot{display:inline-flex;align-items:center;gap:6px;font-size:10px;color:var(--sa-dim,#62655f);margin-top:4px}
.vu-warn{width:100%;display:flex;gap:8px;align-items:flex-start;text-align:left;padding:10px 12px;margin-top:2px;
  border:1px solid var(--sa-line,#1f2221);border-radius:12px;background:var(--sa-bg-3,#141816)}
.vu-warn svg{flex:none;margin-top:1px;color:var(--sa-mute,#8d8f89)}
.vu-warn span{font-size:11.5px;line-height:1.5;color:var(--sa-mute,#8d8f89)}
.vu-rule{width:100%;height:1px;background:var(--sa-line,#1f2221);margin:2px 0}
`;
