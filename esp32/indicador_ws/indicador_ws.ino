/*
 * ESP32 INDICADOR: LED RGB + buzzer pasivo que reaccionan al voltaje del ESP32 sensor.
 *
 * Se conecta por WiFi al servidor WebSocket del ESP32 sensor (sketch potenciometro_ws),
 * igual que lo hace la app, y recibe cada lectura {"id":"esp32-pot","vrms":127.3,...}.
 * No necesita ningún teléfono encendido.
 *
 *   Verde    -> voltaje normal (dentro de ALARMA_MIN..ALARMA_MAX y lejos de los límites)
 *   Amarillo -> cerca de un límite (a menos de MARGEN volts)
 *   Rojo     -> fuera de rango  + el buzzer suena (alarma de dos tonos)
 *   Azul parpadeando -> sin conexión con el ESP32 sensor / sin datos
 *
 * Botón BOOT (GPIO0): silencia la alarma hasta que el voltaje vuelva al rango normal.
 *
 * Librería: "WebSockets" de Markus Sattler (Links2004)   |   Placa: "ESP32 Dev Module"
 *
 * Conexiones (LED RGB de 4 patas, la pata más larga es la común):
 *   GPIO25 -> 220 Ω -> pata R      GPIO26 -> 220 Ω -> pata G      GPIO27 -> 220 Ω -> pata B
 *   Pata común -> GND (cátodo común)   o   -> 3V3 (ánodo común; poner ANODO_COMUN = true)
 * Buzzer pasivo:  (+) -> GPIO23    (−) -> GND
 */
#include <WiFi.h>
#include <WiFiMulti.h>
#include <ESPmDNS.h>
#include <esp_arduino_version.h>
#include <WebSocketsClient.h>
#include <Preferences.h>
#include <vector>

// ------------------------- CONFIGURACIÓN -------------------------
struct Red { const char* ssid; const char* clave; };
const Red REDES[] = {
  { "tecnm_hillo",   "" },                       // escuela (abierta)
  { "INFINITUM1896", "ESCRIBE_AQUI_LA_CLAVE" },  // casa: escribe tu contraseña del WiFi
};

// ESP32 sensor: se busca solo por mDNS ("_voltaje._tcp"); si no aparece se usa esta IP.
const char* IP_SENSOR     = "192.168.4.153";
const uint16_t PUERTO_SENSOR = 8080;

// Rango (el mismo que en la app: Ajustes -> Alarma mín / máx)
const float ALARMA_MIN = 110.0;   // V
const float ALARMA_MAX = 135.0;   // V
const float MARGEN     = 5.0;     // V: a menos de esto de un límite se pone amarillo

// Pines
const int  PIN_R = 25, PIN_G = 26, PIN_B = 27;
const bool ANODO_COMUN = false;   // true si la pata común del LED va a 3V3
const int  PIN_BUZZER  = 23;
const int  PIN_BOTON   = 0;       // botón BOOT de la placa
const int  BRILLO      = 255;     // brillo máximo del LED (0–255)
// -----------------------------------------------------------------

enum Estado { SIN_CONEXION, NORMAL, CERCA, FUERA };

// Tipos de alarma (se eligen desde la app: Ajustes -> Alarma del indicador)
enum TipoAlarma { SIRENA = 0, PITIDO = 1, MELODIA = 2, PERSONALIZADA = 3, SOLO_LED = 4 };
const char* NOMBRES_ALARMA[] = { "Sirena", "Pitido intermitente", "Melodia", "Melodia personalizada", "Solo LED" };

// Melodía original (tipo MELODIA) en formato RTTTL.
const char* MELODIA_ORIGINAL = "Aviso:d=8,o=5,b=160:e,g,b,e6,4p,d6,b,g,4d,p,e,g,b,d6,4e6";

Preferences prefs;
int tipoAlarma = SIRENA;
String melodiaPersonalizada = "";
unsigned long pruebaHasta = 0;      // "Probar alarma": suena hasta este momento

WiFiMulti wifiMulti;
WebSocketsClient ws;
bool conectado = false;
String ipSensor = "";
unsigned long ultimaBusqueda = 0;
unsigned long ultimoDato = 0;
float voltaje = 0;
Estado estado = SIN_CONEXION;
bool silenciado = false;

// ---------------- LED RGB (PWM) ----------------
void escribirPwm(int pin, int canal, int valor) {
  if (ANODO_COMUN) valor = 255 - valor;
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  ledcWrite(pin, valor);
#else
  ledcWrite(canal, valor);
#endif
}

