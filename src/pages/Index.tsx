import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import '@fontsource/geist-pixel/400.css';
import { useAuth } from '@/contexts/AuthContext';

const REPO = 'https://github.com/Lamgerr/SquidCloud';

const CSS = `
.jp{
  --bg:#000; --panel:#0E0E0E; --ink:#fff; --mute:#A6A6A6; --faint:#6E6E6E;
  --line:rgba(255,255,255,.13); --line2:rgba(255,255,255,.08);
  --brand:#FF571A; --amber:#FFC423;
  background:var(--bg); color:var(--ink);
  font:400 16px/1.6 'Geist Sans',-apple-system,sans-serif;
  -webkit-font-smoothing:antialiased; overflow-x:hidden; position:relative;
}
.jp *{box-sizing:border-box;margin:0;padding:0;border-radius:0!important}
.jp a{color:inherit;text-decoration:none}
.jp :focus-visible{outline:2px solid var(--brand);outline-offset:3px}
.jp .px{font-family:'Geist Pixel','Geist Mono',monospace;font-weight:400}
.jp .wrap{max-width:1240px;margin-inline:auto;padding-inline:clamp(22px,5vw,64px);position:relative;z-index:1}
.jp .rv{opacity:0;transform:translateY(22px);transition:opacity .85s cubic-bezier(0.22,1,0.36,1),transform .85s cubic-bezier(0.22,1,0.36,1)}
.jp .rv.in{opacity:1;transform:none}
.jp .rv-d1{transition-delay:.12s}.jp .rv-d2{transition-delay:.24s}
.jp .btn{
  display:inline-flex;align-items:center;justify-content:center;gap:8px;min-height:44px;padding:0 22px;
  font-weight:500;font-size:15px;border:1px solid transparent;
  transition:background .3s,color .3s,border-color .3s;
}
.jp .btn-w{background:#fff;color:#000}
.jp .btn-w:hover{background:#E8E8E8}
.jp .btn-b{background:var(--brand);color:#fff}
.jp .btn-b:hover{background:#FF6B35}
.jp .btn-d{background:#262626;color:#fff}
.jp .btn-d:hover{background:#353535}
.jp .btn-g{background:transparent;color:var(--ink);border-color:var(--line)}
.jp .btn-g:hover{border-color:rgba(255,255,255,.45)}
.jp .split{display:inline-flex}
.jp .sectag{font-family:'Geist Pixel',monospace;color:var(--brand);font-size:16px;margin:0 0 20px}
.jp .sectitle{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(36px,5vw,60px);line-height:1.25;margin:0;max-width:20ch}
.jp .secwrap{padding:104px 0 0}
.jp .vlines{background-image:repeating-linear-gradient(90deg,rgba(255,255,255,.05) 0 1px,transparent 1px 88px)}

/* nav */
.jp nav{display:flex;align-items:center;gap:24px;height:64px}
.jp .brand{display:flex;align-items:center;gap:11px;font-weight:600;font-size:17px;letter-spacing:-.01em}
.jp .nlinks{display:flex;gap:26px;margin-inline-start:auto;font-size:14.5px;color:var(--mute)}
.jp .nlinks a:hover{color:var(--ink)}
.jp .nactions{display:flex;gap:8px;align-items:center}
.jp .btn-nav{min-height:38px;padding:0 16px;font-size:13.5px}

/* hero — tree is a background layer, text always clear of it */
.jp .hero{position:relative;padding:56px 0 0;overflow:hidden}
.jp .tree-bg{position:relative;width:min(760px,100%);margin:56px auto 0;pointer-events:none}
.jp .announce{font-family:'Geist Pixel',monospace;font-size:15px;line-height:1.55;color:var(--brand);max-width:680px;position:relative;z-index:1}
.jp .hero h1{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(46px,6.4vw,84px);line-height:1.18;margin-top:20px;max-width:13ch;position:relative;z-index:1}
.jp .hero .sub{color:var(--mute);font-size:17.5px;line-height:1.65;max-width:38ch;margin-top:28px;position:relative;z-index:1}
.jp .hero .sub b{color:var(--ink);font-weight:600}
.jp .hero .acts{margin-top:32px;position:relative;z-index:1}
.jp .hero .note{color:var(--faint);font-size:13.5px;margin-top:18px;max-width:38ch;line-height:1.65;position:relative;z-index:1}
.jp .hero .note b{color:var(--mute);font-weight:500}

/* architecture panel */
.jp .arch{margin-top:64px;border:1px solid var(--line);background:linear-gradient(180deg,#141415,#0C0C0D);padding:clamp(24px,4vw,44px)}
.jp .arch .a-top{display:flex;justify-content:space-between;gap:16px;font-family:'Geist Mono',monospace;font-size:11.5px;letter-spacing:.16em;text-transform:uppercase;color:var(--faint);margin-bottom:28px}
.jp .flow{display:grid;grid-template-columns:1fr auto 1fr auto 1fr;gap:16px;align-items:stretch}
.jp .node{border:1px solid var(--line);padding:24px;background:rgba(255,255,255,.02)}
.jp .node .nk{font-family:'Geist Mono',monospace;font-size:11px;letter-spacing:.18em;text-transform:uppercase;color:var(--faint)}
.jp .node .nv{font-size:20px;font-weight:600;letter-spacing:-.01em;margin-top:12px}
.jp .node .nd{color:var(--mute);font-size:14px;line-height:1.6;margin-top:8px}
.jp .node.hot{border-color:rgba(255,87,26,.55);background:rgba(255,87,26,.07)}
.jp .node.hot .nv{color:var(--brand)}
.jp .farr{display:grid;place-items:center;color:var(--brand);font-family:'Geist Mono',monospace;font-size:18px}
.jp .arch .a-cap{font-family:'Geist Mono',monospace;font-size:12px;color:var(--faint);margin-top:22px;text-align:center}

/* strips */
.jp .cells{display:grid;grid-template-columns:repeat(6,1fr);border:1px solid var(--line2);margin-top:56px}
.jp .cells div{padding:26px 8px;text-align:center;border-inline-end:1px solid var(--line2);font-weight:600;font-size:16px;color:rgba(255,255,255,.75)}
.jp .cells div:last-child{border-inline-end:none}
.jp .cells .s{font-family:Georgia,serif;font-weight:400}
.jp .cells .m{font-family:'Geist Mono',monospace;font-weight:400;font-size:14px}
.jp .bstats{display:grid;grid-template-columns:repeat(4,1fr);border:1px solid var(--line2);margin-top:24px}
.jp .bstat{position:relative;padding:28px 24px 32px}
.jp .bstat+.bstat{border-inline-start:1px solid var(--line2)}
.jp .bstat::before,.jp .bstat::after{content:'';position:absolute;width:15px;height:15px;pointer-events:none;z-index:2}
.jp .bstat::before{top:-1px;left:-1px;border-top:2px solid var(--brand);border-inline-start:2px solid var(--brand)}
.jp .bstat::after{bottom:-1px;right:-1px;border-bottom:2px solid var(--brand);border-inline-end:2px solid var(--brand)}
.jp .bstat .num{font-family:'Geist Pixel',monospace;font-size:38px;line-height:1}
.jp .bstat .lab{color:var(--mute);font-size:13.5px;margin-top:10px}

/* white slab */
.jp .slab{background:#fff;color:#0B0B0B;margin-top:96px;padding:88px 0}
.jp .slab .grid{display:grid;grid-template-columns:1fr 1.2fr;gap:56px;align-items:start}
.jp .slab h2{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(32px,4.2vw,52px);line-height:1.3;max-width:16ch}
.jp .slab p{color:#4C4C48;font-size:16px;line-height:1.75;max-width:44ch;margin-top:20px}
.jp .cmpt{border:1px solid #111}
.jp .cmpt .ch{display:grid;grid-template-columns:1fr 1fr}
.jp .cmpt .ch div{padding:15px 18px;text-align:center;font-weight:600;font-size:15.5px}
.jp .cmpt .ch .w{background:#0B0B0B;color:#fff}
.jp .cmpt .ch .f{background:var(--brand);color:#fff}
.jp .cmpt .cr{display:grid;grid-template-columns:1fr 1fr;border-top:1px solid #D9D9D9}
.jp .cmpt .cr div{padding:20px;text-align:center;font-size:15px;line-height:1.6;color:#333}
.jp .cmpt .cr div+div{border-inline-start:1px solid #D9D9D9}

/* features */
.jp .feat-grid{display:grid;grid-template-columns:1fr 1fr;border:1px solid var(--line2);margin-top:52px}
.jp .feat{padding:36px 36px 40px;min-height:320px;display:flex;flex-direction:column}
.jp .feat:nth-child(odd){border-inline-end:1px solid var(--line2)}
.jp .feat:nth-child(-n+4){border-bottom:1px solid var(--line2)}
.jp .feat h3{font-family:'Geist Sans',sans-serif;font-weight:500;font-size:24px;letter-spacing:-.02em;line-height:1.3;margin-bottom:12px}
.jp .feat p{color:var(--mute);font-size:14.5px;line-height:1.65;max-width:38ch}
.jp .feat .visual{margin-top:auto;padding-top:28px}
.jp .pct{background:linear-gradient(90deg,#FF8A3D,#FF571A 45%,#FFC423);padding:36px;text-align:center}
.jp .pct .n{font-family:'Geist Pixel',monospace;font-size:64px;line-height:1;color:#fff}
.jp .pct .l{color:rgba(255,255,255,.88);font-family:'Geist Pixel',monospace;font-size:19px;margin-top:8px}
.jp .bars{display:grid;gap:16px}
.jp .bar-track{height:3px;background:rgba(255,255,255,.14);position:relative}
.jp .bar-fill{position:absolute;inset:0 auto 0 0;background:var(--brand)}
.jp .bar-fill.y{background:var(--amber)} .jp .bar-fill.w{background:#fff}
.jp .pipe{display:flex;gap:8px;flex-wrap:wrap}
.jp .pipe span{font-family:'Geist Pixel',monospace;font-size:17px;padding:10px 18px;color:#0B0B0B}
.jp .pipe .y{background:var(--amber)} .jp .pipe .w{background:#fff} .jp .pipe .o{background:var(--brand);color:#fff}

/* decay + hexagon + why */
.jp .decay{display:grid;grid-template-columns:1fr 1fr;gap:56px;align-items:center}
.jp .decay ul{list-style:none;display:grid;gap:14px;margin-top:6px}
.jp .decay li{position:relative;padding-inline-start:18px;color:var(--mute);font-size:15.5px;line-height:1.6}
.jp .decay li::before{content:'';position:absolute;left:0;top:3px;bottom:3px;width:2px;background:var(--brand)}
.jp .chart{border:1px solid var(--line);background:var(--panel);padding:26px}
.jp .chart .ct{font-size:14px;color:var(--mute);margin-bottom:16px}
.jp .legend{display:flex;gap:24px;flex-wrap:wrap;margin-top:16px;font-size:13px;color:var(--mute)}
.jp .legend i{display:inline-block;width:11px;height:11px;margin-inline-end:8px}
.jp .hex-stage{position:relative;height:500px;display:grid;place-items:center;margin-top:24px}
.jp .hex-stage>svg{position:absolute;left:50%;top:50%;translate:-50% -50%}
.jp .hex-chip{position:absolute;z-index:2}
.jp .hex-chip .cl{background:var(--brand);color:#fff;font-size:12.5px;font-weight:600;padding:6px 12px;display:inline-block}
.jp .hex-chip .cv{background:#fff;color:#0B0B0B;font-family:'Geist Pixel',monospace;font-size:30px;padding:10px 18px;line-height:1}
.jp .hex-chip.tl{left:13%;top:20%}.jp .hex-chip.tr{right:13%;top:20%}
.jp .hex-chip.bl{left:13%;bottom:18%}.jp .hex-chip.br{right:13%;bottom:18%}
.jp .whyrag{display:grid;grid-template-columns:1fr 1fr;gap:56px;align-items:end;margin-top:72px}
.jp .whyrag h2{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(32px,4.4vw,52px);line-height:1.32;max-width:17ch;margin-bottom:30px}
.jp .whyrag .hl{background:var(--brand);color:#fff;padding:2px 12px 7px;display:inline-block;margin-top:12px}

/* architecture */
.jp .arch-flow{max-width:960px;margin:52px auto 0}
.jp .a-box{border:1px solid var(--line);background:rgba(255,255,255,.02);padding:20px 26px;text-align:center;font-size:16.5px}
.jp .a-box .sub{display:block;color:var(--mute);font-size:13.5px;margin-top:6px;font-family:'Geist Mono',monospace}
.jp .a-box.hot{color:var(--brand)}
.jp .a-box.orange{background:var(--brand);color:#fff;border-color:transparent;font-weight:600}
.jp .a-arrow{height:38px;display:grid;place-items:center;color:var(--brand);font-family:'Geist Mono',monospace;font-size:16px}
.jp .a-row3{display:grid;grid-template-columns:1fr 1fr 1fr;gap:14px}
.jp .a-row4{display:grid;grid-template-columns:repeat(4,1fr);border:1px solid var(--line)}
.jp .a-row4 div{padding:18px 8px;text-align:center;font-size:14.5px;border-inline-end:1px solid var(--line)}
.jp .a-row4 div:last-child{border-inline-end:none}

/* benchmarks */
.jp .bench-head{display:flex;justify-content:space-between;align-items:flex-end;gap:40px;flex-wrap:wrap}
.jp .bench-side{text-align:right;display:grid;gap:18px}
.jp .bench-side .bs span{display:block;font-size:13px;color:var(--mute)}
.jp .bench-side .bs b{font-family:'Geist Pixel',monospace;font-weight:400;font-size:30px;color:var(--brand)}
.jp .bench-side .bs:nth-child(2) b,.jp .bench-side .bs:nth-child(3) b{color:#fff}
.jp .bench-table{margin-top:44px;border:1px solid var(--line2)}
.jp .bench-row{display:grid;grid-template-columns:1.3fr 1fr 1fr 1fr;border-bottom:1px solid var(--line2)}
.jp .bench-row:last-child{border-bottom:none}
.jp .bench-row>div{padding:18px 20px;border-inline-end:1px solid var(--line2)}
.jp .bench-row>div:last-child{border-inline-end:none}
.jp .bench-row.head>div{font-size:14px;color:var(--mute)}
.jp .bench-row.head>div:nth-child(2){color:var(--brand);font-weight:600;background:rgba(255,87,26,.07)}
.jp .bench-row .v{font-family:'Geist Mono',monospace;font-size:14px}
.jp .bench-row .bar{height:2px;background:rgba(255,255,255,.12);margin-top:10px;position:relative}
.jp .bench-row .bar i{position:absolute;inset:0 auto 0 0;background:#fff}
.jp .bench-row .bar i.o{background:var(--brand)}

/* use cases */
.jp .uc-grid{display:grid;grid-template-columns:1fr 1.4fr;border:1px solid var(--line2);margin-top:52px}
.jp .uc-list{display:grid;align-content:start}
.jp .uc-list div{padding:24px 26px;font-size:17px;border-bottom:1px solid var(--line2);color:var(--mute)}
.jp .uc-list div.on{background:#5A5A5A;color:#fff}
.jp .uc-side{display:grid;grid-template-rows:1fr 1fr}
.jp .uc-side>div{padding:30px 34px}
.jp .uc-side>div:first-child{border-bottom:1px solid var(--line2)}
.jp .uc-side h3{font-size:19px;margin-bottom:10px;display:flex;align-items:center;gap:12px}
.jp .uc-side h3 svg{margin-inline-start:auto}
.jp .uc-side p{color:var(--mute);font-size:15px;line-height:1.7;max-width:44ch}

/* pricing */
.jp .bill{display:inline-flex;border:1px solid var(--line);gap:3px}
.jp .bill button{font:500 13.5px 'Geist Sans',sans-serif;color:var(--mute);background:transparent;border:0;cursor:pointer;padding:9px 18px;display:inline-flex;gap:8px;align-items:center}
.jp .bill button[aria-pressed="true"]{background:var(--brand);color:#fff}
.jp .bill .bdg{font-family:'Geist Mono',monospace;font-size:10.5px;background:rgba(255,196,35,.18);color:var(--amber);padding:2px 7px}
.jp .bill button[aria-pressed="true"] .bdg{background:rgba(255,255,255,.2);color:#fff}
.jp .plans{display:grid;grid-template-columns:repeat(4,1fr);gap:18px;margin-top:48px;align-items:stretch}
.jp .plan{background:#fff;color:#0B0B0B;padding:28px 26px 0;display:flex;flex-direction:column;border:1px solid transparent}
.jp .plan.hot{background:var(--brand);color:#fff}
.jp .plan .t-top{display:flex;gap:14px;align-items:center;padding-bottom:20px;border-bottom:1px solid rgba(0,0,0,.14)}
.jp .plan.hot .t-top{border-bottom-color:rgba(255,255,255,.35)}
.jp .plan .t-ic{width:44px;height:44px;flex:none;display:grid;place-items:center;background:#0B0B0B;color:#fff}
.jp .plan.hot .t-ic{background:#fff;color:var(--brand)}
.jp .plan .t-name{font-size:21px;font-weight:600;letter-spacing:-.01em}
.jp .plan .t-sub{font-size:13px;color:#6E6E6E}
.jp .plan.hot .t-sub{color:rgba(255,255,255,.8)}
.jp .plan .price{font-family:'Geist Pixel',monospace;font-size:36px;margin:24px 0 4px;line-height:1}
.jp .plan .price small{font-family:'Geist Sans',sans-serif;font-size:14px;color:#8A8A86}
.jp .plan.hot .price small{color:rgba(255,255,255,.75)}
.jp .plan ul{list-style:none;margin:18px 0 28px;display:grid;gap:12px;flex:1}
.jp .plan li{font-size:14.5px;line-height:1.55;color:#333;padding-inline-start:20px;position:relative}
.jp .plan li::before{content:'';position:absolute;left:0;top:8px;width:8px;height:8px;background:#0B0B0B}
.jp .plan.hot li{color:#fff}
.jp .plan.hot li::before{background:#fff}
.jp .plan .lead{font-weight:600;color:#0B0B0B!important}
.jp .plan.hot .lead{color:#fff!important}
.jp .plan .btn{width:calc(100% + 52px);margin:auto -26px 0;height:54px}
.jp .pnote-line{font-family:'Geist Mono',monospace;font-size:12px;color:var(--faint);text-align:center;margin-top:24px}
.jp .pnote-line b{color:var(--muted);font-weight:500}

/* faq white slab */
.jp .faqslab{background:#fff;color:#0B0B0B;margin-top:100px;padding:96px 0 104px;position:relative}
.jp .faqslab h2{font-family:'Geist Pixel',monospace;font-weight:400;text-align:center;font-size:clamp(36px,5vw,60px);line-height:1.25;margin:0 0 52px}
.jp .faq{max-width:880px;margin-inline:auto;border-top:1px solid #D9D9D9}
.jp .faq details{border-bottom:1px solid #D9D9D9}
.jp .faq summary{cursor:pointer;list-style:none;display:flex;align-items:baseline;gap:20px;padding:22px 6px;font-size:17.5px;font-weight:500}
.jp .faq summary::-webkit-details-marker{display:none}
.jp .faq summary::after{content:'+';margin-inline-start:auto;font-family:'Geist Mono',monospace;color:#0B0B0B}
.jp .faq details[open ] summary::after{content:'−'}
.jp .faq .a{padding:0 28px 26px 6px;font-size:15.5px;line-height:1.75;color:#4C4C48;max-width:72ch}
.jp .pix-corner{position:absolute;top:0;width:180px;height:64px;pointer-events:none}

/* final */
.jp .final{padding:140px 0 110px;text-align:center}
.jp .final h2{font-family:'Geist Pixel',monospace;font-weight:400;font-size:clamp(42px,7vw,88px);line-height:1.22;margin:0 auto 22px;max-width:18ch}
.jp .final p{color:var(--mute);font-size:17.5px;max-width:46ch;margin:0 auto 38px;line-height:1.7}

/* footer (inline — no external footer component) */
.jp footer{background:#000;border-top:1px solid var(--line2);padding:72px 0 0;overflow:hidden}
.jp .foot-grid{display:grid;grid-template-columns:1.6fr 1fr 1fr 1.2fr;gap:48px}
.jp .foot-brand p{color:var(--muted);font-size:14.5px;margin:16px 0 0;line-height:1.7;max-width:30ch}
.jp footer h3{font-size:14px;margin:0 0 18px;font-weight:500}
.jp footer ul{list-style:none;display:grid;gap:12px}
.jp footer a{color:var(--mute);text-decoration:none;font-size:14.5px}
.jp footer a:hover{color:var(--ink)}
.jp .foot-tree{border:1px solid var(--line2);padding:16px;position:relative}
.jp .foot-tree .ft-top{display:flex;justify-content:flex-end;gap:18px;font-family:'Geist Mono',monospace;font-size:11px;color:var(--mute);margin-bottom:8px}
.jp .foot-tree .ft-cap{font-family:'Geist Mono',monospace;font-size:11px;color:var(--faint);margin-top:8px;text-align:right}
.jp .foot-base{display:flex;flex-wrap:wrap;gap:16px;align-items:baseline;font-family:'Geist Mono',monospace;font-size:12px;color:var(--faint);border-top:1px solid var(--line2);padding:24px 0 30px;margin-top:8px}
.jp .foot-base .right{margin-inline-start:auto}
.jp .footmark{
  font-family:'Geist Pixel',monospace;font-size:clamp(64px,13vw,190px);line-height:.85;text-align:center;
  color:rgba(255,255,255,.09);transform:translateY(24%);white-space:nowrap;user-select:none;overflow:hidden;
}

.jp .steps{display:grid;grid-template-columns:repeat(3,1fr);gap:18px;margin-top:48px}
.jp .step{border:1px solid var(--line);padding:28px;background:var(--panel)}
.jp .step .n{font-family:'Geist Mono',monospace;font-size:12px;color:var(--brand)}
.jp .step h3{font-size:21px;font-weight:600;letter-spacing:-.01em;margin:14px 0 10px}
.jp .step p{color:var(--mute);font-size:15px;line-height:1.7}
.jp .lede{color:var(--mute);font-size:17px;line-height:1.7;max-width:56ch;margin-top:16px}
.jp .srows{border-top:1px solid var(--line);margin-top:48px}
.jp .srow{display:grid;grid-template-columns:64px 1fr 1.3fr;gap:24px;align-items:baseline;padding:24px 4px;border-bottom:1px solid var(--line)}
.jp .srow .no{font-family:'Geist Mono',monospace;font-size:13px;color:var(--brand)}
.jp .srow .t{font-weight:600;font-size:19px;letter-spacing:-.01em}
.jp .srow .d{color:var(--mute);font-size:15.5px;line-height:1.7}
@media (max-width:980px){
  .jp .steps{grid-template-columns:1fr}
  .jp .srow{grid-template-columns:44px 1fr}
  .jp .srow .d{grid-column:2}
  .jp .feat-grid,.jp .uc-grid,.jp .decay,.jp .whyrag{grid-template-columns:1fr}
  .jp .feat{border-inline-end:none!important;border-bottom:1px solid var(--line2)}
  .jp .plans{grid-template-columns:1fr 1fr}
  .jp .cells{grid-template-columns:repeat(3,1fr)}
  .jp .bstats{grid-template-columns:1fr 1fr}
  .jp .slab .grid{grid-template-columns:1fr}
  .jp .a-row3,.jp .a-row4{grid-template-columns:1fr 1fr}
  .jp .bench-row{grid-template-columns:1.2fr 1fr 1fr}
  .jp .bench-row>div:last-child{display:none}
  .jp .foot-grid{grid-template-columns:1fr 1fr}
  .jp .nlinks a{display:none}
  .jp .hex-stage{height:560px}
  .jp .hex-chip.tl,.jp .hex-chip.bl{left:4%}
  .jp .hex-chip.tr,.jp .hex-chip.br{right:4%}
}
@media (max-width:560px){.jp .plans,.jp .bstats{grid-template-columns:1fr}}
@media (prefers-reduced-motion:reduce){
  .jp *{transition:none!important;animation:none!important}
  .jp .rv{opacity:1;transform:none}
}
`;

