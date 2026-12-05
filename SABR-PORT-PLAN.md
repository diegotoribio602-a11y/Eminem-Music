# SABR Port — plan de implementación (Eminem Music primero, luego M Music)

Fecha: 2026-12-05 (madrugada, mientras Diego duerme). Estado: **implementación
COMPLETA en Eminem Music** (rama `sabr-playback`, commit local, SIN pushear).
Pendiente: compilación por GitHub Actions (decisión del chat principal) +
prueba en el teléfono de Diego. NO tocar M Music todavía.

## 0. Resumen (lo que se va a hacer)

Portar SOLO el transporte SABR de MetroList v14 a la base 13.7.0 (Opción A de
`METROLIST-V14-INVESTIGACION-2026-12-04.md` §8). Nada de rebase KMP.
Primero Eminem Music (es la que está muda), luego el mismo cambio a M Music.

Alcance de esta sesión:
1. **SABR playback** — que Eminem Music vuelva a sonar (canción, álbum, radio,
   con y sin cuenta; seek; segundo plano).
2. **Gapless** — verificar que el modo sin pausas existente siga funcionando
   con fuentes SABR (sin reescribirlo: la base ya lo tiene).
3. **Mejoras de audio** — ~~decodificador Opus propio de Media3 (dependencia +
   renderer de extensión)~~ **ELIMINADO 2026-12-05**: el artefacto
   `androidx.media3:media3-decoder-opus` NO existe en ningún repositorio Maven
   (Google Maven 404, Maven Central 0 resultados); el build 1.2.0 falló por eso
   (run 47528227716, resolución de dependencias, no se compiló nada). Media3 no
   publica un decodificador Opus standalone con ese nombre. Se usa el
   decodificador Opus DE LA PLATAFORMA (modo por defecto). Crossfade/normalización
   y offload quedan como verificación en el teléfono + seguimiento (ver §6).
4. **Descargas por SABR** — que descargar también funcione por el camino nuevo.

Fuera de alcance (después, una por una, según Diego): videos musicales,
ListenBrainz, importar listas/respaldos, SponsorBlock, Device Connect, Cast
sin Play Services, fuentes personalizadas, etc. (§4 de la investigación v14).

## 1. Base verificada (no de memoria)

| Dato | Valor verificado |
|---|---|
| Base | MetroList v13.7.0, Media3 **1.10.1**, innertubex **v0.13.2** |
| Eminem Music | paquete `com.diego.eminemmusic`, HEAD local `3eb9eba` (1.1.4 diagnóstico, 2 commits por encima de origin/main, SIN pushear). `versionCode 6`, `versionName 1.1.4`. Keystore `eminem-release.keystore` (cert `04d56613…`, NO reemplazar). Build SOLO por GitHub Actions (la compilación local NO funciona en el sandbox: faltan `media3-exoplayer` e innertubex en la caché de Gradle). |
| M Music | paquete `com.diego.mmc`, v1.10 (`versionCode 12`), HEAD `af5fb2e`. **SÍ suena** (Diego, 2026-12-04). `InnerTubeXPlayer.kt` difiere de Eminem SOLO en el parche progresivo 1.1.3 (M Music no lo tiene); `DownloadUtil.kt` es **idéntico**; `MusicService.kt` 5.591 vs 5.599 líneas (casi idéntico). |
| v14.0.1 APK | `Metrolist_v14.0.1__proandroid2.apk`, Media3 1.12.0-beta01, `libopusV2JNI.so` + `androidx/media3/decoder/opus/OpusDecoder` (verificado por dexdump). |
| innertubex 0.13.2 | SABR extraction YA presente. `SabrBootstrap`, `SabrAudioStream(httpClient, bootstrap, …).chunks(): Flow<SabrChunk>`, `ExtractedStream.sabrBootstrap`. **Hallazgo clave**: el extractor YA devuelve `audioUrl = "sabr://$videoId"` para streams SABR, y `contentLengthBytes = audioFormat.contentLength` (InnerTubeExtractor.kt:1295-1305). O sea: el URI `sabr://` ya existe en la app; solo falta el DataSource que lo lea. |
| Upstream v14 (archivos locales) | `investigacion-sabr/metrolist-upstream/`: `SabrInputStream.kt` (596 líneas), `SabrPlaybackStreams.kt` (`sabrAudioPlaybackChunks`), `SabrAudioFetch.kt` (`fetchSabrAudio`/`collectSabrAudio`), `ExoPlaybackPlayer.kt` (cableado + `SeekableMediaDataSource` en línea 4135), `DefaultStreamResolver.kt`, `AudioCacheManager.kt`, `docs_innertube.md`. **FALTA** `SeekableMediaSource.kt` (la interfaz): se reconstruye a partir de su uso (ver §3.1). |

