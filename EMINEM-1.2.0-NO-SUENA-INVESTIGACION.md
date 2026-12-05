# Eminem Music 1.2.0 no suena — investigación

Fecha: 2026-12-05 (noche). Reporte: Diego probó Eminem Music 1.2.0
(versionCode 7, `1.2.0+00341d2`, rama `sabr-playback`, commit `00341d2`)
en su moto g54 5G (Android 15): toca cualquier canción y NO se escucha
absolutamente nada, igual que la 1.1.2. La 1.2.0 era la versión con el
transporte SABR portado de MetroList v14.

## 0. Resumen ejecutivo

**El transporte SABR de la 1.2.0 está bien construido, pero nunca llega a
usarse.** El extractor (innertubex 0.13.2) prefiere los clientes directos
y devuelve la primera URL directa que le dan, **sin comprobar que esa URL
sirva audio**. Esa URL directa está muerta en el CDN para Diego (igual que
en la 1.1.2), así que la app se queda muda y el camino SABR — que es el
que sí funcionaría — nunca se intenta. Encima, hay una docena de clientes
directos por delante de SABR y la app solo reintenta 3 veces por canción
(excluyendo un solo cliente por fallo), así que SABR es inalcanzable en la
práctica.

**La corrección (1.2.1, commit en rama `sabr-playback`): una sola línea —
`sabrFirst = true` en las hints de extracción.** Con eso el extractor
prueba los clientes SABR (WEB_REMIX_SABR) ANTES que los directos; si SABR
falla en la extracción, cae a lo directo y al progresivo como antes. El
transporte SABR de la 1.2.0 no se tocó: ya estaba bien.

## 1. Lo que se verificó (y se descartó)

### 1.1 El APK 1.2.0 SÍ trae el código SABR

Verificado con `dexdump` sobre el APK entregado
(`~/workspace/musica-eminem/build-1.2.0/Eminem-Music-1.1/app-foss-release.apk`,
MD5 `0300520b35057d9a6d210870a001a423`): las clases
`com.diego.mmc.playback.sabr.SabrInputStream`,
`SeekableMediaDataSource` y `SabrPlaybackChunksKt` están presentes
(4.470 referencias a "sabr" en el dex). El build de GitHub Actions
(run 47529955318, commit `00341d2`) terminó en éxito. **Descartado: que el
APK fuera el viejo o que el build no incluyera el port.**

### 1.2 El cableado SABR en la app es correcto (revisado línea por línea)

- `InnerTubeXPlayer.kt`: `allowSabr = true`, se quitó el `check` que
  rechazaba el bootstrap, `PlaybackData.sabrBootstrap` viaja hasta el
  reproductor. Correcto.
- `MusicService.createDataSourceFactory` (resolver): si hay bootstrap,
  crea el `SabrInputStream`, lo registra por mediaId y devuelve
  `dataSpec.withUri(sabr://<videoId>)` sin pasar por `songUrlCache`.
  Correcto. `dataSpec.key` es el mediaId (= videoId, igual que en el
  camino directo que M Music usa), y la autoridad de la URI `sabr://` es
  el videoId, así que la búsqueda en el registro coincide.
- `createSabrAwareDataSourceFactory`: en `open()`, si el esquema es
  `sabr`, busca el stream por `uri.authority` y delega en
  `SeekableMediaDataSource`; si no, delega en la caché normal. Correcto.
- `SabrInputStream`: `startImmediately` por defecto `true` y
  `createSabrStream` no lo cambia, así que el productor arranca al
  crearse. El `readAtMediaPosition` espera hasta 15 s (startup timeout)
  y luego falla con `SocketTimeoutException` — si los chunks no llegaran,
  ExoPlayer daría error, no silencio infinito.
- `SeekableMediaDataSource.open()`: `seekToMediaPosition(position)` +
  `bytesRemaining` desde `mediaSize`. Correcto.