type Billing = 'weekly' | 'monthly' | 'annual';

const PRICES: Record<string, Record<Billing, string>> = {
  supporter: { weekly: '$0.75', monthly: '$4', annual: '$32' },
  plus: { weekly: '$1.89', monthly: '$10', annual: '$80' },
};
const PER: Record<Billing, string> = { weekly: '/week', monthly: '/month', annual: '/year' };
const BILLING: { value: Billing; label: string; badge?: string }[] = [
  { value: 'weekly', label: 'Weekly' },
  { value: 'monthly', label: 'Monthly' },
  { value: 'annual', label: 'Annual', badge: '4 mos free' },
];

const STEPS = [
  { n: '.01', t: 'Divide', d: 'Your file is cut into pieces on your device. No single piece means anything on its own.' },
  { n: '.02', t: 'Seal', d: 'Each piece is encrypted with your key before it leaves. What travels is sealed.' },
  { n: '.03', t: 'Share by thread', d: 'One link, one person. Cut the thread and access ends — no copies left behind.' },
];

const SECURITY_ROWS = [
  { n: '/01', t: 'Encrypted on your device', d: 'Files are sealed in your browser before upload. Our servers only ever store ciphertext.' },
  { n: '/02', t: 'Bring your own key', d: 'Use your own key, or the vault generates one. Either way it stays with you — never with us.' },
  { n: '/03', t: 'Passkeys & biometrics', d: 'Sign in with a passkey. Sensitive actions like deleting or sharing ask again before they happen.' },
  { n: '/04', t: 'Honest about limits', d: 'Some account metadata (like timing and counts) is visible to us. Losing your recovery phrase means losing access — there is no backdoor.' },
];

