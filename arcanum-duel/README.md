# Arcanum Duel

Juego de peleas 2D de magia y caballeros, con estética de anime. Todo el contenido
(personajes, hechizos, escenarios, música y efectos) es original.

- Motor: **Godot 4.4.1**, GDScript, renderizador `gl_compatibility`.
- Plataformas: PC (Linux/Windows) y Android (APK).
- Objetivo: 60 FPS en PC y en teléfonos de gama baja y media.
- Resolución base: 1280×720, orientación horizontal.

## Estado actual

Primera versión jugable:

- **Personajes:** Ardan Vesk (Caballero de Brasa, magia de fuego) y Seren Moriel
  (Custodia del Prisma, magia de cristal).
- **Escenario:** Plaza Real de Solvarion.
- **Combate:** combos, aéreos, bloqueo, parry/contraataque, agarre, críticos,
  retroceso, aturdimiento, cancelaciones y combos mixtos físico-mágicos.
- **Libro mágico:** cada luchador tiene su grimorio, que se abre al lanzar magia y
  reacciona a los golpes. Ardan tiene un hechizo secreto que se desbloquea al
  conseguir páginas en el modo historia o arcade.
- **Transformaciones:** Forma Ígnea (Ardan) y Forma Prisma (Seren).
- **Modos:** Historia (3 rivales), Arcade (escalera infinita), Combate contra la IA
  (5 niveles), Combate rápido, Entrenamiento, Multijugador en red (sala con código,
  unirse con código, partida rápida, LAN directa, revancha) y 2 jugadores locales.
- **Controles táctiles** en Android, con edición de posición y tamaño de cada botón.

Pendiente de la hoja de ruta: 4 personajes más (hielo, viento, electricidad y
sombra/gravedad o plantas), 5 escenarios más, animaciones de victoria y derrota propias
de cada luchador, y ajuste de equilibrio.

## Requisitos

- Godot **4.4.1** (estable). Descarga: https://godotengine.org/download
- Para PC no hace falta nada más.
- Para Android: JDK 17, Android SDK (plataforma 34, build-tools) y NDK, y las
  plantillas de exportación de Godot 4.4.1 instaladas (`Editor → Gestionar plantillas de exportación`).

## Abrir y ejecutar

1. Abre Godot y pulsa **Importar**. Selecciona la carpeta `arcanum-duel/project.godot`.
2. La primera vez, Godot genera la caché de `.godot/` y los `.import`. Es normal que tarde.
3. Pulsa **Ejecutar** (F5).

## Controles de teclado (PC)

| Acción | Jugador 1 | Jugador 2 |
|---|---|---|
| Mover | A / D | ← / → |
| Agacharse | S | ↓ |
| Saltar | W | ↑ |
| Ataque ligero | J | Keypad 1 |
| Ataque fuerte | K | Keypad 2 |
| Bloquear | L | Keypad 3 |
| Esquivar (dash) | E | Keypad 4 |
| Agarrar | F | Keypad 5 |
| Hechizo 1 / 2 / 3 | U / I / O | Keypad 7 / 8 / 9 |
| Super | Y | Keypad 0 |
| Ultimate | H | Keypad . |
| Transformación | T | Keypad + |

Pausa: **Esc**. Los controles se pueden reasignar en el código (`autoload/game.gd`,
función `_setup_actions`).

## Controles táctiles (Android)

Joystick a la izquierda; botones de ataque, fuerte, magia, bloqueo, salto, esquive,
super y transformación a la derecha. Los tres chips I/II/III eligen el hechizo que
dispara el botón de magia. Desde **Opciones → Editar controles** puedes arrastrar
cada botón, cambiar su tamaño y restablecer la disposición. Se guarda en
`user://settings.cfg`.

## Multijugador

El anfitrión ejecuta la simulación (autoritativo) y el invitado envía sus pulsaciones
y muestra los estados que recibe. Hay tres formas de conectar:

1. **Sala con código (necesita relay):** el anfitrión crea una sala y recibe un código
   de 6 caracteres. El invitado lo escribe en «Unirse con código».
2. **Partida rápida (necesita relay):** dos jugadores que pulsen «Partida rápida» se
   emparejan automáticamente.
3. **LAN directa (sin relay):** el anfitrión crea la sala en el puerto 7777 y el
   invitado escribe `IP:puerto` (por ejemplo `192.168.1.20:7777`).

### Servidor relay

El relay es un script headless que empareja a los jugadores por código. No está
alojado por defecto: tendrás que ejecutarlo tú en un servidor con el puerto abierto.

```bash
godot --headless --path . -s res://server/relay_server.gd -- --port=7777
```