### 1.1 Cómo reproduce la app hoy (solo URL directa)

- `InnerTubeXPlayer.playerResponseForPlayback()` (`utils/InnerTubeXPlayer.kt`):
  `allowSabr = false`, `allowProgressive = true` (parche 1.1.3, solo Eminem),
  y `check(stream.sabrBootstrap == null)` en línea 87 → cualquier stream SABR
  lanza `IllegalStateException`.
- `MusicService.createDataSourceFactory()` (línea ~4155):
  `ResolvingDataSource.Factory(createCacheDataSource()) { dataSpec -> … }`.
  El resolver: busca en caché de descarga/reproductor → `songUrlCache` →
  si no, extrae con `InnerTubeXPlayer` → guarda formato en BD →
  `songUrlCache.put(url=streamUrl, …)` → `dataSpec.withResolvedStream(
  CachedStreamUrl(url=streamUrl, …))`. La factoría de medios es
  `DefaultMediaSourceFactory` con extractores Matroska/FragmentedMp4/Mp4.
- `DownloadUtil` (446 líneas, idéntico en ambas apps): su propio
  `ResolvingDataSource.Factory(CacheDataSource…)` con el mismo resolver
  (llama a `playerResponseForPlayback` con `allowBoundedRange = false`),
  y si `format.contentLength` es nulo hace un Range `bytes=0-0` a
  `playbackData.streamUrl` para averiguarlo. El `DownloadManager` de Media3
  lee por ese DataSource y escribe en la caché de descargas.
- Gapless YA existe: `crossfadeGapless = true` por defecto
  (MusicService.kt:332, 1320-1333); `isNextItemGapless()` (5349) detecta
  mismo álbum y `scheduleCrossfade()` (5328) salta el crossfade para dejar
  la transición nativa de ExoPlayer. El crossfade en sí usa un segundo
  reproductor (`secondaryPlayer`).
- Ecualizador YA completo (MetroEQ paramétrico, AutoEQ); normalización 4
  niveles (−7/−11/−14/−19 LUFS); interruptor `enableOffload`.

## 2. Diseño del port (cómo encaja SABR en la base 13.7.0)

Idea central: **no se toca la arquitectura de resolución**. El extractor ya
devuelve `sabr://<videoId>` como URL; lo único que falta es que la factoría
de DataSource sepa leer ese esquema. Todo lo demás (caché de descarga,
`songUrlCache`, `FormatEntity`, log de diagnóstico) sigue igual, con dos
excepciones: para SABR NO se guarda la URL en `songUrlCache` (el bootstrap
no cabe ahí; la sesión SABR expira) y el log no imprime `host` (en `sabr://`
el host es el videoId).