- `sabrAudioPlaybackChunks`: envuelve `SabrAudioStream.chunks()` tal
  cual upstream, con `tokenSupplier = null` (los benchmarks de
  `WEB_REMIX_SABR` pasaron sin poToken).

**Conclusión parcial: el transporte SABR no tiene un defecto visible en
el código. El problema está ANTES: en qué stream devuelve el extractor.**

### 1.3 La cadena de reproducción es idéntica a M Music (que SÍ suena)

Diff de `MusicService.kt` entre Eminem Music y M Music 1.10 (sin las
líneas SABR): solo difieren la radio de Eminem (`EminemRadio` /
`filterEminem`, filtrado de contenido) — la factoría de DataSource, la
factoría de MediaSource (extractores Matroska/FragmentedMp4/Mp4), los
renderers y el audio sink son los mismos. **Descartado: un bug en el
reproductor o en el audio de Eminem.**

### 1.4 M Music usa innertubex v0.5.2 y Eminem v0.13.2 — pero NO es la versión

M Music 1.10 (`libs.versions.toml`: innertubex `v0.5.2`) suena; Eminem
1.1.2/1.2.0 (`v0.13.2`) no suena. Pero Eminem 1.1.1 usaba v0.5.2 y TAMBIÉN
era muda, así que la versión de la librería por sí sola no explica la
diferencia. Lo que sí cambia entre v0.5.2 y v0.13.2 es el catálogo de
clientes y la estrategia de selección — y eso es donde está el problema
(ver §2). El estado por aplicación (cookies, visitorData, poToken) también
puede influir, pero no se puede verificar sin el log del teléfono.

## 2. Causa raíz: el extractor devuelve lo directo (muerto) y nunca llega a SABR

### 2.1 El orden de clientes: directo primero, SABR después, progresivo al final

En innertubex 0.13.2, `ContentAwareFallbackStrategy.selectClients`
(ordenación para `PlaybackTransportPreference.AUTO`, el valor por defecto):

| Grupo | Puntuación | Clientes |
|---|---|---|
| Directo | 1 | VISIONOS (100), ANDROID_VR_1_43_32 (82), TVHTML5 (75), TVHTML5_SAMSUNG (72), WEB_REMIX (70), TVHTML5_DOWNGRADED (70), WEB_EMBEDDED_PLAYER (65), … (más de una docena) |
| SABR | 2 | VISIONOS_SABR (78), WEB_REMIX_SABR (52), WEB_SABR (44), ANDROID_SABR (30), MWEB_SABR, IOS_SABR… |
| Progresivo | 3 | IOS_PRODUCER (último respaldo) |

Dentro de cada grupo, orden por `score` descendente. El comentario del
código lo dice explícito: *"Tokenless gated SABR stops at ~50s with
ATTESTATION_REQUIRED (live 2026-10-21); keep token-backed direct audio
first."*

El extractor (`InnerTubeExtractor.extractWithPreparedCipher`) pide las
respuestas de reproductor de todos los clientes candidatos en un lote
(`PlayerClientDirector.fetchPlayerResponses`) y luego itera las respuestas
jugables **en ese orden**: el primer cliente que devuelve un stream se lo
queda (`return ExtractedStream(...)`).

### 2.2 La URL directa NO se valida

Para un cliente directo (p. ej. WEB_REMIX), el extractor elige el mejor
formato de audio con URL y lo devuelve. La única validación posible sería
la sonda de longitud de contenido (Range `bytes=0-0`), pero solo corre
cuando `requireBoundedRange` es verdadero — y
`requiresBoundedMediaRange(clientName)` solo es verdadero para
`ANDROID_VR`, `IOS` y `TVHTML5_SIMPLY`. **Para WEB_REMIX es falso: la
sonda se salta entera** (`resolveAudioAndVideoContentLengths` devuelve lo
conocido sin pedir nada). El extractor devuelve la URL directa sin haber
comprobado jamás que sirva audio.