void color(int r, int g, int b) {
  escribirPwm(PIN_R, 0, r * BRILLO / 255);
  escribirPwm(PIN_G, 1, g * BRILLO / 255);
  escribirPwm(PIN_B, 2, b * BRILLO / 255);
}

// ---------------- Buzzer pasivo (tono por PWM) ----------------
void tono(int frecuencia) {
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  ledcWriteTone(PIN_BUZZER, frecuencia);   // 0 = silencio
#else
  ledcWriteTone(3, frecuencia);
#endif
}

// ---------------- Melodías RTTTL ----------------
// RTTTL es el formato de los tonos de celular: "nombre:d=4,o=5,b=120:c,8d,e,p,2g"
//   d = duración por defecto, o = octava por defecto, b = tempo (negras por minuto)
//   cada nota: [duración]letra[#][.][octava]   (p = silencio)
struct Nota { int frecuencia; int ms; };
void agregarNota(std::vector<Nota>& v, int f, long ms);   // definida más abajo (sección Solfeo)
std::vector<Nota> melodia;           // melodía que se está usando ahora
size_t notaActual = 0;
unsigned long finNota = 0;

std::vector<Nota> parsearRtttl(const String& texto) {
  std::vector<Nota> notas;
  int p1 = texto.indexOf(':'), p2 = texto.indexOf(':', p1 + 1);
  if (p1 < 0 || p2 < 0) return notas;
  int dDef = 4, oDef = 6, bpm = 63;
  String ajustes = texto.substring(p1 + 1, p2);
  ajustes.replace(" ", "");
  int i;
  if ((i = ajustes.indexOf("d=")) >= 0) dDef = ajustes.substring(i + 2).toInt();
  if ((i = ajustes.indexOf("o=")) >= 0) oDef = ajustes.substring(i + 2).toInt();
  if ((i = ajustes.indexOf("b=")) >= 0) bpm  = ajustes.substring(i + 2).toInt();
  if (dDef <= 0) dDef = 4;
  if (bpm <= 0) bpm = 63;
  long redonda = (60L * 1000L / bpm) * 4;   // duración de una redonda en ms

  // Frecuencias de la octava 4 (C4..B4); cada octava arriba duplica.
  const float BASE[] = { 261.63, 277.18, 293.66, 311.13, 329.63, 349.23, 369.99, 392.00, 415.30, 440.00, 466.16, 493.88 };
  String cuerpo = texto.substring(p2 + 1);
  cuerpo.toLowerCase();
  cuerpo.replace(" ", "");
  int pos = 0;
  while (pos < (int)cuerpo.length() && notas.size() < 600) {
    int fin = cuerpo.indexOf(',', pos);
    if (fin < 0) fin = cuerpo.length();
    String n = cuerpo.substring(pos, fin);
    pos = fin + 1;
    if (n.length() == 0) continue;

    int k = 0, dur = 0;
    while (k < (int)n.length() && isDigit(n[k])) dur = dur * 10 + (n[k++] - '0');
    if (dur == 0) dur = dDef;
    if (k >= (int)n.length()) continue;
    char letra = n[k++];
    int semitono = -1;
    switch (letra) {
      case 'c': semitono = 0; break;  case 'd': semitono = 2; break;  case 'e': semitono = 4; break;
      case 'f': semitono = 5; break;  case 'g': semitono = 7; break;  case 'a': semitono = 9; break;
      case 'b': case 'h': semitono = 11; break;  default: semitono = -1;   // 'p' = silencio
    }
    bool sostenido = false, punto = false;
    int octava = oDef;
    while (k < (int)n.length()) {
      char c = n[k++];
      if (c == '#') sostenido = true;
      else if (c == '.') punto = true;
      else if (isDigit(c)) octava = c - '0';
    }
    long ms = redonda / dur;
    if (punto) ms += ms / 2;
    int f = 0;
    if (semitono >= 0) {
      int s = semitono + (sostenido ? 1 : 0);
      f = (int)(BASE[s % 12] * powf(2.0f, octava - 4 + s / 12));
    }
    agregarNota(notas, f, ms);
  }
  return notas;
}

// ---------------- Solfeo ----------------
// Formato en español, tal como se escribe a mano:
//   notas: do re mi fa sol la si   (pegadas también valen: "mimi" = mi mi)
//   >nota = una octava arriba    <nota = una octava abajo
//   nota# = sostenido            notab = bemol (ej. sib)
//   nota con acento (lá, sí…) o seguida de "_" = nota larga
//   coma = pausa corta   guion = pausa   salto de línea = pausa larga
//   opcional: "b=150" en cualquier parte para cambiar la velocidad (negras por minuto)
void agregarNota(std::vector<Nota>& v, int f, long ms) {
  if (f > 0 && ms > 40) { v.push_back({ f, (int)(ms - 25) }); v.push_back({ 0, 25 }); }  // separa notas repetidas
  else v.push_back({ f, (int)ms });
}