```
Extracción (InnerTubeXPlayer)
  allowSabr = true, quitar el check de línea 87
  PlaybackData += sabrBootstrap: SabrBootstrap?  (+ httpClient de extracción)
        │
        ▼
Resolver (MusicService.createDataSourceFactory / DownloadUtil)
  bootstrap == null → camino directo, exactamente como hoy
  bootstrap != null → crear SabrInputStream (productor arranca ya),
                       registrarlo por mediaId, devolver
                       dataSpec.withUri("sabr://<mediaId>")
        │
        ▼
Factoría de DataSource (nueva: SabrAwareDataSource)
  esquema "sabr" → SeekableMediaDataSource(SabrInputStream registrado)
  cualquier otro   → CacheDataSource de siempre
        │
        ▼
DefaultMediaSourceFactory → ProgressiveMediaSource (TYPE_OTHER, sin
extensión en el URI) con extractores Matroska/FragmentedMp4/Mp4.
ExoPlayer lee del archivo temporal que SabrInputStream va llenando.
Seek = re-open del DataSource con otra posición → seekToMediaPosition.
```

Por qué este diseño y no el de upstream tal cual: upstream (v14 KMP) crea el
`SabrInputStream` en `buildAudioMediaSource` antes de construir la
`MediaSource`. En la base 13.7.0 la `MediaSource` la crea
`DefaultMediaSourceFactory` a partir del `MediaItem`, sin un punto donde
inyectar el bootstrap. El resolver de `ResolvingDataSource` ES ese punto:
ahí ya está el `PlaybackData` con el bootstrap, y ahí se decide la URL.
El esquema `sabr://` hace de puente entre el resolver y la factoría.

### 2.1 Ciclo de vida del SabrInputStream (importante)

- Se crea en el resolver (hilo IO del loader de ExoPlayer, ya con
  `runBlocking(Dispatchers.IO)` ahí). `startImmediately = true`: el
  productor arranca al crear y los chunks empiezan a bajar mientras suena
  el tema anterior → el gapless funciona porque el siguiente tema ya está
  pre-resuelto cuando ExoPlayer lo prepara.
- Se guarda en `ConcurrentHashMap<String, SabrInputStream>` por mediaId
  (en MusicService y otra en DownloadUtil, separadas).
- Al resolver el MISMO mediaId de nuevo: si el stream registrado sigue
  vivo (`!isClosed`), se REUTILIZA (el segundo reproductor del crossfade
  no descarga dos veces); si murió, se quita y se crea uno nuevo.
- NO se cierra en `DataSource.close()`: ExoPlayer re-abre el mismo
  DataSource en cada seek; cerrarlo ahí mataría el stream. Tampoco se
  cierra en `onMediaItemTransition`: el reproductor que se desvanece en
  el crossfade sigue leyendo su stream hasta que termina el fundido.
  Se cierra en `releaseExoPlayer` (los streams del reproductor liberado
  que el reproductor actual ya no usa) y en `onDestroy` (red de seguridad:
  `closeAllSabrStreams()`). En descargas, en `onDownloadChanged`
  (COMPLETED/FAILED/STOPPED/REMOVING) y en `onDownloadRemoved`.
- El archivo temporal NO fuga espacio aunque falte el close: el
  `CacheBacking` crea el archivo temporal y lo borra (unlink) de
  inmediato: queda sin entrada en el directorio y el espacio se libera al
  cerrar el `RandomAccessFile`. Lo que quedaría sin close es el productor
  + un fd, no gigas en disco.
- Constructor real (verificado contra el port): `SabrInputStream(mediaSize,
  streamFactory, expectedDurationMs?, startupTimeoutMs?, readTimeoutMs?,
  seekPrerollMs?, startImmediately?, tempDirectory)` — SIN `httpClient`,
  SIN `bootstrap`, SIN `chunks` y SIN `log`. El `streamFactory` es
  `(initialPlayerTimeMs, playbackPositionMs) -> Flow<SabrChunk>`: lo llama
  el stream al arrancar (y en cada reinicio tras seek) con la posición
  viva del propio stream. Quien crea el stream pasa
  `tempDirectory = cacheDir` (parámetro obligatorio, nunca
  `java.io.tmpdir` en Android).
- Añadido al port: `val isClosed: Boolean` en `SeekableMediaSource` (el
  stream lo implementa con su campo `closed`); lo usan los registros para
  saber si un stream sigue vivo. No existía en upstream.

### 2.2 Posición de reproducción

