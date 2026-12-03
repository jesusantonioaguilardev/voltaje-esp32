/*
 * ESP32 + ZMPT101B -> app "Voltaje ESP32" por WebSocket (el ESP32 es el CLIENTE).
 *
 * Librería necesaria (Gestor de librerías de Arduino IDE):
 *   "WebSockets" de Markus Sattler (Links2004)
 * Placa: ESP32-WROOM-32 -> en Arduino IDE elige "ESP32 Dev Module" (core de Espressif 2.x, 3.x o 4.x).
 * Usa un pin del ADC1 (GPIO32–39). Los del ADC2 (GPIO0, 2, 4, 12–15, 25–27) NO leen mientras el WiFi está activo.
 *
 * Conexión del ZMPT101B:
 *   VCC -> 3V3   (si tu módulo pide 5 V, aliméntalo a 5 V pero revisa que OUT nunca pase de 3.3 V)
 *   GND -> GND
 *   OUT -> GPIO34 (entrada analógica, solo lectura)
 *
 * MODO POTENCIÓMETRO (para probar sin el ZMPT101B, MODO_POTENCIOMETRO = true):
 *   Extremo 1 del potenciómetro -> 3V3
 *   Extremo 2 del potenciómetro -> GND
 *   Pata central (cursor)       -> GPIO34
 *   Se envía el voltaje DC del cursor (0–3.3 V) multiplicado por ESCALA_POT.
 *
 * Cómo encuentra al teléfono:
 *   1) Busca por mDNS el servicio "_voltaje._tcp" que anuncia la app (no necesitas IP fija).
 *   2) Si no lo encuentra, usa IP_TELEFONO.
 */
#include <WiFi.h>
#include <ESPmDNS.h>
#include <esp_arduino_version.h>
#include <WebSocketsClient.h>

// ----------------------------- CONFIGURACIÓN -----------------------------
const char* WIFI_SSID = "tecnm_hillo";        // la red donde está el teléfono
const char* WIFI_PASS = "";                   // vacío si la red es abierta

const char* IP_TELEFONO = "192.168.5.135";    // respaldo: la IP que muestra la app
const uint16_t PUERTO   = 8080;               // el puerto de la app (Ajustes)
const char* ID_DISPOSITIVO = "esp32-1";       // nombre en la app y en MySQL

// true  = prueba con potenciómetro (voltaje DC en GPIO34)
// false = sensor ZMPT101B (voltaje AC de la red)
const bool  MODO_POTENCIOMETRO = true;
// Escala del potenciómetro: 1.0 envía los volts reales del pin (0–3.30 V).
// Con 60.0, el giro completo (3.3 V) = ~198 V: sirve para probar la app con valores
// "de red" y ver la alarma (rango 110–135 V ≈ 1.8–2.25 V en el pin).
const float ESCALA_POT = 60.0;

const int   PIN_ZMPT       = 34;              // GPIO del OUT del ZMPT101B o del cursor del potenciómetro
const float FREC_RED       = 60.0;            // 60 Hz en México
const int   CICLOS_MEDIR   = 10;              // ciclos de red por medición (~167 ms)
const float RUIDO_MV       = 8.0;             // por debajo de esto se reporta 0 V (sin señal)

// Factor de calibración: Vrms_red = Vrms_en_el_pin(V) * CAL_ZMPT.
// Pasos: mide la red con un multímetro (p. ej. 127 V), mira el valor que muestra la app
// y ajusta: CAL_ZMPT_nuevo = CAL_ZMPT * V_multímetro / V_app.
// (También puedes dejar esto fijo y usar el "Factor de calibración" de la app.)
float CAL_ZMPT = 230.0;

const unsigned long INTERVALO_MS = 1000;      // una lectura por segundo
// -------------------------------------------------------------------------

WebSocketsClient ws;
bool conectado = false;
unsigned long ultimoEnvio = 0;
float ultimaFrecuencia = -1;

/*
 * Lee la onda durante CICLOS_MEDIR ciclos, quita el offset (el ZMPT101B
 * entrega la senoidal montada en ~VCC/2) y calcula el valor RMS verdadero.
 * También estima la frecuencia contando cruces por cero con histéresis.
 */