Después, en **Opciones**, indica la dirección del servidor y el puerto. Si no hay
relay configurado, las salas por código y la partida rápida no funcionan y solo queda
la LAN directa.

Limitación conocida: el invitado no predice sus movimientos. Su latencia percibida
es igual al RTT (ping). Un *rollback* o predicción de cliente queda como mejora futura.

## Pruebas

```bash
# Simulación: partidas IA, determinismo, completitud de movimientos y salto
godot --headless --path . -s res://tests/sim_test.gd

# Recorre todas las pantallas y simula 240 fotogramas de combate
godot --headless --path . -s res://tests/ui_smoke_test.gd

# Capturas reales de pantalla (necesita pantalla o Xvfb)
xvfb-run -a godot --path . -s res://tests/screenshot_test.gd -- /ruta/de/salida

# Tira de fotogramas de animación (anticipación, golpe, recuperación, magia)
xvfb-run -a godot --path . -s res://tests/anim_strip_test.gd -- /ruta/de/salida

# Red de extremo a extremo: levanta el relay, un anfitrión y un invitado,
# y comprueba el emparejamiento por código y el intercambio de mensajes
tests/run_net_test.sh /ruta/a/godot
```

La prueba de interfaz termina con código 0 y sin errores de script ni de triangulación.
La de simulación informa «Resultado: OK (0 fallos)».

## Exportar

### PC (Linux)

El preset `Linux` de `export_presets.cfg` genera un ejecutable en `build/linux/`.

```bash
godot --headless --path . --export-release "Linux" build/linux/arcanum_duel.x86_64
```

### Android (APK)

1. En `Editor → Ajustes del editor → Exportar → Android`, indica la ruta del JDK y del
   Android SDK.
2. Instala las plantillas de exportación 4.4.1 (incluyen la plantilla Android).
3. El preset `Android` ya está configurado: `arm64-v8a`, paquete
   `com.arcanum.duel`, API mínima 24, objetivo 34, orientación horizontal, permiso de
   Internet, pantalla completa. La firma de depuración usa el keystore de Godot.
4. Exporta:

```bash
godot --headless --path . --export-debug "Android" build/android/arcanum_duel.apk
```

Para publicar, crea un keystore de publicación y rellena `keystore/release`,
`keystore/release_user` y `keystore/release_password` en el preset.

> Nota: en el entorno donde se desarrolló esta versión no hay Android SDK instalado,
> así que el APK no se ha generado. El preset Linux sí se ha probado con éxito.

## Estructura del proyecto

| Carpeta | Contenido |
|---|---|
| `combat/` | Simulación determinista (`MatchSim`, `Fighter`), constantes, bits de entrada |
| `characters/` | Datos de cada luchador: movimientos, hechizos, transformación, desbloqueos |
| `magic/` | Entidades de magia en el escenario (orbes, muros, zonas) |
| `spells/` | Dibujo de la magia |
| `fighters/` | Dibujo procedural de los luchadores |
| `animations/` | Poses por etiqueta de movimiento (interpolación por fotograma) |
| `grimoires/` | Libro mágico y pantalla de grimorio |
| `stages/` | Escenarios (datos y dibujo) |
| `effects/` | Partículas, anillos y textos flotantes (`Fx`) |
| `ai/` | IA de combate (5 niveles) |
| `network/` | Capa ENet (`net_link.gd`) y gestor de red (`net.gd`, autoload `Net`) |
| `server/` | Servidor relay headless |
| `lobby/` | Lobby de partida en red |
| `ui/` | Menús, HUD, controles táctiles, combate en pantalla, tema visual |
| `audio/` | Sonidos y música generados por código (autoload `Sfx`) |
| `autoload/` | Estado global (`Game`): ajustes, progreso, navegación |
| `scenes/` | Escena principal y enrutador de pantallas |
| `data/`, `multiplayer/` | Reservadas para contenido futuro |
| `tests/` | Pruebas de simulación, de interfaz y de capturas |

## Optimización

- Arte procedural (sin texturas grandes): poca memoria y poca carga de disco.
- Partículas limitadas a 320 (120 en calidad baja). Opciones → **Calidad baja** reduce
  estelas, brillos y número de brasas.
- Límite de 30 o 60 FPS configurable en Opciones.
- Simulación a 60 ticks por segundo, independiente del renderizado.
- La red solo envía entradas y estados serializados con `var_to_bytes`. Las entradas
  mantenidas y las instantáneas van por el canal no fiable; las pulsaciones, el inicio
  y la revancha van por el canal fiable.

## Licencia y originalidad

Todo el contenido es original. No se copian personajes, nombres, diseños, hechizos,
símbolos, música, escenarios ni diálogos de ninguna otra obra.