`SabrInputStream` necesita la posición actual del reproductor para los
reinicios del productor tras un seek y para el límite de readahead. La
recibe por el `streamFactory`: el stream le pasa su propio campo
`playbackPositionMs` (actualizado en los seeks vía
`updatePlaybackPosition`/`beginPlaybackSeek`/`endPlaybackSeek`). En v1
NO hay un actualizador periódico desde el servicio: upstream tampoco lo
tiene (solo actualiza en seeks y restauraciones) y todos los caminos que
usan la posición tienen escape por plazo (deadline) — una posición
desactualizada solo hace que la descarga vaya en ráfagas marcadas por el
heartbeat, nunca un bloqueo. Si en el teléfono de Diego la música se
cortara en red lenta, la mejora es un ticker de 1 s en MusicService que
llame `sabrStreams[mediaIdActual]?.updatePlaybackPosition(player.currentPosition)`.
Para descargas no hay reproductor: `playbackPositionMs = null` (el
parámetro de `sabrAudioPlaybackChunks` se hizo anulable a propósito), lo
que desactiva el límite de readahead y la descarga baja a toda velocidad.

## 3. Archivos

### 3.1 Nuevos (paquete `com.diego.mmc.playback.sabr`)

| Archivo | Origen | Adaptación |
|---|---|---|
| `SeekableMediaSource.kt` | Interfaz upstream (NO descargada; reconstruida por uso) | `interface SeekableMediaSource : Closeable { val mediaSize: Long?; val mediaPosition: Long; val bufferedBytePosition: Long; fun readAtMediaPosition(position: Long, buffer: ByteArray, offset: Int, length: Int): Int; fun seekToMediaPosition(position: Long): Long; val isClosed: Boolean; fun updatePlaybackPosition(positionMs: Long) }`. Consistencia interna es lo que importa: SabrInputStream + SeekableMediaDataSource se portan juntos contra ESTA interfaz. `isClosed` es añadido del port (no existe en upstream). |
| `SabrInputStream.kt` | Upstream `shared/.../ffmpeg/SabrInputStream.kt` (596 líneas) | Casi directo (JVM puro: `java.io` + corrutinas). Quitar lo KMP: `SeekableMediaInput`/`PlaybackPositionInput` se definen en este mismo archivo; `kotlinx.atomicfu` NO se usa aquí. Constructor real: `SabrInputStream(mediaSize, streamFactory, expectedDurationMs?, startupTimeoutMs?, readTimeoutMs?, seekPrerollMs?, startImmediately?, tempDirectory)` — `tempDirectory` es obligatorio y lo pasa quien crea el stream (`cacheDir`); nunca `java.io.tmpdir` en Android. Sin parámetro `log` (upstream tampoco lo tiene). Añadido: `override val isClosed` (ver §2.1). Se corrigió además un detalle: upstream usa `checkBounds` sin definirlo en el archivo descargado — se definió aquí como función interna. Mantener: productor, `shareCachedDataFrom`, `suspendProducer`/`resumeProducer`, `CompleteCapture`, `CacheBacking`, timeouts (startup 15 s, read 90 s, preroll 10 s, restart 15 s, tolerancia fin 2 s). |
| `SabrPlaybackChunks.kt` | Upstream `SabrPlaybackStreams.kt` (`sabrAudioPlaybackChunks`) | Directo salvo: `kotlinx.atomicfu.atomic` → `java.util.concurrent.atomic.AtomicBoolean`; `InnerTubeLogger.NONE` por defecto (la app pasa su logger); `tokenSupplier` opcional (los benchmarks de `WEB_REMIX_SABR` pasaron SIN poToken). `MAX_NO_PROGRESS_REQUESTS = 2`. Desviación: `playbackPositionMs` es `(() -> Long)?` (anulable) — upstream lo exige no nulo, pero las descargas no tienen reproductor y con null se desactiva el límite de readahead (ver §2.2). |
| `SeekableMediaDataSource.kt` | Upstream `ExoPlaybackPlayer.kt:4135` (`private class SeekableMediaDataSource`) | Directo salvo: `BaseDataSource(source !is LegacyAudioSource)` → `BaseDataSource(true)` (SABR siempre es red; `LegacyAudioSource` es clase v14, no existe aquí). `open/read/close/getUri` tal cual. `close()` solo termina la transferencia, NO cierra el stream (lo cierra el servicio). |