const CMP_ROWS: [string, string][] = [
  ['Provider can read, scan & train on your files', 'Ciphertext before it leaves your device'],
  ['One breach exposes everything, names included', 'A breach yields noise — chunks without keys'],
  ['Sharing multiplies uncontrolled copies', 'Threads you can cut in one click'],
  ['You rent access; they keep the keys', 'Your key, your storage, your rules (BYOK)'],
];

const BENCH_ROWS: [string, string, string, string][] = [
  ['Files readable by provider', '0%', '100%', '100%'],
  ['Keys held by provider', '0%', '100%', '100%'],
  ['Breach exposes your files', '0%', '100%', '100%'],
  ['Revocation stops access', '100%', 'Partial', 'None'],
];
const BENCH_BARS: [string, string, string][] = [
  ['1%', '100%', '100%'],
  ['1%', '100%', '100%'],
  ['1%', '100%', '100%'],
  ['100%', '45%', '5%'],
];

const FAQS = [
  {
    q: 'How is this different from Drive or Dropbox?',
    a: 'Ordinary clouds store your files readable, so they can search, preview, and comply with requests about them. SquidCloud seals files on your device first. Our servers only ever hold ciphertext and cannot open what they store — for anyone, including us.',
  },
  {
    q: 'What is Bring Your Own Key (BYOK)?',
    a: 'You can encrypt with a key you supply yourself, instead of the vault master key. SquidCloud only starts new uploads when your vault is unlocked or BYOK is active — older uploads that relied on the server are refused.',
  },
  {
    q: 'What happens if I lose my vault key?',
    a: 'Sealed files cannot be opened without it — including by us. That is the trade-off of keeping you in control: no backdoor, no support recovery. Keep your recovery phrase somewhere safe, separate from your devices.',
  },
  {
    q: 'Is it really free?',
    a: 'Yes. SquidCloud is free and open source, with unlimited storage. Paid plans only raise limits — bigger files, more uploads a day, more API tokens, faster queues. Privacy is never paywalled.',
  },
];

