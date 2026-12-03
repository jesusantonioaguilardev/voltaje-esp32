// Genera docs/Voltaje_ESP32_Documentacion.pdf con todos los documentos y sus diagramas.
//
// Uso (desde la raíz del repositorio, con internet para cargar marked y mermaid):
//   node docs/herramientas/generar_pdf.js
//
// Cómo funciona: junta los archivos Markdown en una sola página HTML, que en el navegador
// convierte el Markdown con "marked" y dibuja los diagramas con "mermaid"; luego Microsoft Edge
// (modo sin ventana) imprime esa página a PDF.
const fs = require('fs');
const path = require('path');
const os = require('os');
const { execFileSync } = require('child_process');

const raiz = path.resolve(__dirname, '..', '..');
const docs = path.join(raiz, 'docs');
const salida = path.join(docs, 'Voltaje_ESP32_Documentacion.pdf');

const archivos = [
  'docs/00-conceptos.md',
  'docs/01-especificacion.md',
  'docs/02-arquitectura.md',
  'docs/03-versiones.md',
  'docs/04-app-android.md',
  'docs/05-firmware-esp32.md',
  'docs/06-pagina-web.md',
  'docs/07-base-de-datos-y-protocolo.md',
  'docs/08-hardware.md',
  'docs/09-instalacion-y-pruebas.md',
  'docs/10-preguntas-frecuentes.md',
  'docs/11-uso-de-ia.md',
  'esp32/indicador_ws/README.md',
  'historico/v1-conexion-por-ip/README.md',
];

const capitulos = archivos.map(a => ({ archivo: a, md: fs.readFileSync(path.join(raiz, a), 'utf8') }));
const fecha = new Date().toLocaleDateString('es-MX', { year: 'numeric', month: 'long', day: 'numeric' });

const html = `<!doctype html><html lang="es"><head><meta charset="utf-8"><title>Voltaje ESP32 — Documentación</title>
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Space+Grotesk:wght@500;700&family=Inter:wght@400;600&family=JetBrains+Mono:wght@400;600&display=swap">
<style>
@page { size: A4; margin: 18mm 16mm 18mm 16mm; }
body { font-family: Inter, 'Segoe UI', Arial, sans-serif; font-size: 10.5pt; line-height: 1.5; color: #1E2433; }
h1, h2, h3 { font-family: 'Space Grotesk', 'Segoe UI', Arial, sans-serif; color: #0B1220; line-height: 1.2; break-after: avoid; }
h1 { font-size: 22pt; border-bottom: 3px solid #FACC15; padding-bottom: 6px; margin: 0 0 14px; }
h2 { font-size: 15pt; margin: 22px 0 8px; }
h3 { font-size: 12pt; margin: 16px 0 6px; }
.capitulo { break-before: page; }
.origen { font-family: 'JetBrains Mono', Consolas, monospace; font-size: 8pt; color: #6B7280; margin-bottom: 4px; }
table { border-collapse: collapse; width: 100%; margin: 8px 0 12px; font-size: 9pt; break-inside: auto; }
tr { break-inside: avoid; }
th, td { border: 1px solid #D5D9E2; padding: 4px 6px; text-align: left; vertical-align: top; }
th { background: #EEF1F6; }
code { font-family: 'JetBrains Mono', Consolas, monospace; font-size: 8.5pt; background: #F1F3F7; padding: 1px 3px; border-radius: 3px; }
pre { background: #0B1220; color: #EAF0F8; padding: 10px 12px; border-radius: 6px; white-space: pre-wrap; word-break: break-word; break-inside: avoid; }
pre code { background: none; color: inherit; padding: 0; }
blockquote { border-left: 4px solid #FACC15; margin: 10px 0; padding: 4px 12px; background: #FFFBEA; }
.mermaid { text-align: center; margin: 12px 0; break-inside: avoid; }
.mermaid svg { max-width: 100%; height: auto; }
a { color: #0369A1; text-decoration: none; }
.portada { height: 250mm; display: flex; flex-direction: column; justify-content: center; }
.portada .eyebrow { font-family: 'JetBrains Mono', monospace; letter-spacing: .15em; color: #B45309; font-size: 10pt; }
.portada h1 { font-size: 46pt; border: none; margin: 10px 0; }
.portada h1 span { color: #CA8A04; }
.portada p { font-size: 13pt; color: #4B5563; max-width: 140mm; }
.indice { break-before: page; }
.indice ol { font-size: 11.5pt; line-height: 2; }
</style></head><body>
<section class="portada">
  <div class="eyebrow">DOCUMENTACIÓN DEL PROYECTO</div>
  <h1>Voltaje <span>ESP32</span></h1>
  <p>Sistema de monitoreo de voltaje con ESP32, app Android, página web, base de datos MySQL/MariaDB e indicador con LED RGB y buzzer.</p>
  <p style="margin-top:24px; font-size:11pt">Repositorio: github.com/jesusantonioaguilardev/voltaje-esp32<br>Versión 2.0 · ${fecha}</p>
</section>
<section class="indice"><h1>Contenido</h1><ol id="indice"></ol></section>
<div id="contenido"></div>
<script src="https://cdn.jsdelivr.net/npm/marked@12.0.2/marked.min.js"></script>
<script src="https://cdn.jsdelivr.net/npm/mermaid@10.9.1/dist/mermaid.min.js"></script>
<script>
const capitulos = ${JSON.stringify(capitulos)};
const cont = document.getElementById('contenido'), ind = document.getElementById('indice');
capitulos.forEach(c => {
  const sec = document.createElement('section');
  sec.className = 'capitulo';
  sec.innerHTML = '<div class="origen">' + c.archivo + '</div>' + marked.parse(c.md);
  sec.querySelectorAll('pre code.language-mermaid').forEach(code => {
    const div = document.createElement('div');
    div.className = 'mermaid';
    div.textContent = code.textContent;
    code.parentElement.replaceWith(div);
  });
  cont.appendChild(sec);
  const h = sec.querySelector('h1');
  const li = document.createElement('li');
  li.textContent = h ? h.textContent : c.archivo;
  ind.appendChild(li);
});
mermaid.initialize({ startOnLoad: false, theme: 'default', flowchart: { htmlLabels: true }, securityLevel: 'loose' });
mermaid.run({ querySelector: '.mermaid' }).then(() => { document.title = 'LISTO'; });
</script></body></html>`;

const tmp = path.join(os.tmpdir(), 'voltaje_doc_' + Date.now() + '.html');
fs.writeFileSync(tmp, html, 'utf8');

const edge = ['C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
              'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe'].find(p => fs.existsSync(p));
if (!edge) { console.error('No se encontró Microsoft Edge.'); process.exit(1); }

execFileSync(edge, ['--headless=new', '--disable-gpu', '--no-pdf-header-footer', '--run-all-compositor-stages-before-draw',
  '--virtual-time-budget=30000', '--print-to-pdf=' + salida, 'file:///' + tmp.replace(/\\/g, '/')], { stdio: 'inherit' });
fs.unlinkSync(tmp);
console.log('PDF generado: ' + salida + ' (' + Math.round(fs.statSync(salida).size / 1024) + ' KB)');