### 3.2 Modificados (Eminem Music)

| Archivo | Cambio |
|---|---|
| `utils/InnerTubeXPlayer.kt` | (a) `allowSabr = false` → `true`. (b) Quitar `check(stream.sabrBootstrap == null)` (línea 87). (c) `PlaybackData` += `sabrBootstrap: SabrBootstrap?` (nullable; null = directo, todo sigue como hoy). (d) Exponer el `HttpClient` de extracción: `suspend fun extractionHttpClient(): HttpClient` — hubo que añadir `httpClient` a `ExtractionBundle` (no lo guardaba; solo guardaba la generación). (e) `toPlaybackData()`: pasar `sabrBootstrap = sabrBootstrap`. (f) Mantener `allowProgressive = true` (parche 1.1.3, último respaldo). |
| `playback/MusicService.kt` | (a) Registro `sabrStreams: ConcurrentHashMap<String, SabrInputStream>` + `SABR_SCHEME = "sabr"` (en el companion). (b) `createSabrStream(mediaId, data)`: reutiliza el stream vivo del mismo mediaId; si no, crea `SabrInputStream(mediaSize = data.format.contentLength, streamFactory = { initialPlayerTimeMs, playbackPositionMs -> sabrAudioPlaybackChunks(httpClient, bootstrap, playbackPositionMs, initialPlayerTimeMs, logger = InnerTubeLogger { Timber }) }, tempDirectory = cacheDir)`. (c) En `createDataSourceFactory`, el resolver: tras `playerResponseForPlayback`, si `playbackData.sabrBootstrap != null` → crear el stream, log `RESOLVED STREAM SABR: …`, y devolver `dataSpec.withUri(Uri.parse(streamUrl))` SIN pasar por `songUrlCache.put`. (d) La factoría `createSabrAwareDataSourceFactory()`: un `DataSource` delegador — en `open()`, si `dataSpec.uri.scheme == "sabr"` busca el stream por `uri.authority` (el extractor pone `sabr://<videoId>`; `schemeSpecificPart` trae `//` y NO sirve como clave) y delega en `SeekableMediaDataSource`; si no hay stream, `IOException`; si no, delega en `createCacheDataSource()`. Reenvía los `TransferListener` (ExoPlayer los registra antes de `open()`). (e) Cierre de streams en `releaseExoPlayer` (streams del reproductor liberado que el actual ya no usa; NO en `onMediaItemTransition` porque el que se desvanece sigue leyendo) + `closeAllSabrStreams()` en `onDestroy`. (f) Log de diagnóstico: línea `RESOLVED STREAM SABR` con client/itag/mime/len (sin `host`, la URL no es http). |
| `playback/DownloadUtil.kt` | (a) Misma fábrica SABR en su `dataSourceFactory` (delegado = la caché de descarga: playerCache de lectura, sin escritura). (b) En su resolver: si hay bootstrap → NO hacer el Range `bytes=0-0` a `streamUrl` (para SABR la URL no es http; se usa `format.contentLength` y si no hay, null); crear+registrar `SabrInputStream` igual que en MusicService pero con `playbackPositionMs = null` (sin reproductor) y `tempDirectory = context.cacheDir`, y devolver `dataSpec.withUri(Uri.parse(streamUrl))`. (c) Cerrar el stream del mediaId en `onDownloadChanged` cuando la descarga llega a COMPLETED/FAILED/STOPPED/REMOVING, y en `onDownloadRemoved`. (d) `songUrlCache.put` solo para directo. |
| `app/build.gradle.kts` | `versionCode 6 → 7`, `versionName "1.1.4" → "1.2.0"` (rama `sabr-playback`; la 1.1.4 diagnóstico queda debajo, sin tocar sus commits). |
| `gradle/libs.versions.toml` | ~~Añadir `media3-decoder-opus = { module = "androidx.media3:media3-decoder-opus", version.ref = "media3" }` (1.10.1, misma versión que el resto de Media3).~~ **ELIMINADO 2026-12-05**: el artefacto no existe en ningún Maven (Google Maven 404, Central 0); el build falló por eso. Sin dependencia Opus. |
| `app/build.gradle.kts` (deps) | ~~Añadir `implementation(libs.media3.decoder.opus)`.~~ **ELIMINADO 2026-12-05** (ver fila anterior). |
| `playback/MusicService.kt` (renderers) | ~~En `createRenderersFactory`, bloque `init` del objeto anónimo: `setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)` → el decodificador Opus de la app (libopus) tiene PRIORIDAD sobre el de la plataforma (no es un respaldo: con ON, la extensión se usa en vez del decodificador del sistema cuando está disponible). Solo afecta a Opus: no hay otras extensiones en la app.~~ **ELIMINADO 2026-12-05**: sin extensión Opus no hay nada que activar; `createRenderersFactory` queda con el modo por defecto de la plataforma. El `libopusV2JNI.so` de v14 NO viene de un artefacto Maven `media3-decoder-opus` (no existe); viene de la extensión FFmpeg de upstream, que no se porta aquí. |