const HEXMARK = ['.XXX.', 'XXXXX', 'XX.XX', 'X.X.X', 'XX.XX', 'XXXXX', '.XXX.'];

function PixelMark({ size = 26 }: { size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 40 40" aria-hidden="true">
      <g fill="#fff">
        <rect x="15" y="2" width="10" height="10" /><rect x="2" y="15" width="10" height="10" />
        <rect x="15" y="15" width="10" height="10" /><rect x="28" y="15" width="10" height="10" />
        <rect x="15" y="28" width="10" height="10" />
      </g>
    </svg>
  );
}

/** Dense pixel tree drawn as square particles along recursive branches (canvas). */
function PixelTree({ w = 720, h = 460, seed = 7 }: { w?: number; h?: number; seed?: number }) {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const canvas = ref.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    const S = 2;
    ctx.setTransform(S, 0, 0, S, 0, 0);
    ctx.clearRect(0, 0, w, h);
    let sd = seed >>> 0;
    const rnd = () => {
      sd |= 0;
      sd = (sd + 0x6d2b79f5) | 0;
      let t = Math.imul(sd ^ (sd >>> 15), 1 | sd);
      t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
      return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
    const k = w / 720;
    const soilY = h * 0.8;
    const tips: [number, number, number][] = [];
    const col = (depth: number) => {
      const r = rnd();
      if (depth <= 0) return '#E63E0D';
      if (depth <= 2) return '#FF571A';
      if (depth <= 4) return r < 0.6 ? '#FF571A' : '#FF8A3D';
      if (depth <= 5) return r < 0.55 ? '#FF8A3D' : '#FFC423';
      return r < 0.7 ? '#FFC423' : '#FF8A3D';
    };
    const sq = (x: number, y: number, sz: number, c: string) => {
      ctx.fillStyle = c;
      ctx.fillRect(x - sz / 2, y - sz / 2, sz, sz);
    };
    const drawSeg = (x: number, y: number, ang: number, length: number, wid: number, depth: number, bend: number) => {
      const steps = Math.max(2, Math.floor(length / 3));
      let a = ang;
      let px = x;
      let py = y;
      for (let s2 = 0; s2 <= steps; s2++) {
        if (py < 16) break;
        const t = s2 / steps;
        const sz = Math.max(2.5, wid * (1 - t * 0.3));
        sq(px + (rnd() - 0.5) * 2, py + (rnd() - 0.5) * 2, sz, col(depth) as string);
        px += Math.cos(a) * 3;
        py += Math.sin(a) * 3;
        a += bend;
      }
      return { x: px, y: py, a };
    };
    const seg = (x1: number, y1: number, x2: number, y2: number, w1: number, w2: number) => {
      const steps = Math.max(2, Math.floor(Math.hypot(x2 - x1, y2 - y1) / 3));
      for (let s2 = 0; s2 <= steps; s2++) {
        const t = s2 / steps;
        const sz = Math.max(2.5, w1 + (w2 - w1) * t);
        sq(x1 + (x2 - x1) * t + (rnd() - 0.5) * 2, y1 + (y2 - y1) * t + (rnd() - 0.5) * 2, sz, col(0) as string);
      }
    };
    const branch = (x: number, y: number, ang: number, length: number, wid: number, depth: number) => {
      const bend = (rnd() - 0.5) * 0.012;
      const end = drawSeg(x, y, ang, length, wid, depth, bend);
      if (depth >= 5 || length < 12 * k || end.y < 34 || (depth >= 4 && rnd() < 0.3)) {
        tips.push([end.x, end.y, depth]);
        return;
      }
      const n = depth < 2 && rnd() < 0.3 ? 3 : 2;
      for (let q = 0; q < n; q++) {
        const off = n === 2 ? (q - 0.5) * 2 * (0.2 + rnd() * 0.24) : (q - 1) * (0.34 + rnd() * 0.16);
        let na = Math.max(-2.85, Math.min(-0.3, end.a + off));
        na += (-Math.PI / 2 - na) * 0.06;
        branch(end.x, end.y, na, length * (0.68 + rnd() * 0.18), Math.max(2.5 * k, wid - 1), depth + 1);
      }
    };
    // S-curved trunk
    const pts: [number, number][] = [
      [w * 0.5, soilY],
      [w * 0.478, soilY - h * 0.113],
      [w * 0.503, soilY - h * 0.209],
      [w * 0.492, soilY - h * 0.296],
    ];
    for (let s2 = 0; s2 < pts.length - 1; s2++) {
      seg(pts[s2][0], pts[s2][1], pts[s2 + 1][0], pts[s2 + 1][1], (13 - s2 * 2.5) * k, (13 - (s2 + 1) * 2.5) * k);
    }
    // roots along the soil
    for (const sgn of [-1, 1]) {
      for (let i2 = 0; i2 < 9; i2++) {
        sq(w * 0.5 + sgn * i2 * 7 * k, soilY - 2 + (rnd() - 0.5) * 3, Math.max(2.5, (7 - i2 * 0.45) * k), '#E63E0D');
      }
    }
    // tiered primary branches (bonsai pad structure)
    branch(pts[1][0], pts[1][1], -0.66, h * 0.257, 6 * k, 1);
    branch(pts[2][0], pts[2][1], -2.41, h * 0.265, 6 * k, 1);
    branch(pts[2][0], pts[2][1], -0.98, h * 0.226, 6 * k, 1);
    branch(pts[3][0], pts[3][1], -2.07, h * 0.183, 5 * k, 2);
    branch(pts[3][0], pts[3][1], -1.49, h * 0.17, 6 * k, 2);
    // foliage pads at tips: flattened pixel clusters
    for (const [x, y, depth] of tips) {
      for (let i2 = 0; i2 < 24; i2++) {
        const a = rnd() * Math.PI * 2;
        const rr = Math.sqrt(rnd());
        const px2 = x + Math.cos(a) * rr * 44 * k;
        const py2 = y + Math.sin(a) * rr * 12 * k;
        if (py2 < 14) continue;
        const sz = (2.5 + rnd() * 3.5) * Math.max(0.6, k);
        sq(px2, py2, sz, rnd() < 0.06 ? '#FFFFFF' : (col(depth + 2) as string));
      }
    }
    // soil + pebbles
    ctx.fillStyle = '#201D19';
    ctx.fillRect(w * 0.3, soilY - 6 * k, w * 0.4, 8 * k);
    for (let i2 = 0; i2 < 90; i2++) {
      sq(w * 0.31 + rnd() * w * 0.38, soilY - 5 * k + rnd() * 6 * k, (1.5 + rnd() * 2.5) * k, rnd() < 0.5 ? '#8A8171' : '#4A4438');
    }
    // shallow pot: rim, orange rule, trapezoid body, feet
    const rimY = soilY + 2 * k;
    const rimH = 16 * k;
    ctx.fillStyle = '#2E2E30';
    ctx.fillRect(w * 0.275, rimY, w * 0.45, rimH);
    ctx.fillStyle = '#4A4A4E';
    ctx.fillRect(w * 0.275, rimY, w * 0.45, 3 * k);
    ctx.fillStyle = '#FF571A';
    ctx.fillRect(w * 0.275, rimY + rimH - 4 * k, w * 0.45, 4 * k);
    const topW = w * 0.42;
    const botW = w * 0.36;
    const potH = h * 0.1;
    for (let row = 0; row < potH; row++) {
      const t = row / potH;
      const ww = topW + (botW - topW) * t;
      const shade = Math.round(38 - 12 * t);
      ctx.fillStyle = `rgb(${shade},${shade},${shade + 2})`;
      ctx.fillRect((w - ww) / 2, rimY + rimH + row, ww, 1);
    }
    ctx.fillStyle = '#1C1C1E';
    ctx.fillRect(w * 0.36, rimY + rimH + potH, 44 * k, 9 * k);
    ctx.fillRect(w * 0.6, rimY + rimH + potH, 44 * k, 9 * k);
  }, [w, h, seed]);
  return <canvas ref={ref} width={w * 2} height={h * 2} style={{ width: '100%', height: 'auto', display: 'block' }} aria-hidden="true" />;
}