WEB_REMIX además exige poToken GVS (`gvs = webGvsRequired`, WebView
BotGuard) para que el CDN entregue el audio. Si ese token falla o YouTube
lo rechaza, la URL existe pero el CDN no sirve nada — exactamente el
síntoma de la 1.1.2 y de la 1.2.0.

### 2.3 Los reintentos no alcanzan a SABR

Cuando la URL directa muere en reproducción (403), `onPlayerError` la
clasifica como error de URL expirada → `handleExpiredUrlError` →
`refreshStreamAndRetry`: marca ESE cliente como fallido **solo para esa
canción** (`markStreamClientFailed(mediaId, client)`, TTL 5 min) y
re-prepara el reproductor. En la re-extracción, ese cliente queda
excluido y el extractor prueba el siguiente directo. Pero:

- Hay más de una docena de clientes directos por delante de SABR.
- `MAX_RETRY_PER_SONG = 3`: cada canción solo reintenta 3 veces,
  excluyendo un cliente por fallo.
- Cada canción nueva empieza de cero (la exclusión es por videoId).

Resultado: cada canción quema sus 3 reintentos en URLs directas muertas
y se marca como fallida antes de que SABR aparezca jamás en la lista.
**El transporte SABR de la 1.2.0 es correcto pero inalcanzable.**

### 2.4 Por qué no es (solo) un fallo de los chunks SABR

