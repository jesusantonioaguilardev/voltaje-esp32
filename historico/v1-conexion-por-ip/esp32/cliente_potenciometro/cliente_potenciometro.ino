/*
 * ESP32 + potenciómetro -> app "Voltaje ESP32" por WebSocket,
 * enviando cada lectura a DOS destinos a la vez:
 *   1) El teléfono (lo busca por mDNS "_voltaje._tcp"; respaldo: IP_TELEFONO)
 *   2) El emulador Android de la PC, a través del puente PC:8081 -> emulador:8080
 *
 * Librería: "WebSockets" de Markus Sattler (Links2004)
 * Placa:    "ESP32 Dev Module"
 *
 * Conexión del potenciómetro:
 *   Extremo 1 -> 3V3
 *   Extremo 2 -> GND
 *   Centro    -> GPIO34
 *
 * LED (su brillo sigue al potenciómetro, como un dimmer):
 *   GPIO2 ya tiene el LED azul de la placa (DevKit). Para un LED externo:
 *   GPIO2 -> resistencia 220 Ω -> pata larga (+) del LED; pata corta (−) -> GND
 */
#include <WiFi.h>
#include <WiFiMulti.h>
#include <ESPmDNS.h>
#include <esp_arduino_version.h>
#include <WebSocketsClient.h>

// ------------------------- CONFIGURACIÓN -------------------------
// Redes WiFi conocidas: se conecta a la que esté disponible (la de mejor señal).
// El teléfono y la PC deben estar en la MISMA red que el ESP32.
struct Red { const char* ssid; const char* clave; };
const Red REDES[] = {
  { "tecnm_hillo",   "" },                       // escuela (abierta)
  { "INFINITUM1896", "ESCRIBE_AQUI_LA_CLAVE" },  // casa: escribe tu contraseña del WiFi
};

// Destino 1: teléfono
const char* IP_TELEFONO = "192.168.1.90";   // respaldo si mDNS no encuentra la app
const uint16_t PUERTO_TELEFONO = 8080;

// Destino 2: emulador en la PC (puente netsh portproxy)
const char* NOMBRE_PC   = "laptop-mc607fta"; // se busca como laptop-mc607fta.local
const char* IP_PC       = "192.168.1.143";   // respaldo si no se resuelve el nombre
const uint16_t PUERTO_PC = 8081;

const int   PIN_POT    = 34;                 // pata central del potenciómetro
const int   PIN_LED    = 2;                  // LED (PWM): brillo proporcional al potenciómetro
const float ESCALA_POT = 60.0;               // 3.3 V x 60 = ~198 V (1.0 = volts reales)
const unsigned long INTERVALO_MS = 1000;     // una lectura por segundo
// -----------------------------------------------------------------

// Un destino = un cliente WebSocket con su estado.
struct Destino {
  const char* nombre;
  WebSocketsClient ws;
  bool conectado = false;
  String ip = "";
  unsigned long ultimaBusqueda = 0;
};

WiFiMulti wifiMulti;
Destino telefono;
Destino emulador;
unsigned long ultimoEnvio = 0;

// ---------------- Lectura filtrada del potenciómetro ----------------
// El ADC del ESP32 es ruidoso y poco lineal en los extremos. Por eso:
//  1) se toman 9 muestras, se descartan la mayor y la menor y se promedia el resto;
//  2) se suaviza con un filtro exponencial (EMA) para que el valor no "brinque".
// El resultado (mvFiltrado, en milivolts 0–3300) lo usan el LED y el envío a la app.
float mvFiltrado = 0;
int   crudoUltimo = 0;

void muestrearPot() {
  static unsigned long ultimo = 0;
  static bool primera = true;
  if (millis() - ultimo < 20) return;          // 50 veces por segundo
  ultimo = millis();

  int m[9];
  for (int i = 0; i < 9; i++) m[i] = analogReadMilliVolts(PIN_POT);
  int mn = m[0], mx = m[0], suma = 0;
  for (int i = 0; i < 9; i++) { suma += m[i]; if (m[i] < mn) mn = m[i]; if (m[i] > mx) mx = m[i]; }
  float mv = (suma - mn - mx) / 7.0f;
  crudoUltimo = analogRead(PIN_POT);

  if (primera) { mvFiltrado = mv; primera = false; return; }

  // Anti-picos: un cambio brusco (> 800 mV, ~25 % del recorrido) solo se acepta si
  // se mantiene 10 muestras seguidas (~200 ms). Así un falso contacto que dura
  // unos milisegundos ya no hace saltar el valor de 0 a 100, pero si de verdad
  // giras el potenciómetro rápido, el cambio entra con apenas 0.2 s de retraso.
  static int sostenido = 0;
  if (fabsf(mv - mvFiltrado) > 800.0f) {
    if (++sostenido < 10) return;               // todavía parece un pico: se ignora
  }
  sostenido = 0;
  mvFiltrado += 0.2f * (mv - mvFiltrado);       // EMA: 20 % del nuevo valor
}

// Posición del potenciómetro de 0.0 a 1.0. Se ignoran los ~150 mV de cada
// extremo, donde el ADC del ESP32 no distingue bien, para que 0 % y 100 % se alcancen.
float posicionPot() {
  float p = (mvFiltrado - 150.0f) / (3150.0f - 150.0f);
  if (p < 0) p = 0;
  if (p > 1) p = 1;
  return p;
}

// Voltaje que se envía a la app: posición x 3.3 V x ESCALA_POT.
float leerPotenciometro() {
  return posicionPot() * 3.3f * ESCALA_POT;
}

