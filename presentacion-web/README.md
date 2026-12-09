# Página web de presentación

`index.html` es una página interactiva para **presentar el proyecto** (no es la página que sirve el ESP32;
esa está en `esp32/potenciometro_ws/pagina_web.h`).

## Cómo abrirla
* Doble clic en `index.html`: se abre en el navegador, sin instalar nada.
* Funciona sin el ESP32: todo lo que muestra es una **simulación** con la misma lógica del firmware.
* Necesita internet solo para cargar las tipografías (sin internet usa las del sistema).

## Qué contiene
| Sección | Qué se puede hacer |
|---|---|
| Simulador | Girar un potenciómetro virtual y ver el voltaje, la traza tipo osciloscopio, el LED, el color del indicador y el mensaje JSON. Apagar el filtro para ver el ruido y los falsos contactos |
| Arquitectura | Tocar cada pieza del sistema para ver qué hace y en qué archivos está |
| Recorrido | Los 5 pasos de una lectura, del pin a la pantalla |
| Versiones | Comparar la versión 1 (por IP) con la versión 2 (por la red) |
| App | Las 3 pestañas de la app en un teléfono dibujado |
| Alarma | Escuchar los tipos de alarma y una melodía escrita en solfeo |
| Resultados | Cifras y pruebas realizadas |
| Conceptos | 34 términos técnicos explicados, con buscador y filtros |
| Preguntas frecuentes | 26 preguntas con buscador |
| Material | Enlaces al repositorio, el APK y la documentación |

Un solo archivo: HTML, CSS y JavaScript sin librerías.
