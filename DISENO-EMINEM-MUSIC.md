# DISEÑO — Eminem Music (aplicación dedicada a Eminem)

- Fecha: 2026-12-02 (CST)
- Estado: primer paso — plan + proyecto + verificación del enfoque. NO hay APK
  entregado todavía en este paso.
- Dueño: Diego. Nombre de la aplicación: **Eminem Music**.
- Paquete propuesto: **com.diego.eminemmusic** (no colisiona con nada de Diego:
  M Music es `com.diego.mmc`; los motores son `vocalizer_e2.tts`,
  `com.ivona.tts`, `marta.tts`, `com.nina.eloquence`, `com.nina.tts`;
  Tiflo Voz es `com.nina.tiflovoz`).

## 1. Qué pidió Diego (2026-12-02 09:41–09:47 CST)

1. **Solo música de Eminem** — nada más, ningún otro artista.
2. **Fuente de la música: YouTube Music para reproducir** (como hace M Music:
   gratis, a la carta, cualquier canción). **También mostrar enlaces a las
   mismas canciones/discos en Spotify y Deezer**, abriendo esas aplicaciones
   si el usuario quiere. La reproducción en Spotify/Deezer gratis es solo
   aleatoria (shuffle), sin elegir canción en específico — por eso YouTube
   Music es la fuente de reproducción y Spotify/Deezer son enlaces/descubrimiento.
3. **Reproducción en segundo plano con la pantalla apagada** (sin tener que
   tener la pantalla encendida).
4. **Descargas**: las canciones se pueden descargar al teléfono para escuchar
   sin internet.
5. **SIN anuncios de ningún tipo** (no accedemos a la aplicación de YouTube
   Music directamente; la música llega directo del backend, así que no hay
   anuncios — igual que M Music).
6. **Radio SOLO de Eminem**: una estación continua que toca SOLO canciones de
   Eminem, una tras otra, sin que entre ningún otro artista. NO es la radio
   estándar de "artistas parecidos" — es estrictamente solo Eminem.
7. Nombre: **Eminem Music**.

## 2. Identidades del artista (VERIFICADAS 2026-12-02)

| Plataforma | ID | Verificación |
|---|---|---|
| YouTube Music (artista) | `UCedvOgsKFzcK3hA5taf3KoQ` | `music.youtube.com/channel/UCedvOgsKFzcK3hA5taf3KoQ` — título "Eminem", "Artist • 248M monthly audience". Es el canal "Eminem - Topic", el ID canónico de artista en YouTube Music. |
| Spotify (artista) | `7dGJo4pcD2V6oG8kP0tJRR` | kworb.net + music.eduardlupu.com lo confirman como el artista Eminem (73,3 M oyentes mensuales, 66,9 B streams). Enlace: `https://open.spotify.com/artist/7dGJo4pcD2V6oG8kP0tJRR`. Deep link: `spotify:artist:7dGJo4pcD2V6oG8kP0tJRR`. |
| Deezer (artista) | `13` | `deezer.com/artist/13` — página oficial con discografía completa (STANS 2025, The Death of Slim Shady 2024, MMLP2, Curtain Call 2, The Eminem Show, etc.). Enlace: `https://www.deezer.com/artist/13`. Deep link: `deezer://artist/13`. |

Notas de verificación:
- La llamada directa a la API InnerTube desde el sandbox expiró por tiempo
  (la red del sandbox bloquea/limita `music.youtube.com`); la verificación se
  hizo con el navegador (página del artista) y con búsquedas. La llamada
  InnerTube real la hace la aplicación en el teléfono, no el sandbox.
- El ID de Spotify que se probó primero (`7dGJo4pcD2V6oHM5xVv4v1x`) era
  INCORRECTO (no resolvió); el correcto es `7dGJo4pcD2V6oG8kP0tJRR`.
- El canal oficial `EminemMusic` (@eminem, 67,6 M suscriptores) es distinto del
  canal "- Topic" (`UCedvOgsKFzcK3hA5taf3KoQ`); YouTube Music usa el "- Topic"
  como ID de artista.