export default function Index() {
  const { user } = useAuth();
  const [billing, setBilling] = useState<Billing>('monthly');
  const to = user ? '/dashboard' : '/auth?tab=signup';

  useEffect(() => {
    const els = document.querySelectorAll('.jp .rv');
    const io = new IntersectionObserver(
      (entries) =>
        entries.forEach((e) => {
          if (e.isIntersecting) {
            e.target.classList.add('in');
            io.unobserve(e.target);
          }
        }),
      { threshold: 0.12, rootMargin: '0px 0px -8% 0px' },
    );
    els.forEach((el) => io.observe(el));
    return () => io.disconnect();
  }, []);

  return (
    <div className="jp">
      <style>{CSS}</style>

      <header className="wrap">
        <nav aria-label="Primary">
          <Link to="/" className="brand" aria-label="SquidCloud home">
            <PixelMark size={26} />
            <b>SquidCloud</b>
          </Link>
          <div className="nlinks">
            <Link to="/pricing">Pricing</Link>
            <Link to="/help/docs">Docs</Link>
            <a href={REPO} target="_blank" rel="noreferrer noopener">GitHub</a>
          </div>
          <div className="nactions">
            {!user && <Link to="/auth" className="btn btn-d btn-nav">Log In</Link>}
            <Link to={to} className="btn btn-w btn-nav">{user ? 'Dashboard' : 'Sign Up'}</Link>
          </div>
        </nav>
      </header>

      <main>
        <section className="hero">
          <div className="tree-bg" aria-hidden="true">
            <PixelTree w={720} h={460} seed={11} />
          </div>
          <div className="wrap">
            <p className="announce rv">
              Zero-knowledge cloud storage — free &amp; open source.
              <br />
              Pay only for speed. Your files stay yours →
            </p>
            <h1 className="rv rv-d1">The Vault Behind Your Company&rsquo;s Files</h1>
            <p className="sub rv rv-d2">
              SquidCloud is cloud storage that keeps your files private. They are encrypted on
              your device first, so only you can open them — on the web, phone, and desktop.
            </p>
            <div className="acts rv rv-d2">
              <span className="split">
                <a className="btn btn-w" href={REPO} target="_blank" rel="noreferrer noopener">Self-host free</a>
                <Link className="btn btn-b" to={to}>Sign Up</Link>
              </span>
            </div>
            <p className="note rv rv-d2">
              <b>Free forever.</b> Unlimited storage. No card required.
            </p>
          </div>

          <div className="wrap">
            <div className="cells" aria-hidden="true">
              <div className="px">SEALED</div>
              <div className="s">zero-knowledge</div>
              <div>VAULT</div>
              <div className="m">ciphertext</div>
              <div>THREADS</div>
              <div className="px">OPEN SRC</div>
            </div>
            <div className="bstats">
              <div className="bstat"><div className="num">0</div><p className="lab">Passwords stored</p></div>
              <div className="bstat"><div className="num">256-bit</div><p className="lab">AES-GCM encryption</p></div>
              <div className="bstat"><div className="num">1</div><p className="lab">Key — only yours</p></div>
              <div className="bstat"><div className="num">100%</div><p className="lab">Open source to audit</p></div>
            </div>
          </div>
        </section>

        <section className="slab">
          <div className="wrap grid">
            <div className="rv">
              <h2>Ordinary cloud keeps your files readable. SquidCloud seals them.</h2>
              <p>
                Other clouds store your files open — searchable, previewable, and
                available to whoever asks. SquidCloud seals first, then stores.
                There is nothing here to scan.
              </p>
            </div>
            <div className="cmpt rv rv-d1">
              <div className="ch"><div className="w">Ordinary cloud</div><div className="f">SquidCloud</div></div>
              {CMP_ROWS.map(([l, r]) => (
                <div className="cr" key={l}><div>{l}</div><div>{r}</div></div>
              ))}
            </div>
          </div>
        </section>

        <section className="secwrap vlines">
          <div className="wrap">
            <div className="rv">
              <p className="sectag">// How it works //</p>
              <h2 className="sectitle">Three steps. That&rsquo;s the whole trick.</h2>
            </div>
            <div className="steps">
              {STEPS.map((s, i) => (
                <div className={`step rv${i === 1 ? ' rv-d1' : i === 2 ? ' rv-d2' : ''}`} key={s.n}>
                  <div className="n">{s.n}</div>
                  <h3>{s.t}</h3>
                  <p>{s.d}</p>
                </div>
              ))}
            </div>
          </div>
        </section>

        <section className="secwrap vlines" id="security">
          <div className="wrap">
            <div className="rv">
              <p className="sectag">// Security //</p>
              <h2 className="sectitle">Private by design, not by policy.</h2>
              <p className="lede">
                Policies change. Architecture doesn&rsquo;t. SquidCloud is built so that
                reading your files is never an option it offers — to you, or to anyone.
              </p>
            </div>
            <div className="srows rv">
              {SECURITY_ROWS.map((r) => (
                <div className="srow" key={r.n}>
                  <span className="no">{r.n}</span>
                  <span className="t">{r.t}</span>
                  <p className="d">{r.d}</p>
                </div>
              ))}
            </div>
          </div>
        </section>

        <section className="secwrap vlines" style={{ paddingTop: 96 }}>
          <div className="wrap">
            <p className="sectag rv" style={{ textAlign: 'center' }}>// Features //</p>
            <h2 className="sectitle rv" style={{ textAlign: 'center', marginInline: 'auto' }}>Everything You Need To Store Files Only You Can Open</h2>

            <div className="feat-grid rv">
              <div className="feat">
                <h3>Sealed By<br />Default</h3>
                <p>Encryption happens before upload, not after. There is no readable copy to breach, subpoena, or misuse.</p>
                <div className="visual"><div className="pct"><div className="n">100%</div><div className="l">sealed on device</div></div></div>
              </div>
              <div className="feat">
                <h3>Scattered<br />Like Magic</h3>
                <p>Pieces rest apart across SquidCloud clusters, S3-compatible buckets, or B2 — resumable on the way up, parallel on the way down.</p>
                <div className="visual">
                  <svg viewBox="0 0 520 170" fill="none" aria-hidden="true" style={{ width: '100%', height: 'auto' }}>
                    <g stroke="#F2F2F0" strokeWidth="1.8">
                      <path d="M180 40 L260 75 L180 110 L100 75 Z" />
                      <path d="M360 40 L440 75 L360 110 L280 75 Z" />
                      <path d="M270 95 L350 130 L270 165 L190 130 Z" />
                      <path d="M180 110 L180 150 M360 110 L360 150 M270 165 L270 200" stroke="#62625E" />
                    </g>
                    <g fill="#F2F2F0" fontFamily="'Geist Mono',monospace" fontSize="13" textAnchor="middle">
                      <text x="180" y="82">chunk</text>
                      <text x="360" y="82">sealed</text>
                      <text x="270" y="138">vault</text>
                    </g>
                    <path d="M260 75 L280 75" stroke="#FF571A" strokeWidth="2" strokeDasharray="0.1 8" strokeLinecap="round" />
                  </svg>
                </div>
              </div>
              <div className="feat">
                <h3>Recall<br />Everything</h3>
                <p>Reassemble any archive from its pieces — unlocked by passkey or biometrics, opened only on your device, nowhere else.</p>
                <div className="visual">
                  <PixelTree w={520} h={190} seed={23} />
                </div>
              </div>
              <div className="feat">
                <h3>Instant<br />Revoke</h3>
                <p style={{ color: 'var(--brand)', fontFamily: "'Geist Pixel',monospace", fontSize: 17 }}>Always &lt; 1s</p>
                <div className="visual bars">
                  <div className="bar-track"><div className="bar-fill" style={{ width: '22%' }} /></div>
                  <div className="bar-track"><div className="bar-fill w" style={{ width: '64%' }} /></div>
                  <div className="bar-track"><div className="bar-fill y" style={{ width: '38%' }} /></div>
                  <div className="bar-track"><div className="bar-fill" style={{ width: '81%' }} /></div>
                </div>
              </div>
              <div className="feat">
                <h3>Parallel<br />Seal Pipelines</h3>
                <p>No chained waits. Every chunk seals the moment it lands, so large archives stay fast under load.</p>
                <div className="visual">
                  <svg viewBox="0 0 520 140" fill="none" aria-hidden="true" style={{ width: '100%', height: 'auto' }}>
                    <path d="M260 20 L400 70 L260 120 L120 70 Z" stroke="#F2F2F0" strokeWidth="1.8" />
                    <path d="M150 78 L260 128 L370 78" stroke="#FF571A" strokeWidth="5" />
                    <path d="M235 62 L285 62 L275 76 L245 76 Z" fill="#FF571A" />
                  </svg>
                </div>
              </div>
              <div className="feat">
                <h3>Archive<br />Assembly</h3>
                <p>Assembles pieces, keys, and threads into your original archive — deterministically, on your device.</p>
                <div className="visual">
                  <div style={{ border: '1px solid var(--line)', padding: 18, background: 'var(--panel)' }}>
                    <div style={{ fontSize: 14, color: 'var(--mute)', marginBottom: 14 }}>Seal Pipeline</div>
                    <div className="pipe"><span className="y">Encryption</span><span className="w">Scattering</span><span className="o">Ownership</span></div>
                  </div>
                </div>
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'center', marginTop: 40 }}>
              <span className="split rv">
                <Link className="btn btn-w" to={!user ? '/auth?tab=signup' : '/dashboard'}>Get started free</Link>
                <Link className="btn btn-b" to={!user ? '/auth?tab=signup' : '/dashboard'}>Sign Up</Link>
              </span>
            </div>
          </div>
        </section>

        <section className="secwrap vlines">
          <div className="wrap decay">
            <div className="rv">
              <p className="sectag" style={{ marginBottom: 20 }}>// Exposure Decay //</p>
              <h2 style={{ fontFamily: "'Geist Pixel',monospace", fontWeight: 400, fontSize: 'clamp(32px,4.2vw,52px)', lineHeight: 1.3, marginBottom: 26, maxWidth: '16ch' }}>
                Readable Storage Is The Real Bottleneck
              </h2>
              <ul>
                <li>Plaintext at rest is a liability you never chose</li>
                <li>Growing archives widen every breach&rsquo;s blast radius</li>
                <li>Escrowed keys turn one breach into every file</li>
                <li>Result: your archive is only as safe as their worst day</li>
              </ul>
            </div>
            <div className="chart rv rv-d1">
              <div className="ct">Exposure vs Archive size</div>
              <svg viewBox="0 0 560 280" fill="none" aria-hidden="true" style={{ width: '100%', height: 'auto' }}>
                <path d="M60 20 V240 M60 240 H540" stroke="rgba(255,255,255,.18)" strokeWidth="1" />
                <path d="M60 180 C 220 140 400 200 540 225 L540 240 L60 240 Z" fill="rgba(255,255,255,.07)" />
                <path d="M60 225 L540 225" stroke="#FF571A" strokeWidth="2.5" />
                <path d="M60 180 C 220 140 400 200 540 225" stroke="#F2F2F0" strokeWidth="2" />
                <path d="M60 150 C 240 120 420 110 540 105" stroke="#FFC423" strokeWidth="2" />
                <g fill="#9D9D99" fontFamily="'Geist Mono',monospace" fontSize="11">
                  <text x="70" y="258">1 GB</text><text x="260" y="258">100 GB</text><text x="480" y="258">10 TB</text>
                  <text x="498" y="218" fill="#FF571A">0%</text><text x="488" y="198" fill="#F2F2F0">100%</text>
                </g>
              </svg>
              <div className="legend">
                <span><i style={{ background: '#FF571A' }} />SquidCloud</span>
                <span><i style={{ background: '#F2F2F0' }} />Ordinary cloud</span>
                <span><i style={{ background: '#FFC423' }} />Plain upload</span>
              </div>
            </div>
          </div>

          <div className="wrap hex-sec" style={{ marginTop: 88 }}>
            <div className="hex-stage rv">
              <svg width="520" height="480" viewBox="0 0 520 480" fill="none" aria-hidden="true" style={{ maxWidth: '92vw' }}>
                <g stroke="#FF571A" fill="none">
                  <polygon points="260,20 460,130 460,350 260,460 60,350 60,130" opacity=".9" />
                  <polygon points="260,55 425,148 425,332 260,425 95,332 95,148" opacity=".65" />
                  <polygon points="260,90 390,165 390,315 260,390 130,315 130,165" opacity=".45" />
                  <polygon points="260,125 355,182 355,298 260,355 165,298 165,182" opacity=".3" />
                </g>
                <g>
                  {HEXMARK.map((row, ry) =>
                    row.split('').map((ch, rx) =>
                      ch === 'X' ? <rect key={`${rx}-${ry}`} x={220 + rx * 16} y={184 + ry * 16} width="16" height="16" fill="#FFFFFF" /> : null,
                    ),
                  )}
                  <rect x="252" y="232" width="16" height="16" fill="#0B0B0B" />
                </g>
              </svg>
              <div className="hex-chip tl"><div className="cl">Chunks sealed</div><div className="cv">100%</div></div>
              <div className="hex-chip tr"><div className="cl">Keys uploaded</div><div className="cv">0</div></div>
              <div className="hex-chip bl"><div className="cl">Passwords stored</div><div className="cv">0</div></div>
              <div className="hex-chip br"><div className="cl">Readable by us</div><div className="cv">Never</div></div>
            </div>
          </div>

          <div className="wrap whyrag">
            <div className="rv">
              <p className="sectag" style={{ marginBottom: 20 }}>// Why ordinary cloud breaks //</p>
              <h2>
                Cloud Storage Was Built For Sharing. Stateless By Design.
                <span className="hl">Your Files Need Sealed Context &amp; Control.</span>
              </h2>
              <Link className="btn btn-w" to={!user ? '/auth?tab=signup' : '/dashboard'}>Get started free</Link>
            </div>
            <div className="rv rv-d1" aria-hidden="true">
              <PixelTree w={520} h={340} seed={31} />
            </div>
          </div>
        </section>

        <section className="secwrap vlines">
          <div className="wrap">
            <h2 className="sectitle rv" style={{ textAlign: 'center', marginInline: 'auto' }}>Core Architecture</h2>
            <div className="arch-flow rv">
              <div className="a-box hot">Seal Input</div>
              <div className="a-arrow">↓</div>
              <div className="a-box">Chunking + Encryption <span className="sub">(AES-GCM, AAD-bound — raw key never uploaded)</span></div>
              <div className="a-arrow">↓</div>
              <div className="a-box">Names + Metadata, Sealed Too<span className="sub">(manifest encrypted with the vault key)</span></div>
              <div className="a-arrow">↓</div>
              <div className="a-row3">
                <div className="a-box">Vault Resolution<span className="sub">(passkey · biometric · master password)</span></div>
                <div className="a-box">Seal Unit Creation<span className="sub">( per-file salt · HKDF key · chunk manifest )</span></div>
                <div className="a-box">Share Routing<span className="sub">(wrapped keys · revocable threads)</span></div>
              </div>
              <div className="a-arrow">↓</div>
              <div className="a-row4">
                <div>Device</div><div>Transit</div><div>Cloud</div><div>Archive</div>
              </div>
              <div className="a-arrow">↓</div>
              <div className="a-box orange">Storage — Res54 chunks on B2 / S3, ciphertext only</div>
            </div>
          </div>
        </section>

        <section className="secwrap vlines" id="benchmarks">
          <div className="wrap">
            <div className="bench-head">
              <div className="rv">
                <h2 style={{ fontFamily: "'Geist Pixel',monospace", fontWeight: 400, fontSize: 'clamp(34px,4.6vw,56px)', lineHeight: 1.25, maxWidth: '15ch' }}>State Of The Art On Private Storage</h2>
                <p style={{ color: 'var(--mute)', maxWidth: '44ch', marginTop: 18, fontSize: 16, lineHeight: 1.7 }}>
                  SquidCloud seals before upload, so exposure stays at zero at every archive size —
                  while readable storage scales its risk with every file added.
                </p>
              </div>
              <div className="bench-side rv rv-d1">
                <div className="bs"><span>Provider-readable</span><b>0%</b></div>
                <div className="bs"><span>Ordinary cloud</span><b>100%</b></div>
                <div className="bs"><span>Plain upload</span><b>100%</b></div>
              </div>
            </div>

            <div className="bench-table rv">
              <div className="bench-row head"><div>Category</div><div>SquidCloud</div><div>Ordinary cloud</div><div>Plain upload</div></div>
              {BENCH_ROWS.map((row, i) => (
                <div className="bench-row" key={row[0]}>
                  <div>{row[0]}</div>
                  <div><span className="v">{row[1]}</span><div className="bar"><i className="o" style={{ width: BENCH_BARS[i][0] }} /></div></div>
                  <div><span className="v">{row[2]}</span><div className="bar"><i style={{ width: BENCH_BARS[i][1] }} /></div></div>
                  <div><span className="v">{row[3]}</span><div className="bar"><i style={{ width: BENCH_BARS[i][2] }} /></div></div>
                </div>
              ))}
            </div>
          </div>
        </section>

        <section className="secwrap vlines" id="usecases">
          <div className="wrap">
            <p className="sectag rv" style={{ textAlign: 'center' }}>// Use Cases //</p>
            <h2 className="sectitle rv" style={{ textAlign: 'center', marginInline: 'auto' }}>Built For People Who Need A Real Private Archive</h2>
            <div className="uc-grid rv">
              <div className="uc-list">
                <div className="on">Privacy-First Teams</div>
                <div>Founders &amp; Operators</div>
                <div>Creators &amp; Studios</div>
                <div>Families &amp; Estates</div>
                <div>Developers</div>
              </div>
              <div className="uc-side">
                <div>
                  <h3>With SquidCloud
                    <svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="#fff"><rect x="15" y="2" width="10" height="10"/><rect x="2" y="15" width="10" height="10"/><rect x="15" y="15" width="10" height="10"/><rect x="28" y="15" width="10" height="10"/><rect x="15" y="28" width="10" height="10"/></g></svg>
                  </h3>
                  <p>Builds a sealed archive of files, threads, and decisions so you always know exactly what exists — and who can open it.</p>
                </div>
                <div>
                  <h3>Without SquidCloud
                    <svg width="20" height="20" viewBox="0 0 40 40" aria-hidden="true"><g fill="#9D9D99"><rect x="4" y="4" width="12" height="12"/><rect x="24" y="4" width="12" height="12"/><rect x="4" y="24" width="12" height="12"/><rect x="24" y="24" width="12" height="12"/></g></svg>
                  </h3>
                  <p>Files sit readable across drives and inboxes, copy by copy — missing the thread, the key, and the whole picture.</p>
                </div>
              </div>
            </div>
            <div style={{ display: 'flex', justifyContent: 'center', marginTop: 36 }}>
              <span className="split rv">
                <Link className="btn btn-w" to={!user ? '/auth?tab=signup' : '/dashboard'}>Get started free</Link>
                <Link className="btn btn-b" to={!user ? '/auth?tab=signup' : '/dashboard'}>Sign Up</Link>
              </span>
            </div>
          </div>
        </section>

        <section className="secwrap vlines" id="pricing">
          <div className="wrap">
            <p className="px" style={{ color: 'var(--brand)', fontSize: 16, marginBottom: 18 }}>// Pricing //</p>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-end', gap: 24, flexWrap: 'wrap' }}>
              <h2 className="px" style={{ fontSize: 'clamp(36px,5vw,60px)', lineHeight: 1.25, maxWidth: '16ch' }}>Curated Plans For<br />Everyone</h2>
              <div className="bill" role="group" aria-label="Billing period">
                {BILLING.map((b) => (
                  <button key={b.value} type="button" aria-pressed={billing === b.value} onClick={() => setBilling(b.value)}>
                    {b.label}
                    {b.badge && <span className="bdg">{b.badge}</span>}
                  </button>
                ))}
              </div>
            </div>

            <div className="plans">
              <article className="plan rv">
                <div className="t-top">
                  <span className="t-ic"><svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="currentColor"><rect x="15" y="2" width="10" height="10"/><rect x="2" y="15" width="10" height="10"/><rect x="15" y="15" width="10" height="10"/><rect x="28" y="15" width="10" height="10"/><rect x="15" y="28" width="10" height="10"/></g></svg></span>
                  <span><span className="t-name">Free</span><br /><span className="t-sub">Unlimited storage, always</span></span>
                </div>
                <div className="price">$0<small> forever</small></div>
                <ul>
                  <li>Unlimited storage, forever</li>
                  <li>2 concurrent uploads &amp; downloads</li>
                  <li>1 GB max file size</li>
                  <li>20 file uploads a day</li>
                  <li>1,000 API tokens a day</li>
                </ul>
                <Link className="btn btn-d" to={to}>Get started</Link>
              </article>

              <article className="plan rv rv-d1">
                <div className="t-top">
                  <span className="t-ic"><svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="currentColor"><rect x="4" y="4" width="12" height="12"/><rect x="24" y="4" width="12" height="12"/><rect x="14" y="14" width="12" height="12"/><rect x="4" y="24" width="12" height="12"/><rect x="24" y="24" width="12" height="12"/></g></svg></span>
                  <span><span className="t-name">Supporter</span><br /><span className="t-sub">For serious creators</span></span>
                </div>
                <div className="price">{PRICES.supporter[billing]}<small>{PER[billing]}</small></div>
                <ul>
                  <li className="lead">Everything in Free, plus:</li>
                  <li>10 concurrent uploads &amp; downloads</li>
                  <li>12 GB max file size</li>
                  <li>50 file uploads a day</li>
                  <li>10,000 API tokens a day</li>
                  <li>Priority queue · custom domains</li>
                </ul>
                <Link className="btn btn-d" to={`/checkout?plan=supporter&billing=${billing}`}>Go Supporter</Link>
              </article>

              <article className="plan rv rv-d2">
                <div className="t-top">
                  <span className="t-ic"><svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="currentColor"><path d="M6 22 L22 6 L34 22 L22 34 Z M22 14 L28 22 L22 30 L16 22 Z" fillRule="evenodd" /></g></svg></span>
                  <span><span className="t-name">Supporter+</span><br /><span className="t-sub">For power users &amp; teams</span></span>
                </div>
                <div className="price">{PRICES.plus[billing]}<small>{PER[billing]}</small></div>
                <ul>
                  <li className="lead">Everything in Supporter, plus:</li>
                  <li>Unlimited concurrency, file size &amp; tokens</li>
                  <li>100 file uploads a day</li>
                  <li>Top priority queue</li>
                  <li>Always-active published sites</li>
                </ul>
                <Link className="btn btn-d" to={`/checkout?plan=supporter-plus&billing=${billing}`}>Go Unlimited</Link>
              </article>

              <article className="plan hot rv rv-d2">
                <div className="t-top">
                  <span className="t-ic"><svg width="22" height="22" viewBox="0 0 40 40" aria-hidden="true"><g fill="currentColor"><rect x="15" y="2" width="10" height="10"/><rect x="15" y="15" width="10" height="10"/><rect x="15" y="28" width="10" height="10"/><rect x="2" y="15" width="10" height="10"/><rect x="28" y="15" width="10" height="10"/></g></svg></span>
                  <span><span className="t-name">Enterprise</span><br /><span className="t-sub">For production teams</span></span>
                </div>
                <div className="price">Custom</div>
                <ul>
                  <li>Dedicated sealed infrastructure</li>
                  <li>Option to self-host</li>
                  <li>Priority support &amp; advisory</li>
                </ul>
                <Link className="btn btn-w" to={!user ? '/auth?tab=signup' : '/dashboard'}>Start now</Link>
              </article>
            </div>
            <p className="pnote-line">
              SquidCloud is <b>free and open source</b> — storage is never the limit. Paid plans only raise rate limits ·
              Crypto via MaxelPay, no card required
            </p>
          </div>
        </section>

        <section className="faqslab" id="faq">
          <svg className="pix-corner" style={{ left: 0 }} viewBox="0 0 180 64" aria-hidden="true">
            <g fill="#0B0B0B">
              <rect x="0" y="0" width="64" height="16" /><rect x="0" y="16" width="48" height="16" />
              <rect x="0" y="32" width="96" height="16" /><rect x="0" y="48" width="40" height="16" />
              <rect x="40" y="48" width="16" height="16" fill="#fff" /><rect x="56" y="32" width="16" height="16" fill="#fff" />
            </g>
            <rect x="16" y="0" width="16" height="16" fill="#FF571A" />
          </svg>
          <svg className="pix-corner" style={{ right: 0, transform: 'scaleX(-1)' }} viewBox="0 0 180 64" aria-hidden="true">
            <g fill="#0B0B0B">
              <rect x="0" y="0" width="64" height="16" /><rect x="0" y="16" width="48" height="16" />
              <rect x="0" y="32" width="96" height="16" /><rect x="0" y="48" width="40" height="16" />
              <rect x="40" y="48" width="16" height="16" fill="#fff" /><rect x="56" y="32" width="16" height="16" fill="#fff" />
            </g>
            <rect x="16" y="0" width="16" height="16" fill="#FF571A" />
          </svg>
          <div className="wrap">
            <h2 className="rv">Frequently Asked<br />Questions</h2>
            <div className="faq rv">
              {FAQS.map((f) => (
                <details key={f.q}>
                  <summary>{f.q}</summary>
                  <p className="a">{f.a}</p>
                </details>
              ))}
            </div>
          </div>
        </section>

        <section className="final wrap">
          <p className="px rv" style={{ color: 'var(--brand)', fontSize: 16, marginBottom: 20 }}>// Start //</p>
          <h2 className="rv rv-d1">Keep it yours.</h2>
          <p className="rv rv-d2">Open SquidCloud and seal your first file — free, in about a minute.</p>
          <div className="rv rv-d2" style={{ display: 'flex', gap: 12, justifyContent: 'center', flexWrap: 'wrap' }}>
            <span className="split">
              <a className="btn btn-w" href={REPO} target="_blank" rel="noreferrer noopener">Self-host free</a>
              <Link className="btn btn-b" to={to}>Sign Up</Link>
            </span>
          </div>
        </section>
      </main>

      <footer>
        <div className="wrap">
          <div className="foot-grid">
            <div className="foot-brand">
              <span className="brand">
                <PixelMark size={28} />
                <b>SquidCloud</b>
              </span>
              <p>Zero-knowledge cloud storage.<br />Your files, your keys, your infrastructure.</p>
            </div>
            <div>
              <h3>Product</h3>
              <ul>
                <li><a href="#pricing">Pricing</a></li>
                <li><a href="#faq">FAQ</a></li>
                <li><Link to="/help/docs">Documentation</Link></li>
              </ul>
            </div>
            <div>
              <h3>Trust</h3>
              <ul>
                <li><a href="#security">Security</a></li>
                <li><a href={REPO} target="_blank" rel="noreferrer noopener">Open source</a></li>
                <li><Link to="/privacy">Privacy policy</Link></li>
              </ul>
            </div>
            <div className="foot-tree">
              <div className="ft-top"><span>GitHub</span><span>Open source</span></div>
              <PixelTree w={520} h={300} seed={41} />
              <p className="ft-cap">© 2026 SquidCloud</p>
            </div>
          </div>
          <div className="foot-base">
            <span>© 2026 SquidCloud</span>
            <span>Sealed on your device. Open to audit.</span>
            <span className="right">Your files stay yours.</span>
          </div>
        </div>
        <div className="footmark" aria-hidden="true">SQUIDCLOUD</div>
      </footer>
    </div>
  );
}
