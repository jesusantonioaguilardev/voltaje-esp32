/*
 * ESP32 + potenciómetro = SERVIDOR de lecturas para la app "Voltaje ESP32".
 *
 * Cualquier teléfono con la app, en la misma red WiFi, se conecta directo al ESP32:
 *   - La app lo encuentra sola (mDNS, servicio "_voltaje._tcp"), o
 *   - se escribe su IP en la app: Ajustes -> ESP32 -> IP (la imprime el Monitor Serie).
 * El ESP32 manda cada lectura a TODAS las apps conectadas (hasta 5 a la vez).
 *
 * Página web: cualquiera en la misma red abre http://IP_DEL_ESP32/ (o http://esp32-pot.local/)
 * en el navegador y ve las lecturas en vivo, sin instalar nada (archivo pagina_web.h).
 * http://IP_DEL_ESP32/api devuelve la lectura actual en JSON.
 *
 * Librería: "WebSockets" de Markus Sattler (Links2004)
 * Placa:    "ESP32 Dev Module"
 *
 * Potenciómetro:  Extremo 1 -> 3V3   |  Centro -> GPIO34  |  Extremo 2 -> GND
 * LED:            GPIO2 (LED azul de la placa) o externo: GPIO2 -> 220 Ω -> LED(+), LED(−) -> GND
 */
#include <WiFi.h>
#include <WiFiMulti.h>
#include <ESPmDNS.h>
#include <esp_arduino_version.h>
#include <WebSocketsServer.h>
#include <WebServer.h>
#include "pagina_web.h"

// ------------------------- CONFIGURACIÓN -------------------------
// Redes WiFi conocidas: se conecta a la que esté disponible (la de mejor señal).
struct Red { const char* ssid; const char* clave; };
const Red REDES[] = {
  { "tecnm_hillo",   "" },                       // escuela (abierta)
  { "INFINITUM1896", "ESCRIBE_AQUI_LA_CLAVE" },  // casa: escribe tu contraseña del WiFi
};

const char* NOMBRE    = "esp32-pot";   // nombre en la app, en MySQL y en la red (esp32-pot.local)
const uint16_t PUERTO = 8080;          // puerto del servidor WebSocket

const int   PIN_POT    = 34;           // pata central del potenciómetro
const int   PIN_LED    = 2;            // LED (PWM): brillo proporcional al potenciómetro
const float ESCALA_POT = 60.0;         // 3.3 V x 60 = ~198 V (1.0 = volts reales)
const unsigned long INTERVALO_MS = 1000;  // una lectura por segundo
// -----------------------------------------------------------------

WiFiMulti wifiMulti;
WebSocketsServer servidor(PUERTO);
WebServer web(80);                      // página web para navegadores
unsigned long ultimoEnvio = 0;

// ---------------- Lectura filtrada del potenciómetro ----------------
// 9 muestras sin la mayor ni la menor, anti-picos y suavizado exponencial (EMA).
float mvFiltrado = 0;
int   crudoUltimo = 0;

void muestrearPot() {
  static unsigned long ultimo = 0;
  static bool primera = true;
  static int sostenido = 0;
  if (millis() - ultimo < 20) return;          // 50 veces por segundo
  ultimo = millis();

  int m[9];
  for (int i = 0; i < 9; i++) m[i] = analogReadMilliVolts(PIN_POT);
  int mn = m[0], mx = m[0], suma = 0;
  for (int i = 0; i < 9; i++) { suma += m[i]; if (m[i] < mn) mn = m[i]; if (m[i] > mx) mx = m[i]; }
  float mv = (suma - mn - mx) / 7.0f;
  crudoUltimo = analogRead(PIN_POT);

  if (primera) { mvFiltrado = mv; primera = false; return; }
  // Un cambio brusco (> 800 mV) solo se acepta si dura ~200 ms (10 muestras):
  // así un falso contacto no hace saltar el valor de 0 a 100.
  if (fabsf(mv - mvFiltrado) > 800.0f) {
    if (++sostenido < 10) return;
  }
  sostenido = 0;
  mvFiltrado += 0.2f * (mv - mvFiltrado);
}

// Posición 0.0–1.0 (se ignoran ~150 mV en cada extremo, donde el ADC mide mal).
float posicionPot() {
  float p = (mvFiltrado - 150.0f) / (3150.0f - 150.0f);
  return p < 0 ? 0 : (p > 1 ? 1 : p);
}

float leerPotenciometro() { return posicionPot() * 3.3f * ESCALA_POT; }

// Brillo con corrección gamma 2.2 para que el cambio se vea parejo.
void actualizarLed() {
  int brillo = (int)(powf(posicionPot(), 2.2f) * 255.0f + 0.5f);
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  ledcWrite(PIN_LED, brillo);
#else
  ledcWrite(0, brillo);
#endif
}

// Mensaje JSON que entiende la app.
String mensaje() {
  char msg[128];
  snprintf(msg, sizeof(msg), "{\"id\":\"%s\",\"vrms\":%.2f,\"pos\":%d,\"apps\":%u}",
           NOMBRE, leerPotenciometro(), (int)(posicionPot() * 100 + 0.5f), servidor.connectedClients());
  return String(msg);
}

// Última configuración de alarma recibida de una app; se manda a cada cliente nuevo
// para que un indicador que se conecte después la reciba.
String ultimaConfigAlarma = "";

