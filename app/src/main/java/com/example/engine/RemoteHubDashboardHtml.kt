package com.example.engine

/**
 * Generates the self-contained, zero-CDN HTML/CSS/JS web console for [RemoteHubServer].
 * Works 100% offline over LAN, Tailscale, WireGuard, or reverse proxy tunnels, and uses
 * strict DOM element creation (textContent) for all dynamic API fields to prevent XSS.
 */
internal object RemoteHubDashboardHtml {

    fun build(
        isAuthenticated: Boolean,
        usernameHint: String = "admin",
        mediaToken: String = ""
    ): String {
        return if (!isAuthenticated) {
            buildSignInPage(usernameHint)
        } else {
            buildConsolePage(mediaToken)
        }
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }

    private fun buildSignInPage(usernameHint: String): String {
        val safeHint = escapeHtml(usernameHint.ifBlank { "admin" })
        return """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8"/>
  <meta name="viewport" content="width=device-width,initial-scale=1"/>
  <meta name="color-scheme" content="dark"/>
  <title>OmniView Remote Hub • Sign In</title>
  <style>
    :root{
      --bg:#060a11;--panel:rgba(15,23,36,.88);--border:rgba(148,163,184,.16);
      --cyan:#22d3ee;--emerald:#10b981;--red:#f87171;--txt:#f1f5f9;--mut:#94a3b8;
    }
    *{box-sizing:border-box}
    body{
      margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;padding:20px;
      font-family:Inter,-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;
      color:var(--txt);background:
        radial-gradient(640px circle at 15% 12%,rgba(34,211,238,.16),transparent 60%),
        radial-gradient(520px circle at 85% 88%,rgba(16,185,129,.14),transparent 60%),
        var(--bg);
    }
    .shell{width:100%;max-width:420px}
    .card{
      background:var(--panel);backdrop-filter:blur(18px);-webkit-backdrop-filter:blur(18px);
      border:1px solid var(--border);border-radius:20px;padding:30px 28px;
      box-shadow:0 24px 64px rgba(0,0,0,.55),inset 0 1px 0 rgba(255,255,255,.06);
    }
    .brand-row{display:flex;align-items:center;gap:12px;margin-bottom:16px}
    .logo{
      width:44px;height:44px;border-radius:12px;display:grid;place-items:center;flex-shrink:0;
      background:linear-gradient(135deg,rgba(34,211,238,.22),rgba(16,185,129,.22));
      border:1px solid rgba(34,211,238,.38);color:var(--cyan);
    }
    .title{font-size:19px;font-weight:800;letter-spacing:-.02em;margin:0}
    .eco-pill{
      display:inline-flex;align-items:center;gap:5px;margin-top:4px;
      font-size:11px;font-weight:700;color:#6ee7b7;background:rgba(16,185,129,.12);
      border:1px solid rgba(16,185,129,.28);padding:2px 8px;border-radius:999px;
    }
    .sub{margin:0 0 22px;color:var(--mut);font-size:13px;line-height:1.5}
    label{display:block;font-size:11px;font-weight:700;color:var(--mut);margin-bottom:6px;text-transform:uppercase;letter-spacing:.06em}
    .field{margin-bottom:14px}
    .pw-wrap{position:relative}
    input{
      width:100%;padding:12px 14px;border-radius:12px;border:1px solid rgba(148,163,184,.22);
      background:#090f19;color:var(--txt);font-size:15px;outline:none;transition:border-color .15s,box-shadow .15s;
    }
    input:focus{border-color:var(--cyan);box-shadow:0 0 0 3px rgba(34,211,238,.16)}
    .eye{
      position:absolute;right:8px;top:50%;transform:translateY(-50%);
      background:transparent;border:none;color:var(--mut);font-size:12px;font-weight:700;
      cursor:pointer;padding:6px 10px;border-radius:8px;
    }
    .eye:hover{color:var(--txt);background:rgba(255,255,255,.06)}
    button.submit{
      width:100%;margin-top:4px;padding:13px 16px;border:none;border-radius:12px;
      background:linear-gradient(135deg,#22d3ee,#06b6d4);color:#04111a;
      font-weight:800;font-size:15px;cursor:pointer;transition:transform .12s,filter .15s;
    }
    button.submit:hover{filter:brightness(1.06)}
    button.submit:active{transform:scale(.99)}
    button.submit:disabled{opacity:.6;cursor:wait}
    .err{color:var(--red);font-size:13px;margin-top:12px;min-height:18px;font-weight:600}
    .foot{
      margin-top:16px;text-align:center;font-size:12px;color:#64748b;line-height:1.4;
    }
  </style>
</head>
<body>
  <div class="shell">
    <form class="card" onsubmit="return doLogin(event)">
      <div class="brand-row">
        <div class="logo" aria-hidden="true">
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>
            <circle cx="12" cy="11" r="3"/>
          </svg>
        </div>
        <div>
          <h1 class="title">OmniView Remote Hub</h1>
          <span class="eco-pill">Eco NVR • Repurposed Android</span>
        </div>
      </div>
      <p class="sub">Sign in to monitor live RTSP feeds, control ONVIF PTZ cameras, review motion alerts, and stream timeline clips.</p>
      <div class="field">
        <label for="usr">Username</label>
        <input id="usr" type="text" value="$safeHint" autocomplete="username" required/>
      </div>
      <div class="field">
        <label for="pwd">Password</label>
        <div class="pw-wrap">
          <input id="pwd" type="password" placeholder="Enter hub password" autocomplete="current-password" required autofocus/>
          <button type="button" id="eyeBtn" class="eye" onclick="toggleEye()">Show</button>
        </div>
      </div>
      <button type="submit" id="submitBtn" class="submit">Unlock Control Console</button>
      <div id="err" class="err" role="alert"></div>
    </form>
    <div class="foot">Local-first NVR hub • Zero cloud lock-in • Built to extend device lifespan</div>
  </div>
  <script>
    function toggleEye(){
      const p=document.getElementById('pwd');
      const b=document.getElementById('eyeBtn');
      const show=p.type==='password';
      p.type=show?'text':'password';
      b.textContent=show?'Hide':'Show';
    }
    async function doLogin(e){
      e.preventDefault();
      const err=document.getElementById('err');
      const btn=document.getElementById('submitBtn');
      err.textContent='';
      btn.disabled=true;
      btn.textContent='Verifying…';
      try{
        const r=await fetch('/api/login',{
          method:'POST',
          credentials:'same-origin',
          headers:{'Content-Type':'application/json'},
          body:JSON.stringify({
            username:document.getElementById('usr').value.trim(),
            password:document.getElementById('pwd').value
          })
        });
        const data=await r.json().catch(()=>({}));
        if(r.ok && data.ok){ location.reload(); }
        else{
          err.textContent=data.error||'Invalid username or password';
          btn.disabled=false;
          btn.textContent='Unlock Control Console';
        }
      }catch(ex){
        err.textContent='Could not reach hub over network';
        btn.disabled=false;
        btn.textContent='Unlock Control Console';
      }
      return false;
    }
  </script>
</body>
</html>
""".trimIndent()
    }