// Brillo del LED con corrección gamma (2.2): el ojo percibe el cambio de forma
// pareja en todo el recorrido, en vez de verse "casi apagado" y luego "todo encendido".
void actualizarLed() {
  int brillo = (int)(powf(posicionPot(), 2.2f) * 255.0f + 0.5f);
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  ledcWrite(PIN_LED, brillo);
#else
  ledcWrite(0, brillo);
#endif
}

void manejarEvento(Destino& d, WStype_t tipo, uint8_t* datos, size_t largo) {
  if (tipo == WStype_CONNECTED)    { d.conectado = true;  Serial.printf("[%s] conectado\n", d.nombre); }
  if (tipo == WStype_DISCONNECTED) { if (d.conectado) Serial.printf("[%s] desconectado\n", d.nombre); d.conectado = false; }
  if (tipo == WStype_TEXT)         { Serial.printf("[%s] %.*s\n", d.nombre, (int)largo, (char*)datos); }
}

// Abre (o reabre) el WebSocket solo si la IP cambió.
void apuntar(Destino& d, const String& ip, uint16_t puerto) {
  d.ultimaBusqueda = millis();
  if (ip == d.ip) return;
  d.ip = ip;
  d.ws.disconnect();
  d.ws.begin(ip.c_str(), puerto, "/");
  Serial.printf("[%s] intentando %s:%u\n", d.nombre, ip.c_str(), puerto);
}

// Teléfono: busca el servicio de la app por mDNS.
void buscarTelefono() {
  // Si mDNS no responde, se sigue intentando con la última IP que funcionó
  // (no con IP_TELEFONO, que puede ser vieja). IP_TELEFONO solo se usa al arrancar.
  String ip = telefono.ip.length() ? telefono.ip : String(IP_TELEFONO);
  uint16_t puerto = PUERTO_TELEFONO;
  if (MDNS.queryService("voltaje", "tcp") > 0) {
#if ESP_ARDUINO_VERSION_MAJOR >= 3
    ip = MDNS.address(0).toString();
#else
    ip = MDNS.IP(0).toString();
#endif
    puerto = MDNS.port(0);
  }
  apuntar(telefono, ip, puerto);
}

// Emulador: resuelve el nombre de la PC (por si su IP cambió).
void buscarPC() {
  String ip = IP_PC;
  IPAddress encontrada = MDNS.queryHost(NOMBRE_PC, 1000);
  if (encontrada != IPAddress(0, 0, 0, 0)) ip = encontrada.toString();
  apuntar(emulador, ip, PUERTO_PC);
}

void setup() {
  Serial.begin(115200);
  analogReadResolution(12);
  analogSetPinAttenuation(PIN_POT, ADC_11db);  // rango 0–3.3 V

  // PWM del LED: 5 kHz, 8 bits (0–255)
#if ESP_ARDUINO_VERSION_MAJOR >= 3
  ledcAttach(PIN_LED, 5000, 8);
#else
  ledcSetup(0, 5000, 8);
  ledcAttachPin(PIN_LED, 0);
#endif

  WiFi.mode(WIFI_STA);
  for (const Red& r : REDES) wifiMulti.addAP(r.ssid, r.clave);
  Serial.print("Conectando a WiFi");
  while (wifiMulti.run(500) != WL_CONNECTED) {   // el LED funciona mientras conecta
    for (int i = 0; i < 15; i++) { muestrearPot(); actualizarLed(); delay(20); }
    Serial.print(".");
  }
  Serial.printf("\nWiFi OK en \"%s\", IP del ESP32: %s\n", WiFi.SSID().c_str(), WiFi.localIP().toString().c_str());

  MDNS.begin("esp32-pot");

  telefono.nombre = "telefono";
  emulador.nombre = "emulador";
  telefono.ws.onEvent([](WStype_t t, uint8_t* p, size_t l) { manejarEvento(telefono, t, p, l); });
  emulador.ws.onEvent([](WStype_t t, uint8_t* p, size_t l) { manejarEvento(emulador, t, p, l); });
  telefono.ws.setReconnectInterval(3000);
  emulador.ws.setReconnectInterval(3000);

  buscarTelefono();
  buscarPC();
}

void loop() {
  muestrearPot();
  actualizarLed();
  telefono.ws.loop();
  emulador.ws.loop();

  // Si un destino no está conectado, se vuelve a buscar cada 20 s (por si cambió de IP).
  if (!telefono.conectado && millis() - telefono.ultimaBusqueda > 20000) buscarTelefono();
  if (!emulador.conectado && millis() - emulador.ultimaBusqueda > 20000) buscarPC();

  if (millis() - ultimoEnvio < INTERVALO_MS) return;
  ultimoEnvio = millis();

  float voltaje = leerPotenciometro();
  char msg[64];
  snprintf(msg, sizeof(msg), "{\"id\":\"esp32-pot\",\"vrms\":%.2f}", voltaje);
  if (telefono.conectado) telefono.ws.sendTXT(msg);
  if (emulador.conectado) emulador.ws.sendTXT(msg);
  // Diagnóstico: posición %, mV filtrados y lectura cruda (0–4095) del pin.
  Serial.printf("%s  pot:%3d%% %4.0fmV crudo:%4d  -> telefono:%s emulador:%s\n", msg,
                (int)(posicionPot() * 100 + 0.5f), mvFiltrado, crudoUltimo,
                telefono.conectado ? "si" : "no", emulador.conectado ? "si" : "no");
}