std::vector<Nota> parsearSolfeo(String s) {
  std::vector<Nota> notas;
  s.replace("\\n", "\n");
  const char* conAcento[] = { "á", "é", "í", "ó", "ú", "Á", "É", "Í", "Ó", "Ú" };
  const char* sinAcento[] = { "a'", "e'", "i'", "o'", "u'", "a'", "e'", "i'", "o'", "u'" };
  for (int k = 0; k < 10; k++) s.replace(conAcento[k], sinAcento[k]);
  s.toLowerCase();

  int bpm = 150;
  int ib = s.indexOf("b=");
  if (ib >= 0) { int v = s.substring(ib + 2).toInt(); if (v > 20 && v < 600) bpm = v; }
  long negra = 60000L / bpm, corchea = negra / 2;

  const float BASE[] = { 261.63, 277.18, 293.66, 311.13, 329.63, 349.23, 369.99, 392.00, 415.30, 440.00, 466.16, 493.88 };
  struct Nombre { const char* txt; int semitono; };
  const Nombre NOMBRES[] = { { "sol", 7 }, { "do", 0 }, { "re", 2 }, { "mi", 4 }, { "fa", 5 }, { "la", 9 }, { "si", 11 } };

  int i = 0, n = s.length(), octavaExtra = 0;
  while (i < n && notas.size() < 600) {
    char c = s[i];
    if (c == 'b' && i + 1 < n && s[i + 1] == '=') { i += 2; while (i < n && isDigit(s[i])) i++; continue; }
    if (c == '>') { octavaExtra++; i++; continue; }
    if (c == '<') { octavaExtra--; i++; continue; }
    if (c == '\n') { agregarNota(notas, 0, negra); i++; continue; }
    if (c == '-')  { agregarNota(notas, 0, corchea); i++; continue; }
    if (c == ',')  { agregarNota(notas, 0, corchea / 2); i++; continue; }

    int semitono = -1, largo = 0;
    for (const Nombre& nm : NOMBRES) {
      int l = strlen(nm.txt);
      if (s.substring(i, i + l) == nm.txt) { semitono = nm.semitono; largo = l; break; }
    }
    if (semitono < 0) { i++; continue; }          // cualquier otro carácter se ignora
    i += largo;

    bool larga = false;
    while (i < n) {                                // modificadores pegados a la nota
      char m = s[i];
      if (m == '\'' || m == '_') { larga = true; i++; }
      else if (m == '#') { semitono++; i++; }
      else if (m == 'b' && !(i + 1 < n && s[i + 1] == '=')) { semitono--; i++; }
      else break;
    }
    int octava = 5 + octavaExtra;                  // octava base 5: suena bien en un buzzer
    if (semitono < 0)  { semitono += 12; octava--; }
    if (semitono > 11) { semitono -= 12; octava++; }
    int f = (int)(BASE[semitono] * powf(2.0f, octava - 4));
    agregarNota(notas, f, larga ? negra : corchea);
    octavaExtra = 0;                               // > y < solo afectan a la nota siguiente
  }
  return notas;
}

// RTTTL si tiene la forma "nombre:ajustes:notas"; si no, se interpreta como solfeo.
std::vector<Nota> parsearMelodia(const String& texto) {
  int p1 = texto.indexOf(':');
  if (p1 >= 0 && texto.indexOf(':', p1 + 1) > p1) return parsearRtttl(texto);
  return parsearSolfeo(texto);
}

// Carga la melodía según el tipo elegido.
void prepararMelodia() {
  if (tipoAlarma == PERSONALIZADA && melodiaPersonalizada.length()) melodia = parsearMelodia(melodiaPersonalizada);
  else melodia = parsearRtttl(MELODIA_ORIGINAL);
  if (melodia.empty()) melodia = parsearRtttl(MELODIA_ORIGINAL);   // RTTTL inválido -> la original
  notaActual = 0;
  finNota = 0;
}

// Toca la melodía sin bloquear: cada llamada avanza a la siguiente nota cuando toca.
void sonarMelodia() {
  unsigned long t = millis();
  if (t < finNota) return;
  if (notaActual >= melodia.size()) {          // terminó: pausa y vuelve a empezar
    tono(0);
    notaActual = 0;
    finNota = t + 700;
    return;
  }
  const Nota& n = melodia[notaActual++];
  tono(n.frecuencia);
  finNota = t + n.ms;
}

