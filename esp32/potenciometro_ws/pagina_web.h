// Página web que sirve el ESP32 sensor en http://IP_DEL_ESP32/
// Se conecta al mismo servidor WebSocket que usan las apps (puerto 8080) y muestra
// las lecturas en vivo. También permite elegir y probar la alarma del ESP32 indicador.
#pragma once

const char PAGINA_WEB[] PROGMEM = R"rawliteral(<!doctype html>
<html lang="es">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Voltaje ESP32</title>
<style>
:root{--bg:#f4f6f9;--card:#fff;--txt:#111827;--sub:#5b6472;--line:#e2e6ec;--acc:#b45309;--ok:#15803d;--warn:#c2410c;--bad:#dc2626;--off:#64748b;--banda:rgba(21,128,61,.10)}
@media (prefers-color-scheme:dark){:root{--bg:#0f172a;--card:#1e293b;--txt:#e5e7eb;--sub:#94a3b8;--line:#334155;--acc:#facc15;--ok:#22c55e;--warn:#f59e0b;--bad:#f87171;--off:#64748b;--banda:rgba(34,197,94,.12)}}
*{box-sizing:border-box}
body{margin:0;font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;background:var(--bg);color:var(--txt)}
main{max-width:720px;margin:0 auto;padding:16px;display:grid;gap:12px}
.card{background:var(--card);border:1px solid var(--line);border-radius:14px;padding:16px}
h1{font-size:18px;margin:0}
h2{font-size:16px;margin:0 0 4px}
.cab{display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap}
.estado{display:flex;align-items:center;gap:8px;color:var(--sub);font-size:14px}
.punto{width:10px;height:10px;border-radius:50%;background:var(--off);flex:none}
.valor{font-size:clamp(48px,14vw,72px);font-weight:700;line-height:1.05;margin:12px 0 4px;font-variant-numeric:tabular-nums}
.rango{font-weight:600}
.barra{height:10px;background:var(--line);border-radius:6px;overflow:hidden;margin-top:12px}
.barra>div{height:100%;width:0;background:var(--acc);transition:width .3s}
.fila{display:flex;gap:12px;flex-wrap:wrap}
.fila>div{flex:1;min-width:110px}
.et{font-size:12px;color:var(--sub)}
.num{font-size:20px;font-weight:600;font-variant-numeric:tabular-nums}
canvas{width:100%;height:190px;display:block;margin-top:8px}
label{display:block;font-size:13px;color:var(--sub);margin:10px 0 4px}
select,textarea,input{width:100%;font:inherit;padding:9px;border-radius:8px;border:1px solid var(--line);background:var(--bg);color:var(--txt)}
textarea{min-height:96px;resize:vertical}
button{font:inherit;padding:10px 14px;border-radius:10px;border:1px solid var(--line);background:var(--bg);color:var(--txt);cursor:pointer}
button.pri{background:var(--acc);color:#111;border-color:transparent;font-weight:600}
button:disabled{opacity:.5;cursor:default}
.ayuda{font-size:12px;color:var(--sub);margin:6px 0 0}
</style>
</head>
<body>
<main>
  <section class="card">
    <div class="cab">
      <h1>Voltaje ESP32</h1>
      <div class="estado"><span class="punto" id="punto"></span><span id="conexion">Conectando…</span></div>
    </div>
    <div class="valor" id="valor">— V</div>
    <div class="rango" id="rango">Esperando datos…</div>
    <div class="barra" title="Posición del potenciómetro"><div id="pos"></div></div>
    <div class="fila" style="margin-top:14px">
      <div><div class="et">Mín</div><div class="num" id="min">—</div></div>
      <div><div class="et">Promedio</div><div class="num" id="prom">—</div></div>
      <div><div class="et">Máx</div><div class="num" id="max">—</div></div>
      <div><div class="et">Conectados</div><div class="num" id="apps">—</div></div>
    </div>
  </section>

  <section class="card">
    <div class="cab"><h2>Últimos 2 minutos</h2><button id="reiniciar">Reiniciar</button></div>
    <canvas id="graf" aria-label="Gráfica del voltaje de los últimos 2 minutos"></canvas>
  </section>

  <section class="card">
    <h2>Rango normal</h2>
    <div class="fila">
      <div><label for="amin">Mínimo (V)</label><input id="amin" type="number" step="0.1" inputmode="decimal"></div>
      <div><label for="amax">Máximo (V)</label><input id="amax" type="number" step="0.1" inputmode="decimal"></div>
    </div>
    <p class="ayuda">Solo cambia los colores de esta página y se guarda en este navegador. El indicador usa 110–135 V.</p>
  </section>

  <section class="card">
    <h2>Alarma del indicador</h2>
    <label for="tipo">Tipo de alarma</label>
    <select id="tipo">
      <option value="0">Sirena (dos tonos)</option>
      <option value="1">Pitido intermitente</option>
      <option value="2">Melodía de aviso</option>
      <option value="3">Melodía personalizada</option>
      <option value="4">Solo LED (sin sonido)</option>
    </select>
    <div id="cajaMel">
      <label for="mel">Melodía (solfeo o RTTTL)</label>
      <textarea id="mel" maxlength="1500" placeholder="do re mi, fa sol - la si >do_"></textarea>
      <p class="ayuda">do re mi fa sol la si · &gt;nota = octava arriba · &lt;nota = abajo · # sostenido · b bemol ·
        acento (lá) o _ = nota larga · coma, guion y salto de línea = pausas · b=180 = velocidad.
        También acepta RTTTL (nombre:d=4,o=5,b=120:c,d,e).</p>
    </div>
    <div class="fila" style="margin-top:12px">
      <button class="pri" id="guardar">Guardar en el indicador</button>
      <button id="probar">Probar alarma</button>
    </div>
    <p class="ayuda" id="msgAlarma"></p>
  </section>
</main>

<script>
const $ = id => document.getElementById(id);
const VENTANA = 120000, MARGEN = 5;
let ws = null, datos = [], sMin = null, sMax = null, sSuma = 0, sN = 0;

function leer(k, d) { try { const v = parseFloat(localStorage.getItem(k)); return isNaN(v) ? d : v; } catch (e) { return d; } }
function guardar(k, v) { try { localStorage.setItem(k, v); } catch (e) {} }
const rango = { min: leer('amin', 110), max: leer('amax', 135) };
$('amin').value = rango.min; $('amax').value = rango.max;
['amin', 'amax'].forEach(id => $(id).addEventListener('change', () => {
  const v = parseFloat($(id).value);
  if (!isNaN(v)) { rango[id === 'amin' ? 'min' : 'max'] = v; guardar(id, v); dibujar(); }
}));

function css(v) { return getComputedStyle(document.documentElement).getPropertyValue(v).trim(); }
function estadoConexion(color, texto) { $('punto').style.background = css(color); $('conexion').textContent = texto; }

// Conexión en vivo: primero WebSocket (puerto 8080). Si el navegador o la red no lo
// permiten, cambia a modo HTTP: pide /api cada segundo por el mismo puerto de la página.
let fallos = 0, modoHttp = false, ultimaHttp = 0;
function conectar() {
  if (modoHttp) return;
  estadoConexion('--warn', 'Conectando…');
  let abierto = false;
  try { ws = new WebSocket('ws://' + location.hostname + ':8080/'); } catch (e) { return pasarAHttp(); }
  ws.onopen = () => { abierto = true; fallos = 0; estadoConexion('--ok', 'En vivo · ' + location.hostname); };
  ws.onclose = () => {
    if (!abierto && ++fallos >= 2) return pasarAHttp();
    estadoConexion('--off', 'Sin conexión, reintentando…'); setTimeout(conectar, 3000);
  };
  ws.onerror = () => ws.close();
  ws.onmessage = e => {
    let m; try { m = JSON.parse(e.data); } catch (x) { return; }
    if (m.cmd === 'alarma') { mostrarConfig(m); return; }
    if (typeof m.vrms === 'number') nuevaLectura(m);
  };
}
function pasarAHttp() {
  modoHttp = true; ws = null;
  fetch('/api/alarma').then(r => r.json()).then(mostrarConfig).catch(() => {});
  setInterval(async () => {
    try {
      const r = await fetch('/api', { cache: 'no-store' });
      nuevaLectura(await r.json()); ultimaHttp = Date.now();
      estadoConexion('--ok', 'En vivo (HTTP) · ' + location.hostname);
    } catch (e) {
      if (Date.now() - ultimaHttp > 4000) estadoConexion('--off', 'Sin conexión, reintentando…');
    }
  }, 1000);
}
function enviarComando(obj) {
  if (ws && ws.readyState === 1) { ws.send(JSON.stringify(obj)); return Promise.resolve(true); }
  if (!modoHttp) return Promise.resolve(false);
  const ruta = obj.cmd === 'probar' ? '/api/probar' : '/api/alarma';
  return fetch(ruta, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(obj) })
    .then(r => r.ok).catch(() => false);
}

function nuevaLectura(m) {
  const v = m.vrms, ahora = Date.now();
  $('valor').textContent = v.toFixed(1) + ' V';
  if (typeof m.pos === 'number') $('pos').style.width = m.pos + '%';
  if (typeof m.apps === 'number') $('apps').textContent = m.apps;
  sMin = sMin === null ? v : Math.min(sMin, v);
  sMax = sMax === null ? v : Math.max(sMax, v);
  sSuma += v; sN++;
  $('min').textContent = sMin.toFixed(1); $('max').textContent = sMax.toFixed(1);
  $('prom').textContent = (sSuma / sN).toFixed(1);

  let txt, color;
  if (v < rango.min || v > rango.max) { txt = 'Fuera de rango (' + rango.min + '–' + rango.max + ' V)'; color = '--bad'; }
  else if (v < rango.min + MARGEN || v > rango.max - MARGEN) { txt = 'Cerca del límite'; color = '--warn'; }
  else { txt = 'Normal'; color = '--ok'; }
  $('rango').textContent = txt; $('rango').style.color = css(color); $('valor').style.color = css(color);

  datos.push({ t: ahora, v });
  datos = datos.filter(p => ahora - p.t <= VENTANA);
  dibujar();
}

function dibujar() {
  const c = $('graf'), r = window.devicePixelRatio || 1;
  const w = c.clientWidth, h = c.clientHeight;
  c.width = w * r; c.height = h * r;
  const g = c.getContext('2d'); g.scale(r, r); g.clearRect(0, 0, w, h);
  const izq = 44, ab = 6, ancho = w - izq, alto = h - ab;
  let lo = Math.min(rango.min, ...datos.map(p => p.v)) - 5;
  let hi = Math.max(rango.max, ...datos.map(p => p.v)) + 5;
  const y = v => alto - (v - lo) / (hi - lo) * alto;
  g.fillStyle = css('--banda'); g.fillRect(izq, y(rango.max), ancho, y(rango.min) - y(rango.max));
  g.font = '11px system-ui,sans-serif'; g.fillStyle = css('--sub'); g.strokeStyle = css('--line'); g.lineWidth = 1;
  for (let i = 0; i <= 4; i++) {
    const v = lo + (hi - lo) * i / 4, yy = y(v);
    g.beginPath(); g.moveTo(izq, yy); g.lineTo(w, yy); g.stroke();
    g.fillText(v.toFixed(0) + ' V', 0, yy + 4);
  }
  if (datos.length < 2) return;
  const t1 = datos[datos.length - 1].t, t0 = t1 - VENTANA;
  const x = t => izq + (t - t0) / VENTANA * ancho;
  g.strokeStyle = css('--acc'); g.lineWidth = 2; g.beginPath();
  datos.forEach((p, i) => i ? g.lineTo(x(p.t), y(p.v)) : g.moveTo(x(p.t), y(p.v)));
  g.stroke();
}

function mostrarMel() { $('cajaMel').style.display = $('tipo').value === '3' ? '' : 'none'; }
function mostrarConfig(m) {
  if (document.activeElement === $('mel') || document.activeElement === $('tipo')) return;
  $('tipo').value = String(m.tipo ?? 0);
  if (typeof m.melodia === 'string') $('mel').value = m.melodia;
  mostrarMel();
}
async function enviarConfig() {
  const ok = await enviarComando({ cmd: 'alarma', tipo: parseInt($('tipo').value, 10), melodia: $('mel').value.slice(0, 1500) });
  if (!ok) $('msgAlarma').textContent = 'Sin conexión con el ESP32.';
  return ok;
}
$('tipo').addEventListener('change', mostrarMel);
$('guardar').addEventListener('click', async () => { if (await enviarConfig()) $('msgAlarma').textContent = 'Guardado en el indicador.'; });
$('probar').addEventListener('click', async () => {
  if (!(await enviarConfig())) return;
  setTimeout(() => enviarComando({ cmd: 'probar' }), 300);
  $('msgAlarma').textContent = 'Sonando en el indicador unos segundos…';
});
$('reiniciar').addEventListener('click', () => { datos = []; sMin = sMax = null; sSuma = sN = 0; ['min', 'max', 'prom'].forEach(id => $(id).textContent = '—'); dibujar(); });
window.addEventListener('resize', dibujar);
mostrarMel(); dibujar(); conectar();
</script>
</body>
</html>)rawliteral";
