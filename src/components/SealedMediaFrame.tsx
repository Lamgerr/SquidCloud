/**
 * Sealed media viewer (v12 §20). The decrypted Blob is structured-cloned into
 * a sandboxed, opaque-origin iframe. The object URL is created INSIDE the
 * frame, so it never exists in the app origin and cannot be read by scripts
 * or extensions running on the app page.
 *
 * Images get a real viewer — wheel/pinch zoom, drag pan, fit and 1:1 — built
 * inside the frame so the security model is unchanged.
 */
import React, { useEffect, useRef, useState } from 'react';
import { isSealedReadyMessage } from '@/lib/sealed-preview-policy';

type Kind = 'image' | 'video' | 'audio' | 'text' | 'font';

const NONCE = Array.from(crypto.getRandomValues(new Uint8Array(12)), b => b.toString(36)).join('');

const FRAME = `<!doctype html><html><head><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src blob: data:; media-src blob: data:; style-src 'unsafe-inline'; script-src 'nonce-${NONCE}'; object-src 'none'; connect-src 'none'; frame-src 'none'; base-uri 'none'">
<style>
html,body{margin:0;height:100%;background:#0c0d09;color:#e8e7e1;font:14px/1.6 system-ui;overflow:hidden}
#c{height:100%;display:flex;align-items:center;justify-content:center}
img{max-width:100%;max-height:100%;object-fit:contain}
video{max-width:100%;max-height:100%;object-fit:contain}
audio{width:min(560px,88%)}
pre{margin:0;padding:24px;white-space:pre-wrap;word-break:break-word;font:13px/1.6 ui-monospace,monospace;width:100%;height:100%;box-sizing:border-box;overflow:auto}
.sample{font-family:'SealedFont';font-size:34px;padding:32px;text-align:center;line-height:1.5}
.iv{position:relative;width:100%;height:100%;overflow:hidden;display:flex;align-items:center;justify-content:center;cursor:grab;touch-action:none;
  background:radial-gradient(120% 120% at 50% 0%,#121512,#0a0b09 70%)}
.iv.drag{cursor:grabbing}
.iv img{max-width:none;max-height:none;transform-origin:0 0;user-select:none;-webkit-user-drag:none;
  box-shadow:0 30px 70px -30px rgba(0,0,0,.9);will-change:transform}
.iv-bar{position:absolute;left:50%;bottom:18px;transform:translateX(-50%);display:flex;align-items:center;gap:2px;
  padding:5px;border-radius:999px;background:rgba(14,17,16,.82);border:1px solid rgba(232,231,225,.12);
  backdrop-filter:blur(14px);opacity:0;transition:opacity .18s ease}
.iv:hover .iv-bar,.iv-bar:focus-within{opacity:1}
.iv-bar button{height:30px;min-width:30px;padding:0 9px;border:0;border-radius:999px;background:transparent;
  color:rgba(232,231,225,.78);font:500 12px/1 system-ui;cursor:pointer;transition:background .14s,color .14s}
.iv-bar button:hover{background:rgba(232,231,225,.1);color:#e8e7e1}
.iv-zoom{min-width:52px;text-align:center;font:500 11px/1 ui-monospace,monospace;color:rgba(232,231,225,.6);letter-spacing:.04em}
</style>
</head><body><div id="c"></div><script nonce="${NONCE}">
let url=null,view=null;
const c=document.getElementById('c');

function mountImage(){
  c.innerHTML='<div class="iv" id="iv"><img id="im" alt="preview" draggable="false"></div>'
    +'<div class="iv-bar"><button data-a="out" title="Zoom out">&minus;</button>'
    +'<span class="iv-zoom" id="lbl">100%</span>'
    +'<button data-a="in" title="Zoom in">+</button>'
    +'<button data-a="fit" title="Fit to window">Fit</button>'
    +'<button data-a="one" title="Actual size">1:1</button></div>';
  const iv=document.getElementById('iv'), im=document.getElementById('im'), lbl=document.getElementById('lbl');
  view={iv:iv,im:im,lbl:lbl,s:1,x:0,y:0,fit:true};

  const apply=function(){
    im.style.transform='translate('+view.x+'px,'+view.y+'px) scale('+view.s+')';
    lbl.textContent=Math.round(view.s*100)+'%';
  };
  const fit=function(){
    const pad=32, bw=iv.clientWidth-pad, bh=iv.clientHeight-pad;
    const nw=im.naturalWidth||bw, nh=im.naturalHeight||bh;
    const s=Math.min(bw/nw,bh/nh,1);
    view.s=s; view.fit=true;
    view.x=(iv.clientWidth-nw*s)/2; view.y=(iv.clientHeight-nh*s)/2;
    apply();
  };
  const zoomAt=function(factor,cx,cy){
    const ns=Math.min(12,Math.max(0.05,view.s*factor));
    const k=ns/view.s;
    view.x=cx-(cx-view.x)*k; view.y=cy-(cy-view.y)*k; view.s=ns; view.fit=false; apply();
  };
  const center=function(){return {cx:iv.clientWidth/2,cy:iv.clientHeight/2};};

  im.onload=fit;
  im.onerror=function(){c.innerHTML='<div class="sample">This image could not be decoded.</div>';};

  iv.addEventListener('wheel',function(e){
    e.preventDefault();
    const r=iv.getBoundingClientRect();
    zoomAt(e.deltaY<0?1.12:1/1.12,e.clientX-r.left,e.clientY-r.top);
  },{passive:false});

  iv.addEventListener('dblclick',function(e){
    const r=iv.getBoundingClientRect();
    if(view.s<2){zoomAt(2.4,e.clientX-r.left,e.clientY-r.top);}else{fit();}
  });

  let px=0,py=0,down=false;
  iv.addEventListener('pointerdown',function(e){
    if(e.target.closest('.iv-bar'))return;
    down=true;px=e.clientX;py=e.clientY;iv.classList.add('drag');
    try{iv.setPointerCapture(e.pointerId);}catch(_){}
  });
  iv.addEventListener('pointermove',function(e){
    if(!down)return;
    view.x+=e.clientX-px;view.y+=e.clientY-py;px=e.clientX;py=e.clientY;view.fit=false;apply();
  });
  const up=function(){down=false;iv.classList.remove('drag');};
  iv.addEventListener('pointerup',up);iv.addEventListener('pointercancel',up);

  document.querySelector('.iv-bar').addEventListener('click',function(e){
    const a=e.target&&e.target.dataset&&e.target.dataset.a; if(!a)return;
    const p=center();
    if(a==='in')zoomAt(1.25,p.cx,p.cy);
    else if(a==='out')zoomAt(1/1.25,p.cx,p.cy);
    else if(a==='fit')fit();
    else if(a==='one'){view.s=1;view.fit=false;view.x=(iv.clientWidth-im.naturalWidth)/2;view.y=(iv.clientHeight-im.naturalHeight)/2;apply();}
  });

  addEventListener('keydown',function(e){
    const p=center();
    if(e.key==='+'||e.key==='=')zoomAt(1.2,p.cx,p.cy);
    else if(e.key==='-')zoomAt(1/1.2,p.cx,p.cy);
    else if(e.key==='0')fit();
  });
  addEventListener('resize',function(){if(view&&view.fit)fit();});
}

addEventListener('message',async function(e){
  if(e.source!==parent||!e.data||e.data.type!=='blob')return;
  const blob=e.data.blob,kind=e.data.kind,name=e.data.name;
  if(url)URL.revokeObjectURL(url);
  url=URL.createObjectURL(blob);
  view=null;
  if(kind==='image'){mountImage();document.getElementById('im').src=url;}
  else if(kind==='video'){c.innerHTML='<video controls playsinline autoplay></video>';c.querySelector('video').src=url;}
  else if(kind==='audio'){c.innerHTML='<audio controls></audio>';c.querySelector('audio').src=url;}
  else if(kind==='text'){const t=await blob.text();c.innerHTML='<pre></pre>';c.querySelector('pre').textContent=t;}
  else if(kind==='font'){const s=document.createElement('style');s.textContent="@font-face{font-family:'SealedFont';src:url('"+url+"')}";document.head.appendChild(s);
    c.innerHTML='<div class="sample">AaBbCc 0123456789<br>'+(name||'')+'</div>';}
});
parent.postMessage('sealed-ready','*');
</script></body></html>`;

interface Props { blob: Blob | null; kind: Kind; name?: string; className?: string }
export default function SealedMediaFrame({ blob, kind, name, className }: Props) {
  const ref = useRef<HTMLIFrameElement>(null);
  const [ready, setReady] = useState(false);

  useEffect(() => {
    const onMsg = (e: MessageEvent) => {
      if (isSealedReadyMessage(e, ref.current?.contentWindow ?? null)) setReady(true);
    };
    window.addEventListener('message', onMsg);
    return () => window.removeEventListener('message', onMsg);
  }, []);

  useEffect(() => {
    if (ready && blob) ref.current?.contentWindow?.postMessage({ type: 'blob', blob, kind, name }, '*');
  }, [ready, blob, kind, name]);

  return (
    <iframe ref={ref} className={className} title={`Sealed ${kind} preview`} sandbox="allow-scripts"
      srcDoc={FRAME}
      style={{ width: '100%', height: '100%', border: 0, background: 'transparent' }} />
  );
}