Si el extractor llegara a devolver SABR y los chunks fallaran, el
`SabrInputStream` daría error a los 15 s y ExoPlayer saltaría — pero
Diego oiría al menos el intento o los primeros segundos si el servidor
entregara algo. Además, el comentario de upstream ("SABR sin token se
para a los ~50 s") implica que sin token SABR **sí suena al principio**.
Diego no oye nada en absoluto, lo que encaja con que SABR nunca se
intenta (causa §2.1–2.3), no con que falle a mitad.

Queda como riesgo secundario (ver §5): si al llegar a SABR los chunks
fallan de inmediato (p. ej. `ATTESTATION_REQUIRED` desde el primer
segmento), haría falta conectar el `tokenSupplier` al `PoTokenGenerator`
de la app. El log del teléfono lo diría.

## 3. La corrección (1.2.1)

**Una línea en `InnerTubeXPlayer.playerResponseForPlayback`:**

```kotlin
val hints =
    contentHints.copy(
        isUploaded = ...,
        // SABR 1.2.1: pedir SABR PRIMERO (sabrFirst).
        sabrFirst = true,
    ).withStreamCapabilities(...)
```

Cómo funciona (verificado en el código de innertubex 0.13.2):

- `ContentHints` tiene el campo `sabrFirst: Boolean = false` y `copy()`
  lo acepta como parámetro nombrado; `withStreamCapabilities()` llama a
  `copy()` y conserva `sabrFirst` (solo cambia los flags `allow*`).
- `PlayerClientDirector.fetchPlayerResponses`: si `hints.sabrFirst ||
  hints.wantVideo`, pone `transportPreference =
  PlaybackTransportPreference.SABR`.
- Con preferencia SABR, la estrategia ordena: SABR (0) → directo (1) →
  progresivo (2). El extractor prueba primero WEB_REMIX_SABR (y demás
  SABR); si un cliente SABR devuelve respuesta, el bootstrap viaja al
  transporte SABR de la 1.2.0 y suena.
- Si NINGÚN cliente SABR devuelve stream en la extracción, cae a lo
  directo y al progresivo exactamente como hoy: el cambio no empeora
  ningún caso que hoy funcione.

También se sube la versión: `versionCode 7 → 8`, `versionName "1.2.0" →
"1.2.1"`.

**Rama:** `sabr-playback` (misma rama de la 1.2.0). Commit con el cambio.
Build por GitHub Actions (`workflow_dispatch` sobre `sabr-playback`, el
push a la rama no dispara el workflow — solo `main`).

## 4. Qué probar en el teléfono de Diego (1.2.1)

1. Una canción suelta: ¿suena? (Si suena, la causa era §2 y está
   arreglada.)
2. Álbum entero y radio, sin cuenta (su preferencia).
3. Seek, segundo plano con pantalla apagada, canción larga (>5 min, por
   la regla de los 80 s del token SABR).
4. Si se corta a los ~50 s o no suena nada: pedirle el log de diagnóstico
   (la 1.2.1 hereda el registro de la 1.1.4, log en Descargas). Las líneas
   a buscar: `SABR stream selected` (extractor) y `RESOLVED STREAM SABR`
   (MusicService). Si aparece `direct stream selected` en vez de SABR,
   el `sabrFirst` no surtió efecto; si aparece `SABR stream selected`
   pero no suena, el fallo está en los chunks (ver §5).

## 5. Seguimientos (no en esta corrección)

- **Conectar el `tokenSupplier` al `PoTokenGenerator`** de la app en
  `createSabrStream` (hoy es `null`): si el servidor SABR exige
  atestación a mitad de tema, el stream muere. Es el arreglo del corte
  de ~50 s. Solo si la prueba lo pide.
- **Ticker de posición de 1 s** (`updatePlaybackPosition`) si en red
  lenta la música se entrecorta (SABR-PORT-PLAN.md §2.2).
- **M Music**: el mismo cambio (`sabrFirst = true`) se porta cuando
  Eminem 1.2.1 esté verificado en el teléfono (plan §7 del
  SABR-PORT-PLAN). M Music hoy SÍ suena con lo directo, así que no tiene
  prisa; pero el cambio lo deja a salvo si YouTube apaga lo directo.
- **El log del teléfono sigue siendo la evidencia decisiva** para
  distinguir "el extractor no devuelve SABR" de "SABR devuelve pero los
  chunks fallan". Si la 1.2.1 no suena, pedir el log ANTES de más cambios.

## 6. Fuentes

- `INVESTIGACION-SABR-2026-12-03.md` (causa 1.1.2 + plan SABR).
- `SABR-PORT-PLAN.md` (port SABR 1.2.0, §1–§3).
- innertubex 0.13.2 (copia local en
  `investigacion-sabr/MetrolistGroup-innertubex-2351428/`):
  `extraction/InnerTubeExtractor.kt` (líneas ~1179–1330: iteración de
  clientes y selección SABR/directa; ~1500–1560: URL directa sin sonda;
  ~1898–1950: `resolveAudioAndVideoContentLengths`;
  ~2071: `requiresBoundedMediaRange` — solo ANDROID_VR/IOS/TVHTML5_SIMPLY),
  `extraction/ExtractionModels.kt` (`ContentHints.sabrFirst`,
  `copy()`, `withStreamCapabilities()`),
  `extraction/PlayerClientDirector.kt:151–166` (sabrFirst →
  `PlaybackTransportPreference.SABR`),
  `extraction/strategy/ContentAwareFallbackStrategy.kt` (orden:
  directo 1, SABR 2, progresivo 3; comentario del corte de ~50 s),
  `extraction/strategy/PlaybackClientCatalog.kt` (WEB_REMIX prioridad 70,
  `gvs = webGvsRequired`; WEB_REMIX_SABR prioridad 52,
  `gvs = webSabrGvsOptional`).
- App: `app/src/main/kotlin/com/diego/mmc/utils/InnerTubeXPlayer.kt`,
  `playback/MusicService.kt` (resolver ~4298–4490, `onPlayerError`
  ~3397–3490, `MAX_RETRY_PER_SONG = 3`, `refreshStreamAndRetry`
  ~3680–3735), `playback/sabr/*`, `playback/DownloadUtil.kt`.
- APK 1.2.0 verificado con `dexdump` (clases SABR presentes, 4.470
  referencias).