### 3.3 Qué NO se toca en esta sesión

- `main` ni los commits 1.1.4 (`7b0cd5d`, `3eb9eba`): el trabajo va en rama
  `sabr-playback` desde HEAD.
- M Music: solo se documenta el port (§7). No se edita su código.
- Media3 1.10.1 → 1.12.0-beta01: NO se actualiza (el port no lo necesita;
  es el camino para el arreglo de offload, ver §6).
- `version.json`/catálogo de Nina TTS: nada que ver.

## 4. Gapless (sin pausas) — qué se hace y qué no

- NO se reescribe: la base ya tiene `crossfadeGapless` (default true) +
  transición nativa de ExoPlayer para temas del mismo álbum.
- Lo que cambia con SABR: el siguiente tema se pre-resuelve (ExoPlayer
  prepara el siguiente `MediaSource` mientras suena el actual) y el
  `SabrInputStream` arranca su productor al crearse → los primeros chunks
  ya están bajados cuando llega el cambio. Eso es lo que hace el gapless
  real con SABR.
- Riesgo conocido: si la red tarda >15 s en el primer chunk del siguiente
  tema (`DEFAULT_STARTUP_TIMEOUT_MS`), ExoPlayer puede dejar un hueco o
  saltar. Mitigación v1: el productor arranca en el resolver (no al
  reproducir). Seguimiento: prefetch explícito del siguiente tema cuando
  falten ~30 s (upstream lo hace con `nextAudioSource`); solo si Diego
  nota huecos.
- La prueba de Diego dirá si el gapless se mantiene; el log
  (`RESOLVED STREAM SABR` + tiempos) lo confirmará.
- ⚠️ **CAMBIO 2026-12-05**: la afirmación "gapless vía decodificador Opus por
  extensión" YA NO APLICA. El decodificador Opus es el DE LA PLATAFORMA (el
  artefacto `media3-decoder-opus` no existe; ver §3.2 y §6). El gapless ahora
  depende solo del `crossfadeGapless` + transición nativa que ya tenía la base
  y del prefetch del `SabrInputStream`. **Re-verificar en el teléfono de Diego**:
  si entre canciones se oye un hueco o un corte, el primer arreglo a probar es
  el ticker de posición de 1 s (§2.2) y después investigar el padding del
  decodificador de la plataforma en su teléfono.

## 5. Descargas por SABR

- No se porta `downloadSabrAudio` de upstream como pieza aparte: el
  `DownloadManager` de Media3 ya lee por el `DataSource` del resolver.
  Con la rama SABR en `DownloadUtil.dataSourceFactory`, la descarga lee
  los bytes del `SabrInputStream` y los escribe en la caché de descargas
  como un archivo Opus/WebM normal → suena sin internet igual que una
  descarga directa.