// Suena la alarma del tipo elegido (se llama continuamente mientras está en alarma).
void sonarAlarma() {
  unsigned long t = millis();
  switch (tipoAlarma) {
    case SIRENA:   tono(((t / 250) % 2) ? 2200 : 1500); break;
    case PITIDO:   tono(((t / 150) % 4) == 0 ? 2800 : 0); break;
    case MELODIA:
    case PERSONALIZADA: sonarMelodia(); break;
    default:       tono(0); break;              // SOLO_LED
  }
}

void guardarConfig() {
  prefs.putInt("tipo", tipoAlarma);
  prefs.putString("melodia", melodiaPersonalizada);
}

// ---------------- Lógica de estado ----------------
Estado calcularEstado(float v) {
  if (v < ALARMA_MIN || v > ALARMA_MAX) return FUERA;
  if (v < ALARMA_MIN + MARGEN || v > ALARMA_MAX - MARGEN) return CERCA;
  return NORMAL;
}

// Actualiza LED y buzzer según el estado (se llama en cada vuelta del loop).
void actualizarSalidas() {
  unsigned long t = millis();
  bool sinDatos = !conectado || (t - ultimoDato > 5000);
  Estado nuevo = sinDatos ? SIN_CONEXION : calcularEstado(voltaje);

  if (nuevo != estado) {
    if (nuevo != FUERA) silenciado = false;   // al volver al rango se reactiva la alarma
    if (nuevo == FUERA) {
      Serial.printf("¡ALARMA! %.1f V fuera de %.0f–%.0f V (%s)\n", voltaje, ALARMA_MIN, ALARMA_MAX, NOMBRES_ALARMA[tipoAlarma]);
      notaActual = 0; finNota = 0;            // la melodía empieza desde el principio
    }
    estado = nuevo;
  }

  // "Probar alarma" desde la app: suena unos segundos sin importar el voltaje.
  if (t < pruebaHasta) {
    color(((t / 250) % 2) ? 255 : 120, 0, 0);
    sonarAlarma();
    return;
  }

  switch (estado) {
    case SIN_CONEXION:                                   // azul parpadeando, sin sonido
      if ((t / 500) % 2) color(0, 0, 255); else color(0, 0, 0);
      tono(0);
      break;
    case NORMAL:  color(0, 255, 0);   tono(0); break;    // verde
    case CERCA:   color(255, 140, 0); tono(0); break;    // amarillo
    case FUERA:                                          // rojo + alarma elegida
      color(((t / 250) % 2) ? 255 : 120, 0, 0);
      if (silenciado) tono(0); else sonarAlarma();
      break;
  }
}

// Mensajes de configuración que llegan de la app (reenviados por el sensor):
//   {"cmd":"alarma","tipo":3,"melodia":"nombre:d=4,o=5,b=120:..."}
//   {"cmd":"probar"}
void procesarComando(const String& msg) {
  if (msg.indexOf("\"cmd\":\"probar\"") >= 0) {
    prepararMelodia();
    pruebaHasta = millis() + 6000;
    Serial.printf("Probando alarma: %s\n", NOMBRES_ALARMA[tipoAlarma]);
    return;
  }
  if (msg.indexOf("\"cmd\":\"alarma\"") < 0) return;
  int i = msg.indexOf("\"tipo\":");
  if (i >= 0) {
    int t = msg.substring(i + 7).toInt();
    if (t >= SIRENA && t <= SOLO_LED) tipoAlarma = t;
  }
  i = msg.indexOf("\"melodia\":\"");
  if (i >= 0) {
    // Lee la cadena JSON respetando los escapes (\n, \", \\, \/).
    String m = "";
    for (int k = i + 11; k < (int)msg.length(); k++) {
      char c = msg[k];
      if (c == '"') break;
      if (c == '\\' && k + 1 < (int)msg.length()) {
        char e = msg[++k];
        if (e == 'n') m += '\n';
        else if (e == 't' || e == 'r') m += ' ';
        else if (e == 'u') k += 4;               // carácter raro: se ignora
        else m += e;                             // \" \\ \/
      } else {
        m += c;
      }
    }
    melodiaPersonalizada = m;
  }
  guardarConfig();
  prepararMelodia();
  Serial.printf("Alarma configurada: %s (%u notas)\n", NOMBRES_ALARMA[tipoAlarma], (unsigned)melodia.size());
}