## 3. Base: M Music (Metrolist v13.7.0)

- Repo M Music: https://github.com/diegotoribio602-a11y/M-Music
  (código local en `~/workspace/musica-mmc/`, paquete `com.diego.mmc`,
  432 archivos Kotlin, Metrolist v13.7.0).
- Compilación: GitHub Actions (`./gradlew :app:assembleFossRelease`), JDK 21,
  SDK 36 / build-tools 35.0.0. La compilación local NO funciona (el sandbox
  bloquea el loopback que necesita el daemon de Gradle; la idea del daemon
  pre-sembrado está PROHIBIDA).
- El `app/build.gradle.kts` ya soporta sobrescribir el paquete y el nombre por
  variables de entorno (`METROLIST_APPLICATION_ID`, `METROLIST_APP_NAME`) y
  pone el nombre con `resValue("string", "app_name", ...)`. El `namespace`
  de Kotlin se queda en `com.diego.mmc` (precedente: Nina Eloquence dejó las
  clases en el paquete de Eduardo y solo cambió el paquete del manifiesto —
  el nombre Java interno no es visible al usuario).
- Firma: la llave de M Music (`mmc-release.keystore`) NO se reutiliza.
  Eminem Music tiene su PROPIA llave nueva (`eminem-release.keystore`, ver §7).
- Licencia: Metrolist es GPL-3.0. Eminem Music es un fork con el mismo
  aviso de licencia; el repositorio es público como M Music.

## 4. Qué se hereda tal cual de M Music (ya verificado por código)

- **Reproducción en segundo plano con pantalla apagada**: Media3
  `MediaLibrarySessionCallback` + `PlayerConnection` (servicio de medios en
  primer plano). Heredado sin cambios.
- **Descargas**: `ExoDownloadService` + `DownloadUtil` (descarga de canciones
  con ExoPlayer, para escuchar sin internet). Heredado sin cambios.
- **Sin anuncios**: NO hay ningún SDK de anuncios en el proyecto (grep de
  `AdMob`/`com.google.android.gms.ads` en los archivos de build: 0
  resultados). La música llega por InnerTube directo, no por la aplicación
  de YouTube Music, así que no hay anuncios. Heredado sin cambios.
- **Página de artista**: `YouTube.artist(browseId)` en el módulo innertube
  (`innertube/.../YouTube.kt:622`) + pantallas `ArtistScreen`,
  `ArtistSongsScreen`, `ArtistAlbumsScreen`, `ArtistItemsScreen`. Se reutiliza
  con el browseId de Eminem.
- **Búsqueda**: `YouTube.search` / `searchSummary` / `searchSuggestions`
  en el módulo innertube. Se filtra a Eminem (ver §5).
- **Colas de radio por álbum**: `YouTubeAlbumRadio` (carga las canciones del
  álbum con `YouTube.albumSongs` y continúa con `YouTube.next`). Sirve de
  modelo para la radio de Eminem (ver §5).

## 5. Cambios para que sea SOLO Eminem

### 5.1 Constantes del artista (nuevo archivo)
`constants/Eminem.kt`:
- `EMINEM_BROWSE_ID = "UCedvOgsKFzcK3hA5taf3KoQ"`
- `EMINEM_SPOTIFY_ID = "7dGJo4pcD2V6oG8kP0tJRR"`
- `EMINEM_DEEZER_ID = "13"`
- Enlaces: Spotify `https://open.spotify.com/artist/7dGJo4pcD2V6oG8kP0tJRR`
  (+ deep link `spotify:artist:7dGJo4pcD2V6oG8kP0tJRR`), Deezer
  `https://www.deezer.com/artist/13` (+ deep link `deezer://artist/13`).