- `format.contentLength` viene del bootstrap; el Range de sondeo solo se
  hace para URLs http.
- Al completar/fallar la descarga se cierra su `SabrInputStream` (§2.1).

## 6. Mejoras de audio — qué se hace, qué se verifica, qué queda

| Mejora | Estado en esta sesión |
|---|---|
| **Que suene (SABR)** | Se hace (§3). Es el arreglo principal. |
| **Decodificador Opus propio** | ~~Se hace: dependencia `media3-decoder-opus` 1.10.1 (`androidx/media3/decoder/opus/OpusDecoder`, `libopusV2JNI.so` — verificado en el APK v14 por dexdump) + `EXTENSION_RENDERER_MODE_ON`. Con ON, el Opus de la app tiene PRIORIDAD sobre el decodificador de la plataforma (no es un respaldo): es lo que quita el relleno (padding) que corta entre canciones. Ayuda a gapless y a seek preciso.~~ **ELIMINADO 2026-12-05**: el artefacto `androidx.media3:media3-decoder-opus` NO existe (Google Maven 404, Maven Central 0 resultados). El build 1.2.0 (run 47528227716) falló en resolución de dependencias por esto; no se compiló nada. Se usa el decodificador Opus DE LA PLATAFORMA. El `libopusV2JNI.so` + `OpusDecoder` vistos en el APK v14 por dexdump vienen de la extensión FFmpeg de upstream, NO de un artefacto Maven con ese nombre. |
| **Crossfade + normalización** | La base YA tiene crossfade, normalización (4 niveles) y salto de silencio. La corrección de v14 ("Corrected crossfade gain with silence skipping and volume normalization") es un arreglo en código KMP compartido que NO está en los archivos descargados → no se puede portar a ciegas. Queda como verificación en el teléfono de Diego (crossfade + normalización + salto de silencio a la vez) y, si hay ganancia rara, se investiga contra el código v14. |
| **Audio offload sin bloqueos** | La base YA tiene el interruptor `enableOffload`. El arreglo de v14.0.1 es de Media3 1.12 / código v14 → NO se porta aquí. Camino: actualizar Media3 1.10.1 → 1.12.x en una sesión aparte (con sus pruebas), o reproducir el arreglo si es identificable. |
| **Renovación sin token** | `TokenlessStreamRenewal` es clase v14. El flujo SABR ya reintenta dentro de `SabrAudioStream` (`requestRetryDelay`, `maxRequestsWithoutProgress = 2`). La renovación sin token como pieza aparte queda para después. |
| **Calidad máxima** | NO sube (honesto): Opus itag 251 ~160 kbps / AAC itag 140 ~128 kbps; SABR es transporte, no códec nuevo; sin lossless. Lo que mejora es que SUENA y que no se corta (si el gapless se mantiene con el decodificador de la plataforma — ver §4). |

## 7. M Music (después de verificar Eminem)

- M Music SÍ suena hoy; no tiene prisa. Cuando Eminem 1.2.0 esté probado
  por Diego, se aplica el MISMO cambio:
  - `utils/InnerTubeXPlayer.kt`: idéntico salvo el parche progresivo
    (M Music no tiene `allowProgressive = true`; al portar SABR se puede
    dejar así o añadirlo igual — decidir con Diego; el progresivo es solo
    último respaldo).
  - `playback/MusicService.kt`: mismo cambio (resolver + factoría +
    registro + cierre). 5.591 vs 5.599 líneas: revisar el diff antes de
    aplicar, no copiar a ciegas.
  - `playback/DownloadUtil.kt`: **idéntico** — el cambio se copia tal cual.
  - Nuevos archivos `playback/sabr/*`: se copian tal cual.
  - `libs.versions.toml` + `app/build.gradle.kts`: solo el cambio de versión
    (1.10 → **1.11**, `versionCode 12 → 13`). La dependencia Opus NO se porta
    (no existe; ver §6).