// Eventos del servidor: quién se conecta, se desconecta y los comandos de las apps.
void alEvento(uint8_t num, WStype_t tipo, uint8_t* datos, size_t largo) {
  if (tipo == WStype_CONNECTED) {
    Serial.printf("App #%u conectada desde %s (total: %u)\n", num,
                  servidor.remoteIP(num).toString().c_str(), servidor.connectedClients());
    String m = mensaje();
    servidor.sendTXT(num, m);                   // lectura inmediata al conectarse
    if (ultimaConfigAlarma.length()) servidor.sendTXT(num, ultimaConfigAlarma);
  } else if (tipo == WStype_DISCONNECTED) {
    Serial.printf("App #%u desconectada (total: %u)\n", num, servidor.connectedClients());
  } else if (tipo == WStype_TEXT) {
    // Comandos de la app para el indicador ({"cmd":"alarma",...} o {"cmd":"probar"}):
    // el sensor solo los reenvía a todos los clientes conectados.
    String msg((char*)datos, largo);
    if (msg.indexOf("\"cmd\"") < 0) return;
    if (msg.indexOf("\"cmd\":\"alarma\"") >= 0) ultimaConfigAlarma = msg;
    servidor.broadcastTXT(msg);
    Serial.printf("Comando de la app #%u reenviado: %s\n", num, msg.substring(0, 60).c_str());
  }
}

void setup() {
  Serial.begin(115200);
  analogReadResolution(12);
  analogSetPinAttenuation(PIN_POT, ADC_11db);  // rango 0–3.3 V
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  ledcAttach(PIN_LED, 5000, 8);
#else
  ledcSetup(0, 5000, 8);
  ledcAttachPin(PIN_LED, 0);
#endif

  WiFi.mode(WIFI_STA);
  WiFi.setHostname(NOMBRE);
  for (const Red& r : REDES) wifiMulti.addAP(r.ssid, r.clave);
  Serial.print("Conectando a WiFi");
  while (wifiMulti.run(500) != WL_CONNECTED) {   // el LED funciona mientras conecta
    for (int i = 0; i < 15; i++) { muestrearPot(); actualizarLed(); delay(20); }
    Serial.print(".");
  }

  servidor.begin();
  servidor.onEvent(alEvento);
  servidor.enableHeartbeat(15000, 3000, 2);     // cierra conexiones muertas

  // Anuncio en la red: las apps buscan "_voltaje._tcp".
  MDNS.begin(NOMBRE);
  MDNS.addService("voltaje", "tcp", PUERTO);
  MDNS.addServiceTxt("voltaje", "tcp", "id", NOMBRE);

  // Página web (puerto 80) y API JSON.
  web.on("/", []() { web.send_P(200, "text/html; charset=utf-8", PAGINA_WEB); });
  web.on("/api", []() {
    web.sendHeader("Access-Control-Allow-Origin", "*");
    web.send(200, "application/json", mensaje());
  });
  // Respaldo por HTTP para navegadores o redes que no dejan abrir el WebSocket del puerto 8080:
  //   GET  /api/alarma  -> última configuración de alarma conocida
  //   POST /api/alarma  -> {"cmd":"alarma","tipo":N,"melodia":"..."}  (se reenvía al indicador)
  //   POST /api/probar  -> hace sonar la alarma del indicador
  web.on("/api/alarma", HTTP_GET, []() {
    web.send(200, "application/json", ultimaConfigAlarma.length() ? ultimaConfigAlarma : String("{\"cmd\":\"alarma\",\"tipo\":0,\"melodia\":\"\"}"));
  });
  web.on("/api/alarma", HTTP_POST, []() {
    String cuerpo = web.arg("plain");
    if (cuerpo.indexOf("\"cmd\":\"alarma\"") < 0 || cuerpo.length() > 2000) { web.send(400, "text/plain", "formato"); return; }
    ultimaConfigAlarma = cuerpo;
    servidor.broadcastTXT(cuerpo);
    web.send(200, "application/json", "{\"ok\":true}");
  });
  web.on("/api/probar", HTTP_POST, []() {
    String cmd = "{\"cmd\":\"probar\"}";
    servidor.broadcastTXT(cmd);
    web.send(200, "application/json", "{\"ok\":true}");
  });
  web.onNotFound([]() { web.sendHeader("Location", "/"); web.send(302, "text/plain", ""); });
  web.begin();
  MDNS.addService("http", "tcp", 80);

  Serial.printf("\nWiFi OK en \"%s\"\n", WiFi.SSID().c_str());
  Serial.printf("Servidor listo: ws://%s:%u/  (o %s.local)\n",
                WiFi.localIP().toString().c_str(), PUERTO, NOMBRE);
  Serial.printf("Página web:     http://%s/  (o http://%s.local/)\n",
                WiFi.localIP().toString().c_str(), NOMBRE);
}

void loop() {
  muestrearPot();
  actualizarLed();
  servidor.loop();
  web.handleClient();

  // Si se cae el WiFi, reconecta (y vuelve a mostrar la IP).
  static bool teniaWifi = true;
  bool hayWifi = WiFi.status() == WL_CONNECTED;
  if (!hayWifi) wifiMulti.run(200);
  if (hayWifi && !teniaWifi) {
    Serial.printf("WiFi de nuevo en \"%s\": ws://%s:%u/\n", WiFi.SSID().c_str(),
                  WiFi.localIP().toString().c_str(), PUERTO);
  }
  teniaWifi = hayWifi;

  if (millis() - ultimoEnvio < INTERVALO_MS) return;
  ultimoEnvio = millis();

  String m = mensaje();
  servidor.broadcastTXT(m);                     // a todas las apps conectadas
  Serial.printf("%s  pot:%3d%% crudo:%4d  apps:%u  ip:%s\n", m.c_str(),
                (int)(posicionPot() * 100 + 0.5f), crudoUltimo, servidor.connectedClients(),
                WiFi.localIP().toString().c_str());
}