    private fun buildConsolePage(mediaToken: String): String {
        val safeMediaToken = escapeHtml(mediaToken)
        return """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8"/>
  <meta name="viewport" content="width=device-width,initial-scale=1"/>
  <meta name="color-scheme" content="dark"/>
  <title>OmniView Remote Hub</title>
  <style>
    :root{
      --bg:#060a11;--bg2:#0b1220;--panel:#0f1726;--surf:#162033;--surf2:#1c2940;
      --border:rgba(148,163,184,.15);--border-hi:rgba(34,211,238,.38);
      --cyan:#22d3ee;--emerald:#10b981;--amber:#f59e0b;--red:#ef4444;
      --txt:#f1f5f9;--mut:#94a3b8;--dim:#64748b;
      --radius:14px;
    }
    *{box-sizing:border-box}
    html,body{margin:0;padding:0;min-height:100%;background:var(--bg);color:var(--txt);font-family:Inter,-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;-webkit-font-smoothing:antialiased}
    body{
      background:
        radial-gradient(800px circle at 8% 0%,rgba(34,211,238,.09),transparent 55%),
        radial-gradient(640px circle at 92% 100%,rgba(16,185,129,.08),transparent 55%),
        var(--bg);
    }
    .app{max-width:1600px;margin:0 auto;padding:12px 16px 28px}

    /* Top Command Bar */
    .topbar{
      display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:12px;
      background:rgba(15,23,38,.9);backdrop-filter:blur(14px);
      border:1px solid var(--border);border-radius:16px;padding:10px 14px;margin-bottom:10px;
      position:sticky;top:8px;z-index:20;box-shadow:0 12px 32px rgba(0,0,0,.35);
    }
    .brand-group{display:flex;align-items:center;gap:10px}
    .logo{
      width:36px;height:36px;border-radius:10px;display:grid;place-items:center;flex-shrink:0;
      background:linear-gradient(135deg,rgba(34,211,238,.2),rgba(16,185,129,.2));
      border:1px solid rgba(34,211,238,.35);color:var(--cyan);
    }
    .brand-name{font-size:15px;font-weight:800;letter-spacing:-.01em;display:flex;align-items:center;gap:7px}
    .eco-badge{
      font-size:10px;font-weight:800;letter-spacing:.04em;text-transform:uppercase;
      color:#6ee7b7;background:rgba(16,185,129,.14);border:1px solid rgba(16,185,129,.3);
      padding:2px 7px;border-radius:999px;
    }
    .brand-sub{font-size:11px;color:var(--mut);margin-top:1px}

    .nav-tabs{display:flex;flex-wrap:wrap;gap:4px;background:#0a101b;padding:4px;border-radius:12px;border:1px solid var(--border)}
    .tab-btn{
      appearance:none;border:none;background:transparent;color:var(--mut);
      padding:7px 12px;border-radius:9px;font-size:12px;font-weight:700;cursor:pointer;
      display:inline-flex;align-items:center;gap:6px;transition:all .15s;
    }
    .tab-btn:hover{color:var(--txt);background:rgba(255,255,255,.04)}
    .tab-btn.active{background:rgba(34,211,238,.14);color:var(--cyan);box-shadow:inset 0 0 0 1px rgba(34,211,238,.32)}
    .tab-count{
      font-size:10px;font-weight:800;padding:1px 6px;border-radius:999px;
      background:rgba(148,163,184,.16);color:var(--txt);
    }
    .tab-count.alert-hot{background:rgba(239,68,68,.24);color:#fca5a5}

    .top-actions{display:flex;flex-wrap:wrap;align-items:center;gap:7px}

    /* Buttons & Inputs */
    button,.btn{
      appearance:none;background:var(--surf);color:var(--txt);border:1px solid var(--border);
      border-radius:10px;padding:7px 11px;font-size:12px;font-weight:700;cursor:pointer;
      display:inline-flex;align-items:center;justify-content:center;gap:6px;text-decoration:none;
      transition:background .15s,border-color .15s,transform .1s;min-height:34px;
    }
    button:hover,.btn:hover{background:var(--surf2);border-color:rgba(148,163,184,.3)}
    button:active,.btn:active{transform:scale(.98)}
    button.primary,.btn.primary{background:linear-gradient(135deg,#22d3ee,#06b6d4);color:#04111a;border-color:transparent}
    button.primary:hover,.btn.primary:hover{filter:brightness(1.07)}
    button.danger{background:rgba(239,68,68,.16);color:#fca5a5;border-color:rgba(239,68,68,.42)}
    button.danger:hover{background:rgba(239,68,68,.26)}
    button.eco{background:rgba(16,185,129,.15);color:#6ee7b7;border-color:rgba(16,185,129,.35)}
    button.ghost{background:transparent;border-color:transparent;color:var(--mut)}
    button.ghost:hover{background:rgba(255,255,255,.06);color:var(--txt)}
    button.active-pill{background:rgba(34,211,238,.16);color:var(--cyan);border-color:rgba(34,211,238,.45)}
    select,input[type="search"]{
      background:#090f19;color:var(--txt);border:1px solid var(--border);border-radius:10px;
      padding:7px 10px;font-size:12px;outline:none;min-height:34px;
    }
    select:focus,input[type="search"]:focus{border-color:var(--cyan)}

    /* Eco Telemetry Strip */
    .telemetry-strip{
      display:grid;grid-template-columns:repeat(auto-fit,minmax(175px,1fr));gap:8px;margin-bottom:14px;
    }
    .metric-card{
      background:var(--panel);border:1px solid var(--border);border-radius:12px;
      padding:9px 12px;display:flex;align-items:center;justify-content:space-between;gap:10px;
    }
    .metric-label{font-size:10px;font-weight:700;text-transform:uppercase;letter-spacing:.06em;color:var(--dim)}
    .metric-val{font-size:14px;font-weight:800;margin-top:2px;display:flex;align-items:center;gap:6px}
    .metric-sub{font-size:11px;color:var(--mut);margin-top:1px}
    .bar-track{height:5px;background:#0a101b;border-radius:999px;overflow:hidden;margin-top:5px;width:100%}
    .bar-fill{height:100%;border-radius:999px;background:linear-gradient(90deg,var(--emerald),var(--cyan));transition:width .35s ease}
    .bar-fill.warn{background:linear-gradient(90deg,#f59e0b,#ef4444)}
    .therm-pill{font-size:10px;font-weight:800;padding:2px 6px;border-radius:6px}
    .therm-NORMAL{background:rgba(16,185,129,.16);color:#6ee7b7}
    .therm-WARM{background:rgba(245,158,11,.18);color:#fcd34d}
    .therm-HOT{background:rgba(239,68,68,.2);color:#fca5a5}

    /* Section & Toolbar */
    .view{display:none}
    .view.active{display:block}
    .toolbar{
      display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:10px;
      margin-bottom:12px;
    }
    .toolbar-group{display:flex;flex-wrap:wrap;align-items:center;gap:6px}
    .seg{display:inline-flex;background:#0a101b;padding:3px;border-radius:10px;border:1px solid var(--border)}
    .seg button{border:none;background:transparent;min-height:28px;padding:4px 10px;border-radius:7px;color:var(--mut)}
    .seg button.active{background:var(--surf2);color:var(--cyan)}

    /* Camera Grid */
    .cam-grid{display:grid;gap:12px;grid-template-columns:repeat(auto-fit,minmax(310px,1fr))}
    .cam-grid.layout-1{grid-template-columns:1fr;max-width:1100px;margin:0 auto}
    .cam-grid.layout-2{grid-template-columns:repeat(2,minmax(0,1fr))}
    .cam-grid.layout-3{grid-template-columns:repeat(3,minmax(0,1fr))}
    @media(max-width:900px){
      .cam-grid.layout-2,.cam-grid.layout-3{grid-template-columns:1fr}
    }
    .cam-card{
      background:var(--panel);border:1px solid var(--border);border-radius:var(--radius);
      overflow:hidden;display:flex;flex-direction:column;transition:border-color .15s,box-shadow .15s;
    }
    .cam-card:hover{border-color:var(--border-hi);box-shadow:0 12px 30px rgba(0,0,0,.35)}
    .cam-stage{
      position:relative;width:100%;aspect-ratio:16/9;background:#04070d;overflow:hidden;cursor:pointer;
      display:flex;align-items:center;justify-content:center;
    }
    .cam-stage img{
      width:100%;height:100%;object-fit:cover;display:block;transition:transform .2s ease;
    }
    .cam-stage img.rot-sideways{object-fit:contain}
    .stage-overlay-top{
      position:absolute;inset:0 0 auto 0;padding:10px 11px;
      display:flex;align-items:flex-start;justify-content:space-between;gap:8px;
      background:linear-gradient(180deg,rgba(4,7,13,.82) 0%,rgba(4,7,13,0) 100%);pointer-events:none;
    }
    .stage-overlay-bot{
      position:absolute;inset:auto 0 0 0;padding:8px 11px;
      display:flex;align-items:center;justify-content:space-between;gap:8px;
      background:linear-gradient(0deg,rgba(4,7,13,.85) 0%,rgba(4,7,13,0) 100%);pointer-events:none;
      font-size:11px;color:#cbd5e1;
    }
    .cam-title{font-size:13px;font-weight:800;color:#fff;text-shadow:0 1px 3px rgba(0,0,0,.8)}
    .cam-loc{font-size:11px;color:#cbd5e1;margin-top:1px}
    .status-pill{
      display:inline-flex;align-items:center;gap:5px;font-size:10px;font-weight:800;letter-spacing:.04em;
      padding:3px 8px;border-radius:999px;background:rgba(15,23,42,.82);border:1px solid rgba(148,163,184,.25);color:#cbd5e1;
    }
    .status-pill .dot{width:6px;height:6px;border-radius:50%;background:currentColor}
    .status-pill.live{color:#34d399;border-color:rgba(16,185,129,.45);background:rgba(6,78,59,.62)}
    .status-pill.rec{color:#fca5a5;border-color:rgba(239,68,68,.55);background:rgba(127,29,29,.75)}
    .status-pill.rec .dot{background:#ef4444;animation:pulse 1.2s infinite}
    .status-pill.reconn{color:#fcd34d;border-color:rgba(245,158,11,.5);background:rgba(120,53,15,.7)}
    @keyframes pulse{0%,100%{opacity:1;transform:scale(1)}50%{opacity:.35;transform:scale(.78)}}

    .cam-controls{
      display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:6px;
      padding:9px 11px;background:var(--panel);border-top:1px solid var(--border);
    }
    .cam-controls .left,.cam-controls .right{display:flex;flex-wrap:wrap;gap:6px;align-items:center}

    /* Two-column panels (Recordings & Health) */
    .split-layout{display:grid;grid-template-columns:1.55fr 1fr;gap:14px;align-items:start}
    @media(max-width:980px){.split-layout{grid-template-columns:1fr}}
    .panel{background:var(--panel);border:1px solid var(--border);border-radius:var(--radius);padding:14px}
    .panel-head{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:8px;margin-bottom:12px}
    .panel-title{margin:0;font-size:14px;font-weight:800;color:var(--txt);display:flex;align-items:center;gap:7px}

    /* Recordings Player & List */
    .player-shell{background:#04070d;border-radius:12px;overflow:hidden;border:1px solid var(--border)}
    video{width:100%;max-height:460px;display:block;background:#000}
    .clip-meta-bar{
      margin-top:10px;padding:10px 12px;border-radius:10px;background:#0a101b;border:1px solid var(--border);
      display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:8px;font-size:12px;color:var(--mut);
    }
    .clip-meta-bar.warn{border-color:rgba(245,158,11,.45);color:#fcd34d;background:rgba(120,53,15,.18)}
    .clips-list{display:flex;flex-direction:column;gap:7px;max-height:520px;overflow-y:auto;padding-right:2px}
    .clip-item{
      display:flex;align-items:center;justify-content:space-between;gap:10px;
      padding:10px 12px;border-radius:11px;background:var(--surf);border:1px solid transparent;cursor:pointer;
      transition:border-color .15s,background .15s;
    }
    .clip-item:hover{background:var(--surf2);border-color:rgba(148,163,184,.25)}
    .clip-item.active{border-color:var(--cyan);background:rgba(34,211,238,.1)}
    .clip-name{font-size:13px;font-weight:700;color:var(--txt)}
    .clip-sub{font-size:11px;color:var(--mut);margin-top:3px}
    .tag{font-size:10px;font-weight:800;padding:2px 7px;border-radius:6px;text-transform:uppercase;letter-spacing:.03em}
    .tag-MANUAL{background:rgba(34,211,238,.16);color:#67e8f9}
    .tag-SCHEDULED{background:rgba(16,185,129,.16);color:#6ee7b7}
    .tag-MOTION_ALERT{background:rgba(245,158,11,.2);color:#fcd34d}

    /* Alerts Feed */
    .alerts-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(320px,1fr));gap:10px}
    .alert-card{
      background:var(--panel);border:1px solid var(--border);border-radius:12px;padding:12px 14px;
      display:flex;flex-direction:column;gap:8px;
    }
    .alert-card.sev-HIGH{border-left:3px solid var(--red)}
    .alert-card.sev-MEDIUM{border-left:3px solid var(--amber)}
    .alert-card.sev-LOW{border-left:3px solid var(--cyan)}
    .sev-pill{font-size:10px;font-weight:800;padding:2px 7px;border-radius:6px}
    .sev-pill.HIGH{background:rgba(239,68,68,.2);color:#fca5a5}
    .sev-pill.MEDIUM{background:rgba(245,158,11,.2);color:#fcd34d}
    .sev-pill.LOW{background:rgba(34,211,238,.16);color:#67e8f9}

    /* Hub Health & Endpoints */
    .ep-list{display:flex;flex-direction:column;gap:8px}
    .ep-row{
      display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:8px;
      padding:10px 12px;border-radius:11px;background:var(--surf);border:1px solid var(--border);
    }
    .ep-url{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:12px;color:var(--cyan);word-break:break-all}
    .kv-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(160px,1fr));gap:10px}
    .kv-box{background:var(--surf);border:1px solid var(--border);border-radius:11px;padding:11px}

    /* Theater Modal with Integrated PTZ */
    .modal{
      display:none;position:fixed;inset:0;z-index:50;background:rgba(2,6,14,.86);
      backdrop-filter:blur(10px);padding:14px;align-items:center;justify-content:center;
    }
    .modal.open{display:flex}
    .theater-shell{
      width:100%;max-width:1320px;max-height:94vh;background:var(--panel);
      border:1px solid var(--border-hi);border-radius:18px;overflow:hidden;
      display:flex;flex-direction:column;box-shadow:0 28px 80px rgba(0,0,0,.7);
    }
    .theater-head{
      display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:8px;
      padding:11px 16px;background:#0a101b;border-bottom:1px solid var(--border);
    }
    .theater-body{display:grid;grid-template-columns:1fr 290px;min-height:0;flex:1;overflow:auto}
    @media(max-width:920px){.theater-body{grid-template-columns:1fr}}
    .theater-stage{
      background:#020408;display:flex;align-items:center;justify-content:center;
      min-height:300px;max-height:74vh;position:relative;overflow:hidden;
    }
    .theater-stage img{max-width:100%;max-height:74vh;object-fit:contain;display:block}
    .ptz-sidebar{
      padding:14px;background:var(--bg2);border-left:1px solid var(--border);
      display:flex;flex-direction:column;gap:12px;
    }
    .ptz-pad{display:grid;grid-template-columns:repeat(3,60px);gap:8px;justify-content:center;margin:4px 0}
    .ptz-pad button{height:52px;font-size:17px;border-radius:12px}
    .ptz-log{
      font-size:11px;color:var(--mut);background:#090f19;border:1px solid var(--border);
      border-radius:10px;padding:8px 10px;min-height:36px;line-height:1.4;
    }
    .ptz-log.warn{border-color:rgba(245,158,11,.45);color:#fcd34d}

    .empty-state{
      padding:36px 20px;text-align:center;color:var(--mut);background:var(--panel);
      border:1px dashed var(--border);border-radius:var(--radius);font-size:13px;
    }

    /* Toast */
    .toast-wrap{position:fixed;right:16px;bottom:16px;z-index:80;display:flex;flex-direction:column;gap:8px;pointer-events:none}
    .toast{
      background:#0f172a;color:var(--txt);border:1px solid var(--border-hi);border-radius:12px;
      padding:10px 14px;font-size:12px;font-weight:700;box-shadow:0 12px 30px rgba(0,0,0,.5);
      max-width:320px;
    }
    .toast.warn{border-color:rgba(245,158,11,.55);color:#fcd34d}
  </style>
</head>
<body>
  <div class="app">
    <header class="topbar">
      <div class="brand-group">
        <div class="logo" aria-hidden="true">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round">
            <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>
            <circle cx="12" cy="11" r="3"/>
          </svg>
        </div>
        <div>
          <div class="brand-name">
            <span>OmniView Remote Hub</span>
            <span class="eco-badge">Eco NVR</span>
          </div>
          <div class="brand-sub" id="hubSubtitle">Connecting to Android hub…</div>
        </div>
      </div>

      <nav class="nav-tabs" aria-label="Dashboard sections">
        <button class="tab-btn active" id="tab-live" onclick="switchTab('live')">
          <span>Live Wall</span><span class="tab-count" id="cnt-live">0</span>
        </button>
        <button class="tab-btn" id="tab-clips" onclick="switchTab('clips')">
          <span>Recordings</span><span class="tab-count" id="cnt-clips">0</span>
        </button>
        <button class="tab-btn" id="tab-alerts" onclick="switchTab('alerts')">
          <span>Motion Alerts</span><span class="tab-count" id="cnt-alerts">0</span>
        </button>
        <button class="tab-btn" id="tab-health" onclick="switchTab('health')">
          <span>Hub Health</span>
        </button>
      </nav>

      <div class="top-actions">
        <button id="gridModeBtn" class="eco" onclick="toggleGridStreamMode()" title="Switch between low-power smart snapshots and continuous MJPEG">Mode: Eco Snapshot</button>
        <button onclick="refreshAll(true)" title="Refresh status, cameras, clips and alerts">Refresh</button>
        <button class="danger" onclick="logout()">Sign Out</button>
      </div>
    </header>

    <section class="telemetry-strip" aria-label="Spare device health telemetry">
      <div class="metric-card">
        <div>
          <div class="metric-label">Power &amp; Thermal</div>
          <div class="metric-val"><span id="mBattery">--%</span><span id="mThermBadge" class="therm-pill therm-NORMAL">COOL</span></div>
          <div class="metric-sub" id="mPowerSub">Checking battery…</div>
        </div>
      </div>
      <div class="metric-card">
        <div style="width:100%">
          <div class="metric-label">Storage Capacity</div>
          <div class="metric-val" id="mStorage">-- GB free</div>
          <div class="bar-track"><div class="bar-fill" id="mStorageBar" style="width:0%"></div></div>
        </div>
      </div>
      <div class="metric-card">
        <div style="width:100%">
          <div class="metric-label">Memory &amp; Uptime</div>
          <div class="metric-val" id="mRamUptime">--</div>
          <div class="bar-track"><div class="bar-fill" id="mRamBar" style="width:0%"></div></div>
        </div>
      </div>
      <div class="metric-card">
        <div>
          <div class="metric-label">Surveillance Load</div>
          <div class="metric-val" id="mCameras">0 cams • 0 rec</div>
          <div class="metric-sub" id="mViewers">0 active connections</div>
        </div>
      </div>
    </section>

    <!-- TAB 1: LIVE WALL -->
    <main id="view-live" class="view active">
      <div class="toolbar">
        <div class="toolbar-group">
          <input type="search" id="camSearch" placeholder="Filter cameras…" oninput="renderCameraGrid(true)"/>
          <div class="seg" role="group" aria-label="Grid layout">
            <button id="lay-auto" class="active" onclick="setGridLayout('auto')">Auto</button>
            <button id="lay-1" onclick="setGridLayout('1')">1×1</button>
            <button id="lay-2" onclick="setGridLayout('2')">2×2</button>
            <button id="lay-3" onclick="setGridLayout('3')">3×3</button>
          </div>
        </div>
        <div class="toolbar-group" id="bulkRecControls">
          <button class="primary" onclick="bulkRecord(true)">Record All</button>
          <button class="danger" onclick="bulkRecord(false)">Stop All</button>
        </div>
      </div>
      <div id="cameraGrid" class="cam-grid"></div>
    </main>

    <!-- TAB 2: RECORDINGS -->
    <main id="view-clips" class="view">
      <div class="split-layout">
        <div class="panel">
          <div class="panel-head">
            <h2 class="panel-title">Timeline Playback</h2>
            <div class="toolbar-group">
              <button onclick="stepClip(-1)">Prev</button>
              <button onclick="stepClip(1)">Next</button>
              <button id="speedBtn" onclick="cycleSpeed()">1x</button>
              <label style="display:inline-flex;align-items:center;gap:5px;font-size:12px;color:var(--mut);cursor:pointer">
                <input type="checkbox" id="autoNext" checked/> Auto-Next
              </label>
              <a id="downloadClipLink" class="btn primary" href="#" download>Download MP4</a>
            </div>
          </div>
          <div class="player-shell">
            <video id="clipPlayer" controls playsinline preload="metadata"></video>
          </div>
          <div id="clipDiag" class="clip-meta-bar">Select a recorded clip from the library to begin playback.</div>
        </div>

        <div class="panel">
          <div class="panel-head">
            <h2 class="panel-title">Clip Library</h2>
            <select id="clipCamFilter" onchange="renderClips()"></select>
          </div>
          <div class="toolbar-group" style="margin-bottom:10px">
            <button class="active-pill" data-trig="" onclick="setClipTriggerFilter(this,'')">All</button>
            <button data-trig="MANUAL" onclick="setClipTriggerFilter(this,'MANUAL')">Manual</button>
            <button data-trig="SCHEDULED" onclick="setClipTriggerFilter(this,'SCHEDULED')">Scheduled</button>
            <button data-trig="MOTION_ALERT" onclick="setClipTriggerFilter(this,'MOTION_ALERT')">Motion</button>
          </div>
          <div id="clipsList" class="clips-list"></div>
        </div>
      </div>
    </main>

    <!-- TAB 3: MOTION ALERTS -->
    <main id="view-alerts" class="view">
      <div class="toolbar">
        <div class="toolbar-group">
          <select id="alertCamFilter" onchange="renderAlerts()"></select>
          <div class="seg" role="group" aria-label="Severity filter">
            <button id="sev-ALL" class="active" onclick="setAlertSeverity('ALL')">All</button>
            <button id="sev-HIGH" onclick="setAlertSeverity('HIGH')">High</button>
            <button id="sev-MEDIUM" onclick="setAlertSeverity('MEDIUM')">Medium</button>
            <button id="sev-LOW" onclick="setAlertSeverity('LOW')">Low</button>
          </div>
        </div>
        <div class="brand-sub" id="alertsSummary">Real-time motion events from hub</div>
      </div>
      <div id="alertsGrid" class="alerts-grid"></div>
    </main>

    <!-- TAB 4: HUB HEALTH & NETWORK -->
    <main id="view-health" class="view">
      <div class="split-layout">
        <div class="panel">
          <div class="panel-head">
            <h2 class="panel-title">Discovered Hub Endpoints</h2>
            <span class="eco-badge" id="scopePill">ALL_INTERFACES</span>
          </div>
          <div id="endpointsList" class="ep-list"></div>
        </div>
        <div class="panel">
          <div class="panel-head">
            <h2 class="panel-title">Eco Spare-Device Diagnostics</h2>
          </div>
          <div id="healthDetails" class="kv-grid"></div>
          <div class="clip-meta-bar" style="margin-top:12px">
            Tip: Keep Eco Snapshot mode enabled on multi-camera walls to minimize battery heat, Wi-Fi load, and extend spare Android hardware lifespan.
          </div>
        </div>
      </div>
    </main>
  </div>

  <!-- LIVE THEATER + PTZ MODAL -->
  <div id="theaterModal" class="modal" role="dialog" aria-modal="true" aria-labelledby="theaterTitle" onclick="if(event.target===this)closeTheater()">
    <div class="theater-shell">
      <div class="theater-head">
        <div>
          <strong id="theaterTitle" style="font-size:15px">Live Camera</strong>
          <div class="brand-sub" id="theaterMeta"></div>
        </div>
        <div class="toolbar-group">
          <button id="theaterRecBtn" class="primary" onclick="toggleTheaterRec()">Record</button>
          <button onclick="snapTheaterCam()">Save Snapshot</button>
          <a id="theaterDlFrame" class="btn" href="#" download="snapshot.jpg">Save Frame</a>
          <button id="theaterModeBtn" class="eco" onclick="toggleTheaterStreamMode()">Mode: MJPEG</button>
          <button class="danger" onclick="closeTheater()">Close (Esc)</button>
        </div>
      </div>
      <div class="theater-body">
        <div class="theater-stage">
          <img id="theaterImg" alt="Live camera stream"/>
        </div>
        <aside class="ptz-sidebar" id="ptzSidebar">
          <div class="panel-head" style="margin-bottom:0">
            <h3 class="panel-title">ONVIF PTZ Control</h3>
            <select id="ptzSpeed" title="Pan/Tilt speed">
              <option value="0.35">Slow</option>
              <option value="0.65" selected>Normal</option>
              <option value="0.95">Fast</option>
            </select>
          </div>
          <div class="ptz-pad">
            <div></div>
            <button onpointerdown="ptzHold(0,1,0)" onpointerup="ptzHoldStop()" onpointercancel="ptzHoldStop()" title="Tilt Up">▲</button>
            <div></div>
            <button onpointerdown="ptzHold(-1,0,0)" onpointerup="ptzHoldStop()" onpointercancel="ptzHoldStop()" title="Pan Left">◀</button>
            <button class="primary" onclick="ptzCmd('home')" title="Go to Home Preset">HOME</button>
            <button onpointerdown="ptzHold(1,0,0)" onpointerup="ptzHoldStop()" onpointercancel="ptzHoldStop()" title="Pan Right">▶</button>
            <div></div>
            <button onpointerdown="ptzHold(0,-1,0)" onpointerup="ptzHoldStop()" onpointercancel="ptzHoldStop()" title="Tilt Down">▼</button>
            <div></div>
          </div>
          <div class="toolbar-group" style="justify-content:center">
            <button onclick="ptzStep(0,0,-0.6)">Zoom −</button>
            <button onclick="ptzStep(0,0,0.6)">Zoom +</button>
            <button class="danger" onclick="ptzCmd('stop')">Stop</button>
          </div>
          <button onclick="ptzCmd('probe')" style="width:100%">Probe ONVIF Capabilities</button>
          <div id="ptzStatus" class="ptz-log">Hold arrows or press keyboard arrows while Theater is open.</div>
        </aside>
      </div>
    </div>
  </div>

  <div id="toastWrap" class="toast-wrap" aria-live="polite"></div>

  <script>
    const MEDIA_TOKEN = "$safeMediaToken";
    let hubStatus = null;
    let cameras = [];
    let clips = [];
    let alerts = [];
    let activeTab = 'live';
    let gridLayout = 'auto';
    let gridUseMjpeg = false;
    let theaterCamId = null;
    let theaterUseMjpeg = true;
    let activeClipId = null;
    let clipTriggerFilter = '';
    let alertSeverityFilter = 'ALL';
    let playbackSpeed = 1;
    let renderedCameraKey = '';
    let snapshotTimers = {};
    let holdTimer = null;

    function withMt(url) {
      if (!MEDIA_TOKEN) return url;
      return url + (url.includes('?') ? '&' : '?') + 'mt=' + encodeURIComponent(MEDIA_TOKEN);
    }

    function showToast(msg, warn = false) {
      const wrap = document.getElementById('toastWrap');
      const el = document.createElement('div');
      el.className = warn ? 'toast warn' : 'toast';
      el.textContent = msg;
      wrap.appendChild(el);
      setTimeout(() => { el.remove(); }, 3200);
    }

    async function api(path, opts = {}) {
      const r = await fetch(path, Object.assign({ credentials: 'same-origin' }, opts));
      if (r.status === 401) { location.reload(); throw new Error('Session expired'); }
      const text = await r.text();
      try { return JSON.parse(text); } catch { return { ok: r.ok, raw: text }; }
    }

    function fmtUptime(secs) {
      const s = Math.max(0, Number(secs) || 0);
      const d = Math.floor(s / 86400);
      const h = Math.floor((s % 86400) / 3600);
      const m = Math.floor((s % 3600) / 60);
      if (d > 0) return d + 'd ' + h + 'h';
      if (h > 0) return h + 'h ' + m + 'm';
      return Math.max(1, m) + 'm';
    }

    function fmtGb(mb) {
      const v = Number(mb) || 0;
      return v >= 1024 ? (v / 1024).toFixed(1) + ' GB' : v + ' MB';
    }

    function applyRotationStyle(imgEl, deg) {
      const norm = ((Number(deg) || 0) % 360 + 360) % 360;
      if (norm === 0) {
        imgEl.style.transform = '';
        imgEl.classList.remove('rot-sideways');
      } else {
        const sideways = (norm > 45 && norm < 135) || (norm > 225 && norm < 315);
        imgEl.classList.toggle('rot-sideways', sideways);
        imgEl.style.transform = 'rotate(' + norm + 'deg)';
      }
    }

    function switchTab(tab) {
      activeTab = tab;
      ['live','clips','alerts','health'].forEach(t => {
        document.getElementById('tab-' + t).classList.toggle('active', t === tab);
        document.getElementById('view-' + t).classList.toggle('active', t === tab);
      });
      if (tab === 'live') {
        cameras.forEach(c => { if (!gridUseMjpeg) scheduleSnapshotLoop(c.id); });
      } else {
        Object.keys(snapshotTimers).forEach(k => { if (k !== '__theater') clearTimeout(snapshotTimers[k]); });
      }
    }

    function setGridLayout(mode) {
      gridLayout = mode;
      ['auto','1','2','3'].forEach(m => {
        document.getElementById('lay-' + m).classList.toggle('active', m === mode);
      });
      const grid = document.getElementById('cameraGrid');
      grid.className = 'cam-grid' + (mode === 'auto' ? '' : (' layout-' + mode));
    }

    async function refreshAll(manual = false) {
      try {
        const [st, cams, cls, al] = await Promise.all([
          api('/api/status'),
          api('/api/cameras'),
          api('/api/clips'),
          api('/api/alerts')
        ]);
        hubStatus = st;
        cameras = cams.cameras || [];
        clips = cls.clips || [];
        alerts = al.alerts || [];

        renderTopHealth();
        renderSelectors();
        renderCameraGrid(false);
        renderClips();
        renderAlerts();
        renderHealthView();
        syncTheaterControls();

        if (!activeClipId && clips.length > 0) {
          const playable = clips.filter(c => !c.fileBytes || c.fileBytes > 256);
          const pick = playable.length ? playable[playable.length - 1] : clips[clips.length - 1];
          selectClipById(pick.id, false);
        }
        if (manual) showToast('Dashboard synced with hub');
      } catch (e) {
        if (manual) showToast('Sync failed: ' + (e.message || 'network error'), true);
      }
    }

    function renderTopHealth() {
      if (!hubStatus) return;
      const st = hubStatus;
      document.getElementById('hubSubtitle').textContent =
        (st.deviceName || 'Android Hub') + ' • Port ' + st.port + ' • ' + (st.allowRemoteControl ? 'Full Control' : 'View Only');

      document.getElementById('mBattery').textContent = st.batteryPercent + '%';
      const therm = st.thermalStatus || 'NORMAL';
      const tBadge = document.getElementById('mThermBadge');
      tBadge.className = 'therm-pill therm-' + therm;
      const tempTxt = st.batteryTempC > 0 ? (Number(st.batteryTempC).toFixed(1) + '°C ') : '';
      tBadge.textContent = tempTxt + (therm === 'NORMAL' ? 'COOL' : therm);
      document.getElementById('mPowerSub').textContent = st.isPluggedIn ? 'AC / USB Charging' : 'Running on battery';

      const freeMb = Number(st.freeStorageMb) || 0;
      const totalMb = Number(st.totalStorageMb) || 0;
      document.getElementById('mStorage').textContent = fmtGb(freeMb) + ' free';
      const usedPct = totalMb > 0 ? Math.min(100, Math.max(0, Math.round(((totalMb - freeMb) / totalMb) * 100))) : 0;
      const sBar = document.getElementById('mStorageBar');
      sBar.style.width = usedPct + '%';
      sBar.className = 'bar-fill' + (usedPct > 85 ? ' warn' : '');

      const ramPct = Number(st.ramUsedPercent) || 0;
      document.getElementById('mRamUptime').textContent =
        (ramPct > 0 ? (ramPct + '% RAM • ') : '') + 'Up ' + fmtUptime(st.uptimeSeconds);
      const rBar = document.getElementById('mRamBar');
      rBar.style.width = ramPct + '%';
      rBar.className = 'bar-fill' + (ramPct > 85 ? ' warn' : '');

      document.getElementById('mCameras').textContent =
        st.cameraCount + ' cams • ' + st.recordingCount + ' rec';
      document.getElementById('mViewers').textContent =
        st.activeConnections + ' conn • ' + st.activeSessions + ' sessions';

      document.getElementById('cnt-live').textContent = String(cameras.length);
      document.getElementById('cnt-clips').textContent = String(clips.length);
      const unread = alerts.filter(a => !a.isRead).length;
      const alertCnt = document.getElementById('cnt-alerts');
      alertCnt.textContent = String(alerts.length);
      alertCnt.className = 'tab-count' + (unread > 0 ? ' alert-hot' : '');

      document.getElementById('bulkRecControls').style.display = st.allowRemoteControl ? 'flex' : 'none';
    }

    function toggleGridStreamMode() {
      gridUseMjpeg = !gridUseMjpeg;
      const btn = document.getElementById('gridModeBtn');
      btn.textContent = gridUseMjpeg ? 'Mode: Live MJPEG' : 'Mode: Eco Snapshot';
      btn.className = gridUseMjpeg ? 'primary' : 'eco';
      Object.keys(snapshotTimers).forEach(k => { if (k !== '__theater') clearTimeout(snapshotTimers[k]); });
      renderedCameraKey = '';
      renderCameraGrid(true);
      showToast(gridUseMjpeg ? 'Switched wall to Live MJPEG' : 'Switched wall to Eco Snapshot (low power)');
    }

    function scheduleSnapshotLoop(camId) {
      if (gridUseMjpeg || activeTab !== 'live' || document.hidden) return;
      if (theaterCamId === camId) return;
      clearTimeout(snapshotTimers[camId]);
      snapshotTimers[camId] = setTimeout(() => {
        const img = document.getElementById('cam-img-' + camId);
        if (!img || gridUseMjpeg || activeTab !== 'live' || document.hidden || theaterCamId === camId) return;
        img.src = withMt('/api/cameras/' + encodeURIComponent(camId) + '/frame.jpg?w=480&ts=' + Date.now());
      }, 650);
    }

    document.addEventListener('visibilitychange', () => {
      if (!document.hidden && activeTab === 'live' && !gridUseMjpeg) {
        cameras.forEach(c => scheduleSnapshotLoop(c.id));
      }
    });

    function renderCameraGrid(forceRebuild) {
      const grid = document.getElementById('cameraGrid');
      const query = (document.getElementById('camSearch').value || '').trim().toLowerCase();
      const filtered = query
        ? cameras.filter(c => (c.name || '').toLowerCase().includes(query) || (c.location || '').toLowerCase().includes(query))
        : cameras;

      if (!filtered.length) {
        renderedCameraKey = '';
        grid.textContent = '';
        const empty = document.createElement('div');
        empty.className = 'empty-state';
        empty.textContent = cameras.length ? 'No cameras match your filter.' : 'No cameras added on this Android hub yet.';
        grid.appendChild(empty);
        return;
      }

      const key = filtered.map(c => c.id).join('|') + '::' + (gridUseMjpeg ? 'm' : 's') + '::' + (hubStatus && hubStatus.allowRemoteControl ? '1' : '0');
      if (forceRebuild || key !== renderedCameraKey) {
        renderedCameraKey = key;
        grid.textContent = '';
        const canControl = !hubStatus || hubStatus.allowRemoteControl;

        filtered.forEach(c => {
          const card = document.createElement('article');
          card.className = 'cam-card';

          const stage = document.createElement('div');
          stage.className = 'cam-stage';
          stage.onclick = () => openTheater(c.id);

          const img = document.createElement('img');
          img.id = 'cam-img-' + c.id;
          img.alt = c.name || c.id;
          const cid = encodeURIComponent(c.id);
          img.src = gridUseMjpeg
            ? withMt('/api/cameras/' + cid + '/mjpeg?w=480&fps=4&ts=' + Date.now())
            : withMt('/api/cameras/' + cid + '/frame.jpg?w=480&ts=' + Date.now());
          if (!gridUseMjpeg) {
            img.onload = () => scheduleSnapshotLoop(c.id);
            img.onerror = () => {
              clearTimeout(snapshotTimers[c.id]);
              snapshotTimers[c.id] = setTimeout(() => scheduleSnapshotLoop(c.id), 2200);
            };
          }
          applyRotationStyle(img, c.rotationDegrees);
          stage.appendChild(img);

          const ovTop = document.createElement('div');
          ovTop.className = 'stage-overlay-top';
          const titleBox = document.createElement('div');
          const titleEl = document.createElement('div');
          titleEl.className = 'cam-title';
          titleEl.textContent = c.name || c.id;
          const locEl = document.createElement('div');
          locEl.className = 'cam-loc';
          locEl.id = 'cam-loc-' + c.id;
          titleBox.appendChild(titleEl);
          titleBox.appendChild(locEl);

          const pill = document.createElement('span');
          pill.id = 'cam-badge-' + c.id;
          pill.className = 'status-pill';
          const dot = document.createElement('span');
          dot.className = 'dot';
          const pillText = document.createElement('span');
          pillText.id = 'cam-badge-txt-' + c.id;
          pill.appendChild(dot);
          pill.appendChild(pillText);
          ovTop.appendChild(titleBox);
          ovTop.appendChild(pill);
          stage.appendChild(ovTop);

          const ovBot = document.createElement('div');
          ovBot.className = 'stage-overlay-bot';
          const metaEl = document.createElement('span');
          metaEl.id = 'cam-meta-' + c.id;
          const resEl = document.createElement('span');
          resEl.id = 'cam-res-' + c.id;
          ovBot.appendChild(metaEl);
          ovBot.appendChild(resEl);
          stage.appendChild(ovBot);

          const ctrl = document.createElement('div');
          ctrl.className = 'cam-controls';
          const left = document.createElement('div');
          left.className = 'left';
          const right = document.createElement('div');
          right.className = 'right';

          if (canControl) {
            const recBtn = document.createElement('button');
            recBtn.id = 'cam-recbtn-' + c.id;
            recBtn.onclick = () => toggleRecById(c.id);
            left.appendChild(recBtn);

            const snapBtn = document.createElement('button');
            snapBtn.textContent = 'Snapshot';
            snapBtn.onclick = () => snapCam(c.id);
            left.appendChild(snapBtn);

            if (c.isAndroidNode) {
              const torchBtn = document.createElement('button');
              torchBtn.id = 'cam-torch-' + c.id;
              torchBtn.textContent = c.nodeTorchEnabled ? 'Torch ON' : 'Torch';
              torchBtn.onclick = () => sendNodeCmd(c.id, 'torch');
              left.appendChild(torchBtn);

              const flipBtn = document.createElement('button');
              flipBtn.id = 'cam-flip-' + c.id;
              flipBtn.textContent = 'Flip';
              flipBtn.onclick = () => sendNodeCmd(c.id, 'lens');
              left.appendChild(flipBtn);

              const sirenBtn = document.createElement('button');
              sirenBtn.id = 'cam-siren-' + c.id;
              sirenBtn.textContent = c.nodeSirenActive ? 'Stop Siren' : 'Siren';
              sirenBtn.onclick = () => sendNodeCmd(c.id, 'siren');
              left.appendChild(sirenBtn);
            }
          }

          const ptzBtn = document.createElement('button');
          ptzBtn.textContent = 'PTZ';
          ptzBtn.onclick = () => openTheater(c.id);
          right.appendChild(ptzBtn);

          const openBtn = document.createElement('button');
          openBtn.className = 'active-pill';
          openBtn.textContent = 'Theater';
          openBtn.onclick = () => openTheater(c.id);
          right.appendChild(openBtn);

          ctrl.appendChild(left);
          ctrl.appendChild(right);

          card.appendChild(stage);
          card.appendChild(ctrl);
          grid.appendChild(card);
        });
      }

      // In-place smooth metadata updates without interrupting active images
      filtered.forEach(c => {
        const badge = document.getElementById('cam-badge-' + c.id);
        const badgeTxt = document.getElementById('cam-badge-txt-' + c.id);
        const loc = document.getElementById('cam-loc-' + c.id);
        const meta = document.getElementById('cam-meta-' + c.id);
        const res = document.getElementById('cam-res-' + c.id);
        const recBtn = document.getElementById('cam-recbtn-' + c.id);
        const img = document.getElementById('cam-img-' + c.id);
        if (img) applyRotationStyle(img, c.rotationDegrees);
        if (badge && badgeTxt) {
          if (c.isRecording) { badge.className = 'status-pill rec'; badgeTxt.textContent = 'REC'; }
          else if (c.isLive) { badge.className = 'status-pill live'; badgeTxt.textContent = 'LIVE'; }
          else if (c.isReconnecting) { badge.className = 'status-pill reconn'; badgeTxt.textContent = 'RECONNECTING'; }
          else { badge.className = 'status-pill'; badgeTxt.textContent = 'STANDBY'; }
        }
        if (loc) {
          const rotTag = c.rotationDegrees ? (' • ' + Math.round(c.rotationDegrees) + '°') : '';
          const nodeTag = c.isAndroidNode && c.nodeBatteryPercent >= 0
            ? (' • 🔋' + c.nodeBatteryPercent + '%' + (c.nodeIsCharging ? '⚡' : '') + ' ' + (c.nodeTempC || 0).toFixed(0) + '°C')
            : '';
          loc.textContent = (c.location || 'RTSP Camera') + rotTag + nodeTag;
        }
        if (meta) meta.textContent = (c.fps || 0) + ' fps • ' + (c.bitrateKbps || 0) + ' kbps';
        if (res) res.textContent = c.resolution || '';
        if (recBtn) {
          recBtn.className = c.isRecording ? 'danger' : 'primary';
          recBtn.textContent = c.isRecording ? 'Stop Rec' : 'Record';
        }
        const torchBtn = document.getElementById('cam-torch-' + c.id);
        if (torchBtn) {
          torchBtn.className = c.nodeTorchEnabled ? 'primary' : '';
          torchBtn.textContent = c.nodeTorchEnabled ? 'Torch ON' : 'Torch';
        }
        const sirenBtn = document.getElementById('cam-siren-' + c.id);
        if (sirenBtn) {
          sirenBtn.className = c.nodeSirenActive ? 'danger' : '';
          sirenBtn.textContent = c.nodeSirenActive ? 'Stop Siren' : 'Siren';
        }
      });
    }

    async function sendNodeCmd(camId, command, value) {
      try {
        const res = await api('/api/cameras/' + encodeURIComponent(camId) + '/node', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ command, value: value || '' })
        });
        showToast((res && res.message) ? res.message : ('Node ' + command + ' updated'));
        refreshAll();
      } catch (e) {
        showToast('Node command failed: ' + (e.message || e), true);
      }
    }

    function openTheater(camId) {
      const cam = cameras.find(c => c.id === camId);
      theaterCamId = camId;
      theaterUseMjpeg = true;
      document.getElementById('theaterTitle').textContent = cam ? cam.name : camId;
      document.getElementById('theaterModeBtn').textContent = 'Mode: MJPEG';
      document.getElementById('theaterModeBtn').className = 'primary';
      document.getElementById('ptzSidebar').style.display = (!hubStatus || hubStatus.allowRemoteControl) ? 'flex' : 'none';
      document.getElementById('theaterModal').classList.add('open');
      syncTheaterControls();
      updateTheaterSource();
    }

    function syncTheaterControls() {
      if (!theaterCamId) return;
      const cam = cameras.find(c => c.id === theaterCamId);
      if (!cam) return;
      document.getElementById('theaterMeta').textContent =
        (cam.location || 'RTSP') + ' • ' + (cam.fps || 0) + ' fps • ' + (cam.bitrateKbps || 0) + ' kbps • ' + (cam.resolution || 'auto');
      const recBtn = document.getElementById('theaterRecBtn');
      recBtn.className = cam.isRecording ? 'danger' : 'primary';
      recBtn.textContent = cam.isRecording ? 'Stop Rec' : 'Record';
      recBtn.style.display = (!hubStatus || hubStatus.allowRemoteControl) ? 'inline-flex' : 'none';
      const dl = document.getElementById('theaterDlFrame');
      dl.href = withMt('/api/cameras/' + encodeURIComponent(cam.id) + '/frame.jpg?w=960&ts=' + Date.now());
      dl.download = (cam.name || cam.id).replace(/[^a-z0-9_-]/gi, '_') + '.jpg';
      applyRotationStyle(document.getElementById('theaterImg'), cam.rotationDegrees);
    }

    function updateTheaterSource() {
      if (!theaterCamId) return;
      const img = document.getElementById('theaterImg');
      const cid = encodeURIComponent(theaterCamId);
      clearTimeout(snapshotTimers['__theater']);
      if (theaterUseMjpeg) {
        img.onload = null;
        img.onerror = () => {
          theaterUseMjpeg = false;
          document.getElementById('theaterModeBtn').textContent = 'Mode: Snapshot';
          document.getElementById('theaterModeBtn').className = 'eco';
          updateTheaterSource();
        };
        img.src = withMt('/api/cameras/' + cid + '/mjpeg?w=960&fps=6&ts=' + Date.now());
      } else {
        img.onload = () => {
          if (theaterCamId && !theaterUseMjpeg) {
            snapshotTimers['__theater'] = setTimeout(updateTheaterSource, 260);
          }
        };
        img.onerror = () => {
          if (theaterCamId && !theaterUseMjpeg) {
            snapshotTimers['__theater'] = setTimeout(updateTheaterSource, 1000);
          }
        };
        img.src = withMt('/api/cameras/' + cid + '/frame.jpg?w=960&ts=' + Date.now());
      }
    }

    function toggleTheaterStreamMode() {
      theaterUseMjpeg = !theaterUseMjpeg;
      const btn = document.getElementById('theaterModeBtn');
      btn.textContent = theaterUseMjpeg ? 'Mode: MJPEG' : 'Mode: Snapshot';
      btn.className = theaterUseMjpeg ? 'primary' : 'eco';
      updateTheaterSource();
    }

    function closeTheater() {
      const prevId = theaterCamId;
      theaterCamId = null;
      clearTimeout(snapshotTimers['__theater']);
      document.getElementById('theaterImg').src = '';
      document.getElementById('theaterModal').classList.remove('open');
      if (prevId && !gridUseMjpeg && activeTab === 'live') scheduleSnapshotLoop(prevId);
    }

    function renderSelectors() {
      ['clipCamFilter', 'alertCamFilter'].forEach(selId => {
        const sel = document.getElementById(selId);
        const prev = sel.value;
        sel.textContent = '';
        const allOpt = document.createElement('option');
        allOpt.value = '';
        allOpt.textContent = 'All Cameras';
        sel.appendChild(allOpt);
        cameras.forEach(c => {
          const opt = document.createElement('option');
          opt.value = c.id;
          opt.textContent = c.name || c.id;
          sel.appendChild(opt);
        });
        sel.value = prev;
      });
    }

    function setClipTriggerFilter(btn, trig) {
      clipTriggerFilter = trig;
      btn.parentElement.querySelectorAll('button').forEach(b => {
        b.className = b === btn ? 'active-pill' : '';
      });
      renderClips();
    }

    function getFilteredClips() {
      const camFilter = document.getElementById('clipCamFilter').value;
      return clips.filter(c => {
        if (camFilter && c.cameraId !== camFilter) return false;
        if (clipTriggerFilter && c.triggerType !== clipTriggerFilter) return false;
        return true;
      });
    }

    function renderClips() {
      const filtered = getFilteredClips();
      const box = document.getElementById('clipsList');
      box.textContent = '';
      if (!filtered.length) {
        const empty = document.createElement('div');
        empty.className = 'empty-state';
        empty.textContent = 'No recorded clips match this filter yet.';
        box.appendChild(empty);
        return;
      }
      filtered.slice().reverse().forEach(c => {
        const row = document.createElement('div');
        row.className = 'clip-item' + (c.id === activeClipId ? ' active' : '');
        row.onclick = () => selectClipById(c.id, true);

        const left = document.createElement('div');
        const name = document.createElement('div');
        name.className = 'clip-name';
        name.textContent = c.cameraName || c.cameraId;
        const sub = document.createElement('div');
        sub.className = 'clip-sub';
        const dt = new Date(c.timestamp).toLocaleString();
        const sz = c.fileBytes ? (c.fileBytes < 1024 ? (c.fileBytes + ' B') : (Number(c.fileSizeMb).toFixed(2) + ' MB')) : (Number(c.fileSizeMb).toFixed(1) + ' MB');
        const isStub = c.fileBytes && c.fileBytes <= 256;
        sub.textContent = dt + ' • ' + c.durationSeconds + 's • ' + sz + (isStub ? ' (incomplete)' : '');
        left.appendChild(name);
        left.appendChild(sub);

        const tag = document.createElement('span');
        tag.className = 'tag tag-' + (c.triggerType || 'MANUAL');
        tag.textContent = (c.triggerType || 'MANUAL').replace('_ALERT', '');

        row.appendChild(left);
        row.appendChild(tag);
        box.appendChild(row);
      });
    }

    function selectClipById(id, autoPlay) {
      const clip = clips.find(c => c.id === id);
      if (!clip) return;
      activeClipId = clip.id;
      const v = document.getElementById('clipPlayer');
      const dl = document.getElementById('downloadClipLink');
      const diag = document.getElementById('clipDiag');
      dl.href = withMt(clip.streamUrl + '?download=1');
      if (clip.fileBytes && clip.fileBytes <= 256) {
        diag.className = 'clip-meta-bar warn';
        diag.textContent = 'Clip has only ' + clip.fileBytes + ' bytes (incomplete file). Record a fresh clip to play video.';
      } else {
        diag.className = 'clip-meta-bar';
        diag.textContent = (clip.cameraName || clip.cameraId) + ' • ' + new Date(clip.timestamp).toLocaleString() + ' • ' + clip.durationSeconds + 's';
      }
      v.src = withMt(clip.streamUrl);
      v.load();
      v.playbackRate = playbackSpeed;
      if (autoPlay) {
        v.play().catch(() => {
          diag.className = 'clip-meta-bar warn';
          diag.textContent = 'Click Play on the video player or use Download MP4.';
        });
      }
      renderClips();
    }

    function stepClip(delta) {
      const all = getFilteredClips();
      const playable = all.filter(c => !c.fileBytes || c.fileBytes > 256);
      const list = playable.length ? playable : all;
      if (!list.length) return;
      const idx = list.findIndex(c => c.id === activeClipId);
      const nextIdx = idx < 0 ? 0 : Math.max(0, Math.min(list.length - 1, idx + delta));
      selectClipById(list[nextIdx].id, true);
    }

    function cycleSpeed() {
      const speeds = [0.5, 1, 2, 4];
      playbackSpeed = speeds[(speeds.indexOf(playbackSpeed) + 1) % speeds.length];
      document.getElementById('speedBtn').textContent = playbackSpeed + 'x';
      document.getElementById('clipPlayer').playbackRate = playbackSpeed;
    }

    function setAlertSeverity(sev) {
      alertSeverityFilter = sev;
      ['ALL','HIGH','MEDIUM','LOW'].forEach(s => {
        document.getElementById('sev-' + s).classList.toggle('active', s === sev);
      });
      renderAlerts();
    }

    function renderAlerts() {
      const camFilter = document.getElementById('alertCamFilter').value;
      const filtered = alerts.filter(a => {
        if (camFilter && a.cameraId !== camFilter) return false;
        if (alertSeverityFilter !== 'ALL' && a.severity !== alertSeverityFilter) return false;
        return true;
      });
      document.getElementById('alertsSummary').textContent = filtered.length + ' motion events shown';
      const grid = document.getElementById('alertsGrid');
      grid.textContent = '';
      if (!filtered.length) {
        const empty = document.createElement('div');
        empty.className = 'empty-state';
        empty.textContent = 'No motion alerts recorded yet.';
        grid.appendChild(empty);
        return;
      }
      filtered.forEach(a => {
        const card = document.createElement('div');
        card.className = 'alert-card sev-' + (a.severity || 'LOW');

        const head = document.createElement('div');
        head.style.cssText = 'display:flex;align-items:center;justify-content:space-between;gap:8px';
        const title = document.createElement('strong');
        title.textContent = a.cameraName || a.cameraId;
        const sev = document.createElement('span');
        sev.className = 'sev-pill ' + (a.severity || 'LOW');
        sev.textContent = (a.severity || 'LOW') + ' • ' + (a.motionLevel || 0) + '%';
        head.appendChild(title);
        head.appendChild(sev);

        const desc = document.createElement('div');
        desc.style.cssText = 'font-size:12px;color:#cbd5e1';
        desc.textContent = a.description || 'Motion detected';

        const track = document.createElement('div');
        track.className = 'bar-track';
        const fill = document.createElement('div');
        fill.className = 'bar-fill' + ((a.motionLevel || 0) >= 70 ? ' warn' : '');
        fill.style.width = Math.min(100, Math.max(4, Number(a.motionLevel) || 0)) + '%';
        track.appendChild(fill);

        const foot = document.createElement('div');
        foot.style.cssText = 'display:flex;align-items:center;justify-content:space-between;font-size:11px;color:#94a3b8';
        const timeEl = document.createElement('span');
        timeEl.textContent = new Date(a.timestamp).toLocaleString();
        const jumpBtn = document.createElement('button');
        jumpBtn.textContent = 'Live View';
        jumpBtn.onclick = () => { switchTab('live'); openTheater(a.cameraId); };
        foot.appendChild(timeEl);
        foot.appendChild(jumpBtn);

        card.appendChild(head);
        card.appendChild(desc);
        card.appendChild(track);
        card.appendChild(foot);
        grid.appendChild(card);
      });
    }

    function renderHealthView() {
      if (!hubStatus) return;
      const st = hubStatus;
      document.getElementById('scopePill').textContent = st.scope || 'ALL_INTERFACES';

      const epList = document.getElementById('endpointsList');
      epList.textContent = '';
      const eps = st.endpoints || [];
      if (!eps.length) {
        const empty = document.createElement('div');
        empty.className = 'empty-state';
        empty.textContent = 'No active network endpoints discovered.';
        epList.appendChild(empty);
      } else {
        eps.forEach(ep => {
          const row = document.createElement('div');
          row.className = 'ep-row';
          const info = document.createElement('div');
          const kind = document.createElement('div');
          kind.style.cssText = 'font-size:11px;font-weight:800;color:#6ee7b7;margin-bottom:3px';
          kind.textContent = (ep.kind || 'LAN') + ' (' + (ep.interface || '') + ')';
          const urlEl = document.createElement('div');
          urlEl.className = 'ep-url';
          urlEl.textContent = ep.url || '';
          info.appendChild(kind);
          info.appendChild(urlEl);

          const copyBtn = document.createElement('button');
          copyBtn.textContent = 'Copy URL';
          copyBtn.onclick = () => {
            if (navigator.clipboard && ep.url) {
              navigator.clipboard.writeText(ep.url).then(() => showToast('Copied ' + ep.url));
            }
          };
          row.appendChild(info);
          row.appendChild(copyBtn);
          epList.appendChild(row);
        });
      }

      const details = document.getElementById('healthDetails');
      details.textContent = '';
      const items = [
        ['Device Hardware', st.deviceName || 'Android Hub'],
        ['Battery State', st.batteryPercent + '% (' + (st.isPluggedIn ? 'Charging' : 'Battery') + ')'],
        ['Battery Temp', st.batteryTempC > 0 ? (Number(st.batteryTempC).toFixed(1) + '°C (' + (st.thermalStatus || 'NORMAL') + ')') : 'Normal'],
        ['Storage Free', fmtGb(st.freeStorageMb) + (st.totalStorageMb > 0 ? (' / ' + fmtGb(st.totalStorageMb)) : '')],
        ['Memory Used', (st.ramUsedPercent || 0) + '%'],
        ['Hub Uptime', fmtUptime(st.uptimeSeconds)],
        ['Remote Control', st.allowRemoteControl ? 'Enabled' : 'Read-only'],
        ['Signed-In User', st.username || 'admin']
      ];
      items.forEach(([k, v]) => {
        const box = document.createElement('div');
        box.className = 'kv-box';
        const lbl = document.createElement('div');
        lbl.className = 'metric-label';
        lbl.textContent = k;
        const val = document.createElement('div');
        val.className = 'metric-val';
        val.style.fontSize = '13px';
        val.textContent = v;
        box.appendChild(lbl);
        box.appendChild(val);
        details.appendChild(box);
      });
    }

    async function ptzCmd(action, pan = 0, tilt = 0, zoom = 0) {
      if (!theaterCamId) return;
      const stEl = document.getElementById('ptzStatus');
      stEl.className = 'ptz-log';
      stEl.textContent = action === 'probe' ? 'Querying ONVIF service…' : ('Sending PTZ ' + action + '…');
      const res = await api('/api/cameras/' + encodeURIComponent(theaterCamId) + '/ptz', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({action, pan, tilt, zoom})
      }).catch(e => ({ok:false, message:e.message}));
      stEl.className = res.ok ? 'ptz-log' : 'ptz-log warn';
      stEl.textContent = res.message || action;
    }

    function ptzSpeedVal() { return parseFloat(document.getElementById('ptzSpeed').value) || 0.65; }
    function ptzHold(panDir, tiltDir, zoomDir) {
      const sp = ptzSpeedVal();
      ptzCmd('move', panDir * sp, tiltDir * sp, zoomDir);
      clearTimeout(holdTimer);
      holdTimer = setTimeout(() => ptzCmd('stop'), 2500);
    }
    function ptzHoldStop() { clearTimeout(holdTimer); ptzCmd('stop'); }
    function ptzStep(pan, tilt, zoom) { ptzCmd('move', pan, tilt, zoom); setTimeout(() => ptzCmd('stop'), 400); }

    async function toggleRecById(id) {
      const cam = cameras.find(c => c.id === id);
      const isRec = !!(cam && cam.isRecording);
      const res = await api('/api/cameras/' + encodeURIComponent(id) + '/record/' + (isRec ? 'stop' : 'start'), { method: 'POST' });
      showToast(res.ok ? (isRec ? 'Recording stopped' : 'Recording started') : 'Recording command failed', !res.ok);
      setTimeout(() => refreshAll(false), 500);
    }

    function toggleTheaterRec() { if (theaterCamId) toggleRecById(theaterCamId); }

    async function bulkRecord(start) {
      if (!cameras.length) return;
      const targets = cameras.filter(c => start ? !c.isRecording : c.isRecording);
      if (!targets.length) {
        showToast(start ? 'All cameras are already recording' : 'No cameras are recording');
        return;
      }
      await Promise.all(targets.map(c =>
        api('/api/cameras/' + encodeURIComponent(c.id) + '/record/' + (start ? 'start' : 'stop'), { method: 'POST' }).catch(() => null)
      ));
      showToast(start ? ('Started recording on ' + targets.length + ' camera(s)') : ('Stopped ' + targets.length + ' recording(s)'));
      setTimeout(() => refreshAll(false), 550);
    }

    async function snapCam(id) {
      const res = await api('/api/cameras/' + encodeURIComponent(id) + '/snapshot', { method: 'POST' });
      showToast(res.ok ? 'Snapshot saved to hub gallery' : 'Snapshot failed (stream not ready)', !res.ok);
    }

    function snapTheaterCam() { if (theaterCamId) snapCam(theaterCamId); }

    async function logout() {
      await fetch('/api/logout', { method: 'POST', credentials: 'same-origin' });
      location.reload();
    }

    const clipPlayerEl = document.getElementById('clipPlayer');
    clipPlayerEl.addEventListener('error', () => {
      const diag = document.getElementById('clipDiag');
      diag.className = 'clip-meta-bar warn';
      const code = clipPlayerEl.error ? clipPlayerEl.error.code : 0;
      diag.textContent = 'Browser could not decode this clip (code ' + code + '). Use Download MP4 or record a fresh clip.';
    });
    clipPlayerEl.addEventListener('ended', () => {
      if (document.getElementById('autoNext').checked) stepClip(1);
    });

    document.addEventListener('keydown', e => {
      if (!theaterCamId) return;
      if (e.key === 'Escape') { closeTheater(); return; }
      if (hubStatus && !hubStatus.allowRemoteControl) return;
      const sp = ptzSpeedVal();
      if (e.key === 'ArrowUp') { e.preventDefault(); ptzStep(0, sp, 0); }
      else if (e.key === 'ArrowDown') { e.preventDefault(); ptzStep(0, -sp, 0); }
      else if (e.key === 'ArrowLeft') { e.preventDefault(); ptzStep(-sp, 0, 0); }
      else if (e.key === 'ArrowRight') { e.preventDefault(); ptzStep(sp, 0, 0); }
    });

    refreshAll(false);
    setInterval(() => { if (!document.hidden) refreshAll(false); }, 10000);
  </script>
</body>
</html>
""".trimIndent()
    }
}