float leerVrms() {
  const unsigned long duracionUs = (unsigned long)(1e6 * CICLOS_MEDIR / FREC_RED);

  // 1) Offset (nivel de DC) promediando la ventana completa.
  double suma = 0; long n = 0;
  unsigned long t0 = micros();
  while (micros() - t0 < duracionUs) { suma += analogReadMilliVolts(PIN_ZMPT); n++; }
  if (n == 0) return 0;
  const double offset = suma / n;

  // 2) RMS de la señal sin offset + cruces por cero para la frecuencia.
  double sumaCuad = 0; n = 0;
  int cruces = 0; bool arriba = false; bool iniciado = false;
  unsigned long tPrimerCruce = 0, tUltimoCruce = 0;
  const double histeresis = 20.0; // mV
  t0 = micros();
  while (micros() - t0 < duracionUs) {
    const double x = analogReadMilliVolts(PIN_ZMPT) - offset;
    sumaCuad += x * x; n++;
    if (!iniciado) { arriba = x > 0; iniciado = true; }
    if (!arriba && x > histeresis) {           // cruce ascendente
      arriba = true;
      unsigned long t = micros();
      if (cruces == 0) tPrimerCruce = t;
      tUltimoCruce = t; cruces++;
    } else if (arriba && x < -histeresis) {
      arriba = false;
    }
  }
  const double vrmsPinMv = sqrt(sumaCuad / n);

  if (cruces >= 3 && tUltimoCruce > tPrimerCruce) {
    ultimaFrecuencia = (cruces - 1) * 1e6 / (double)(tUltimoCruce - tPrimerCruce);
  } else {
    ultimaFrecuencia = -1;
  }

  if (vrmsPinMv < RUIDO_MV) { ultimaFrecuencia = -1; return 0; }
  return (vrmsPinMv / 1000.0) * CAL_ZMPT;
}

/*
 * Modo potenciómetro: promedia 64 lecturas del voltaje DC del cursor (en mV)
 * para quitar ruido y lo devuelve en volts multiplicado por ESCALA_POT.
 */
float leerPotenciometro() {
  uint32_t suma = 0;
  for (int i = 0; i < 64; i++) suma += analogReadMilliVolts(PIN_ZMPT);
  const float voltsPin = (suma / 64.0f) / 1000.0f;
  ultimaFrecuencia = -1;  // DC: no hay frecuencia
  return voltsPin * ESCALA_POT;
}

void alEvento(WStype_t tipo, uint8_t* datos, size_t largo) {
  switch (tipo) {
    case WStype_CONNECTED:    conectado = true;  Serial.println("Conectado a la app"); break;
    case WStype_DISCONNECTED: conectado = false; Serial.println("Desconectado de la app"); break;
    case WStype_TEXT:         Serial.printf("App: %.*s\n", (int)largo, (char*)datos); break;
    default: break;
  }
}

/** Busca la app por mDNS; si no aparece, regresa la IP de respaldo. */
String buscarTelefono(uint16_t& puerto) {
  puerto = PUERTO;
  if (!MDNS.begin(ID_DISPOSITIVO)) return String(IP_TELEFONO);
  int encontrados = MDNS.queryService("voltaje", "tcp");
  if (encontrados > 0) {
    puerto = MDNS.port(0);
#if ESP_ARDUINO_VERSION_MAJOR >= 3
    String ip = MDNS.address(0).toString();
#else
    String ip = MDNS.IP(0).toString();
#endif
    Serial.printf("App encontrada por mDNS: %s:%u\n", ip.c_str(), puerto);
    return ip;
  }
  Serial.println("mDNS no encontró la app; uso la IP de respaldo");
  return String(IP_TELEFONO);
}

void setup() {
  Serial.begin(115200);
  analogReadResolution(12);
  analogSetPinAttenuation(PIN_ZMPT, ADC_11db);  // rango 0–3.3 V

  WiFi.mode(WIFI_STA);
  WiFi.setSleep(false);
  WiFi.begin(WIFI_SSID, WIFI_PASS);
  Serial.print("Conectando a WiFi");
  while (WiFi.status() != WL_CONNECTED) { delay(300); Serial.print("."); }
  Serial.printf("\nWiFi OK, IP del ESP32: %s\n", WiFi.localIP().toString().c_str());

  uint16_t puerto;
  String ip = buscarTelefono(puerto);
  ws.begin(ip.c_str(), puerto, "/");
  ws.onEvent(alEvento);
  ws.setReconnectInterval(3000);       // reintenta si la app se cierra
  ws.enableHeartbeat(15000, 3000, 2);  // detecta conexiones caídas
}

void loop() {
  ws.loop();
  if (WiFi.status() != WL_CONNECTED) { WiFi.reconnect(); delay(500); return; }
  if (!conectado || millis() - ultimoEnvio < INTERVALO_MS) return;
  ultimoEnvio = millis();

  float vrms = MODO_POTENCIOMETRO ? leerPotenciometro() : leerVrms();
  ws.loop();  // atender la red después de muestrear

  // Formato que entiende la app: {"id":"esp32-1","vrms":127.30,"freq":60.00}
  char msg[96];
  if (ultimaFrecuencia > 0) {
    snprintf(msg, sizeof(msg), "{\"id\":\"%s\",\"vrms\":%.2f,\"freq\":%.2f}", ID_DISPOSITIVO, vrms, ultimaFrecuencia);
  } else {
    snprintf(msg, sizeof(msg), "{\"id\":\"%s\",\"vrms\":%.2f}", ID_DISPOSITIVO, vrms);
  }
  ws.sendTXT(msg);
  Serial.println(msg);
}