// ---------------- Conexión con el ESP32 sensor ----------------
void alEvento(WStype_t tipo, uint8_t* datos, size_t largo) {
  if (tipo == WStype_CONNECTED) {
    conectado = true;
    Serial.printf("Conectado al ESP32 sensor %s\n", ipSensor.c_str());
  } else if (tipo == WStype_DISCONNECTED) {
    if (conectado) Serial.println("Desconectado del ESP32 sensor");
    conectado = false;
  } else if (tipo == WStype_TEXT) {
    String msg((char*)datos, largo);
    if (msg.indexOf("\"cmd\"") >= 0) { procesarComando(msg); return; }
    // Busca "vrms": en el JSON (no hace falta una librería de JSON para esto).
    int i = msg.indexOf("\"vrms\":");
    if (i >= 0) {
      voltaje = msg.substring(i + 7).toFloat();
      ultimoDato = millis();
    }
  }
}

void buscarSensor() {
  ultimaBusqueda = millis();
  String ip = ipSensor.length() ? ipSensor : String(IP_SENSOR);
  uint16_t puerto = PUERTO_SENSOR;
  if (MDNS.queryService("voltaje", "tcp") > 0) {
#if ESP_ARDUINO_VERSION_MAJOR >= 3
    ip = MDNS.address(0).toString();
#else
    ip = MDNS.IP(0).toString();
#endif
    puerto = MDNS.port(0);
  }
  if (ip == ipSensor) return;              // misma IP: el cliente sigue reintentando solo
  ipSensor = ip;
  ws.disconnect();
  ws.begin(ip.c_str(), puerto, "/");
  Serial.printf("Intentando ESP32 sensor en %s:%u\n", ip.c_str(), puerto);
}

void setup() {
  Serial.begin(115200);
  pinMode(PIN_BOTON, INPUT_PULLUP);

  // Configuración de la alarma guardada (sobrevive a apagones).
  prefs.begin("indicador", false);
  tipoAlarma = prefs.getInt("tipo", SIRENA);
  melodiaPersonalizada = prefs.getString("melodia", "");
  prepararMelodia();
  Serial.printf("Alarma: %s\n", NOMBRES_ALARMA[tipoAlarma]);

#if ESP_ARDUINO_VERSION_MAJOR >= 3
  ledcAttach(PIN_R, 5000, 8);
  ledcAttach(PIN_G, 5000, 8);
  ledcAttach(PIN_B, 5000, 8);
  ledcAttach(PIN_BUZZER, 2000, 8);
#else
  ledcSetup(0, 5000, 8); ledcAttachPin(PIN_R, 0);
  ledcSetup(1, 5000, 8); ledcAttachPin(PIN_G, 1);
  ledcSetup(2, 5000, 8); ledcAttachPin(PIN_B, 2);
  ledcSetup(3, 2000, 8); ledcAttachPin(PIN_BUZZER, 3);
#endif

  // Prueba al encender: rojo, verde, azul y un pitido corto.
  color(255, 0, 0); delay(250);
  color(0, 255, 0); delay(250);
  color(0, 0, 255); tono(2000); delay(150); tono(0); delay(100);
  color(0, 0, 0);

  WiFi.mode(WIFI_STA);
  WiFi.setHostname("esp32-indicador");
  for (const Red& r : REDES) wifiMulti.addAP(r.ssid, r.clave);
  Serial.print("Conectando a WiFi");
  while (wifiMulti.run(500) != WL_CONNECTED) { actualizarSalidas(); Serial.print("."); }
  Serial.printf("\nWiFi OK en \"%s\", IP del indicador: %s\n", WiFi.SSID().c_str(), WiFi.localIP().toString().c_str());

  MDNS.begin("esp32-indicador");   // no anuncia "_voltaje._tcp": las apps no lo confunden con el sensor
  ws.onEvent(alEvento);
  ws.setReconnectInterval(3000);
  ws.enableHeartbeat(15000, 3000, 2);
  buscarSensor();
}

void loop() {
  ws.loop();
  if (WiFi.status() != WL_CONNECTED) wifiMulti.run(200);
  if (!conectado && millis() - ultimaBusqueda > 20000) buscarSensor();

  // Botón BOOT: silenciar la alarma actual.
  if (digitalRead(PIN_BOTON) == LOW && estado == FUERA && !silenciado) {
    silenciado = true;
    Serial.println("Alarma silenciada (se reactiva al volver al rango)");
  }

  actualizarSalidas();

  static unsigned long ultimoLog = 0;
  if (millis() - ultimoLog > 1000) {
    ultimoLog = millis();
    const char* nombres[] = { "SIN CONEXION", "NORMAL (verde)", "CERCA (amarillo)", "FUERA (rojo + buzzer)" };
    Serial.printf("%.1f V  -> %s%s  alarma:%s\n", voltaje, nombres[estado], silenciado ? " [silenciado]" : "",
                  NOMBRES_ALARMA[tipoAlarma]);
  }
}