- Esfuerzo estimado: medio día–1 día (es portar, no inventar).

## 8. Pruebas en el teléfono de Diego (imprescindibles, no se pueden hacer aquí)

1. Canción suelta, álbum entero y radio (los tres caminos mudos hoy), SIN
   cuenta (su preferencia) y con cuenta.
2. Que al terminar un tema siga el siguiente SIN hueco (gapless), sobre
   todo dentro del mismo álbum.
3. Seek: adelantar/atrasar varias veces, también cerca del final.
4. Segundo plano con pantalla apagada; cambio de red (Wi-Fi → datos).
5. Descarga de un tema y reproducirlo sin internet.
6. Canción larga (>5 min, por la regla de los 80 s del token SABR).
7. Crossfade + normalización + salto de silencio a la vez (ganancia).
8. Log: si algo falla, el registro de diagnóstico 1.1.4 (log en Descargas)
   + las líneas `RESOLVED STREAM SABR` dirán si el extractor devolvió
   SABR, si el productor arrancó y si hubo `ATTESTATION_REQUIRED`.

## 9. Riesgos (para no prometer de más)

- SABR es `@ExperimentalSabrApi`: YouTube puede cambiar el protocolo sin
  aviso. Es la naturaleza de este stack.
- Con sesión iniciada, `MWEB_SABR` y `WEB_SAFARI_SABR` fallan con HTTP 4xx
  (changelog 0.12.0). El cliente a usar es `WEB_REMIX_SABR` (sin cuenta
  funciona). Si Diego inicia sesión alguna vez y falla, hay que excluir
  esos dos clientes.
- Regla de los 80 s: antes de pedir más de 80 s de audio, o tras protección
  PENDING/REQUIRED, hay que esperar dentro del límite de 30 s del token.
  `SabrAudioStream` + `tokenSupplier` lo gestionan; el `tokenSupplier` en
  v1 es `null` (los benchmarks pasaron sin poToken) y se conecta al
  `PoTokenGenerator` de la app solo si hace falta.
- El archivo temporal crece mientras suena (un tema entero); se limpia al
  cerrar el stream (§2.1).
- El cambio de transporte de red (el `HttpClient` de Ktor del extractor) se
  cierra si cambia el proxy (`recreateTransport()`): un stream SABR en curso
  se cortaría. Raro (solo al cambiar proxy); el reintento de ExoPlayer lo
  cubriría.
- Posición de reproducción: en v1 NO hay actualizador periódico (ver §2.2).
  Upstream tampoco lo tiene y los caminos son con escape por plazo, pero si
  en red lenta la música se entrecortara, lo primero a probar es el ticker
  de 1 s con `updatePlaybackPosition`.
- Sin compilador local: el código se revisa a mano contra las APIs
  verificadas. La compilación real es por GitHub Actions al pushear la
  rama (decisión de Diego / chat principal).

## 10. Fuentes

- `METROLIST-V14-INVESTIGACION-2026-12-04.md` (este repo) y
  `INVESTIGACION-SABR-2026-12-03.md` (causa raíz + plan §4).
- Upstream v14: `investigacion-sabr/metrolist-upstream/` (SabrInputStream,
  SabrPlaybackStreams, SabrAudioFetch, ExoPlaybackPlayer, DefaultStreamResolver).
- innertubex 0.13.2: `investigacion-sabr/MetrolistGroup-innertubex-2351428/src/commonMain/kotlin/com/metrolist/innertubex/`
  (`sabr/`, `extraction/InnerTubeExtractor.kt`, `extraction/ExtractionModels.kt`).
- App: `app/src/main/kotlin/com/diego/mmc/{utils/InnerTubeXPlayer.kt,
  playback/MusicService.kt, playback/DownloadUtil.kt,
  playback/StreamUrlCache.kt}`, `innertube/src/main/kotlin/com/diego/mmc/innertube/InnerTube.kt`,
  `gradle/libs.versions.toml`, `app/build.gradle.kts`.