- Regla de filtrado: un ítem (canción/álbum/lista) pertenece a Eminem si su
  artista es Eminem (por browseId o por nombre exacto "Eminem"). Las
  colaboraciones (canciones de Eminem con otro artista, o de otro artista con
  Eminem) CUENTAN como Eminem si Eminem es artista principal o invitado —
  decisión pendiente de Diego si quiere excluirlas (ver §9).

### 5.2 Inicio: la aplicación abre en Eminem
- La pantalla de inicio (Home) se sustituye por la página del artista Eminem
  (`ArtistScreen` con `EMINEM_BROWSE_ID`), o el destino inicial de navegación
  pasa a ser esa página. La barra inferior se reduce a lo necesario
  (Inicio = Eminem, Biblioteca = solo Eminem, Buscar = solo Eminem).
- Las secciones de inicio de Metrolist (recomendaciones, charts, "porque
  escuchaste…", artistas parecidos) se ELIMINAN: solo queda Eminem.

### 5.3 Búsqueda solo de Eminem
- La búsqueda en línea sigue usando `YouTube.search`, pero los resultados se
  filtran a Eminem antes de mostrarse (artistas, álbumes, canciones y listas
  que no sean de Eminem se descartan). La sugerencia de búsqueda también se
  limita a Eminem.
- La búsqueda local (biblioteca) ya es solo Eminem por construcción, porque
  la biblioteca solo puede contener canciones de Eminem (las descargas y los
  "me gusta" solo existen para Eminem).

### 5.4 Radio SOLO de Eminem (nueva cola `EminemRadio`)
- NO usar la radio de YouTube (`RD<videoId>`), porque mezcla artistas
  parecidos. Tampoco `YouTubeAlbumRadio` (es por álbum).
- Diseño: nueva clase `playback/queues/EminemRadio.kt` (modelo
  `YouTubeAlbumRadio`):
  1. Carga la página del artista (`YouTube.artist(EMINEM_BROWSE_ID)`).
  2. Recorre sus álbumes/sencillos (`ArtistItemsPage`) y carga las canciones
     de cada álbum (`YouTube.albumSongs`) + las canciones del estante "Top
     songs" del artista.
  3. Deduplica por videoId, baraja la lista y la reproduce.
  4. Al acabarse la cola, vuelve a barajar y sigue (radio infinita).
  5. El título de la cola es "Radio de Eminem".
- Botón "Radio de Eminem" en la pantalla del artista y en el inicio.
- Nota: la primera carga puede tardar (hay que recorrer los álbumes); se
  cachea la lista en la base de datos local y se refresca de vez en cuando.
  Si la carga inicial falla por red, se usa la biblioteca local descargada
  como respaldo.

### 5.5 Enlaces a Spotify y Deezer
- En la pantalla del artista: dos botones/filas "Escuchar en Spotify" y
  "Escuchar en Deezer".
- Al tocar: intentar el deep link (`spotify:artist:...` /
  `deezer://artist/13`); si la aplicación no está instalada, abrir el enlace
  web en el navegador. NO se reproduce nada dentro de Eminem Music desde
  Spotify/Deezer (la reproducción es solo YouTube Music).
- En cada canción/álbum: opción en el menú "Abrir en Spotify" / "Abrir en
  Deezer" (búsqueda por título + artista en la web de cada plataforma).
- Sin cuentas: no se pide iniciar sesión en Spotify ni Deezer para los
  enlaces (son enlaces web/profundos, no API con login).

### 5.6 Qué se quita
- Secciones de inicio de Metrolist no relacionadas con Eminem (charts,
  recomendaciones, artistas parecidos, "novedades" generales).
- El inicio de sesión con Google / cuenta de YouTube Music SIGUE siendo
  opcional (como en M Music): sin cuenta funciona igual; con cuenta, se
  sincronizan "me gusta" y listas (solo de Eminem).
- Las funciones de M Music que no tienen sentido en una aplicación de un solo
  artista (modo DJ por artista, radio por estado de ánimo, rutinas por
  artista, etc.) se dejan fuera o se desactivan en esta primera versión; se
  revisan con Diego después. La primera versión se centra en: Eminem,
  álbumes, canciones, radio de Eminem, descargas, enlaces Spotify/Deezer.

## 6. Accesibilidad (Diego es ciego, usa Jieshuo)

- Igual que M Music: etiquetas claras en cada botón, contenido ordenado,
  nada que dependa solo de lo visual (sin gestos ocultos ni iconos sin texto).
- La pantalla principal es la del artista, con secciones anunciadas por el
  lector (canciones, álbumes, radio, enlaces).
- El botón "Radio de Eminem" debe ser lo primero que se anuncie después del
  nombre del artista, para llegar rápido.

## 7. Paquete, versión y firma

- Paquete: `com.diego.eminemmusic`. Versión inicial: **1.0, versionCode 1**.
- Nombre: **Eminem Music** (`resValue app_name`).
- Llave NUEVA: `~/workspace/musica-eminem/eminem-release.keystore`
  (alias `eminem`, cert SHA-256
  `04:D5:66:13:1E:5B:25:3D:11:C6:54:E6:89:02:DF:53:2E:89:30:5D:5C:9A:A0:97:28:68:11:B5:D3:B5:0C:8F`;
  la contraseña está en `~/workspace/musica-eminem/.keystore-pass.txt`,
  chmod 600; NUNCA borrar ni reemplazar la llave — cambiarla obligaría a
  desinstalar para actualizar).
- Secretos de GitHub en el repo Eminem-Music: `KEYSTORE_BASE64`,
  `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (mismo esquema que M Music).
- El actualizador dentro de la aplicación (si se incluye) apunta al repo
  Eminem-Music, no al de M Music.

## 8. Compilación (GitHub Actions, igual que M Music)

- Workflow `.github/workflows/build.yml`: push a `main` o `workflow_dispatch`.
- Pasos: checkout, JDK 21, SDK 36 / build-tools 35.0.0, restaurar la llave
  desde secretos, `./gradlew :app:assembleFossRelease` con
  `METROLIST_APPLICATION_ID=com.diego.eminemmusic`,
  `METROLIST_APP_NAME=Eminem Music`, `METROLIST_BUILD_COMMIT=${{ github.sha }}`,
  subir el APK como artefacto.
- Repo: https://github.com/diegotoribio602-a11y/Eminem-Music (público).
- La compilación local NO funciona (sandbox); todo por Actions.

## 9. Preguntas pendientes para Diego

1. **Colaboraciones**: ¿las canciones donde Eminem canta con otro artista
   (o al revés) entran en la aplicación? (Propuesta: sí, si Eminem es artista
   principal o invitado.)
2. **Secciones de M Music**: ¿quiere alguna función de M Music en Eminem
   Music (modo DJ, radio por estado de ánimo, rutinas, etc.) o solo lo
   básico de este diseño?
3. **Icono**: ¿qué icono quiere para Eminem Music? (No se puede usar el logo
   oficial de Eminem sin permiso para distribuirlo; propuesta: un diseño
   propio sencillo con el nombre.)
4. **Idioma**: la aplicación en español (como M Music) — confirmado por
   defecto; los títulos de canciones quedan en inglés como son.

## 10. Estado de este primer paso

- [x] Diseño (este documento).
- [x] Artista verificado en YouTube Music, Spotify y Deezer (ver §2).
- [x] Base estudiada (M Music / Metrolist): reproducción en segundo plano,
      descargas y sin anuncios verificados por código.
- [x] Repo creado (público) + llave nueva.
- [ ] Esqueleto del proyecto con marca Eminem Music (en curso en este paso).
- [ ] Secretos de GitHub (en curso en este paso).
- [ ] Primera compilación verde en Actions (en curso en este paso).
- [ ] Cambios SOLO-Eminem (§5.2–§5.5): la radio y el filtrado de búsqueda
      son el trabajo principal del siguiente paso, después de que la
      compilación base esté en verde.
