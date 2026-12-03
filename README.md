# Eminem Music

Aplicación de Android dedicada **solo a Eminem**: toda su música, sus álbumes,
su radio y sus enlaces, sin nada de ningún otro artista.

- **Música**: solo Eminem, reproducida desde YouTube Music (gratis, a la
  carta, cualquier canción). Sin anuncios: la música llega directo del
  backend, no por la aplicación de YouTube Music.
- **Radio de Eminem**: estación continua que toca SOLO canciones de Eminem,
  una tras otra, sin que entre ningún otro artista.
- **Enlaces**: botones para abrir al artista en Spotify y en Deezer (la
  reproducción dentro de la aplicación es solo YouTube Music; Spotify y
  Deezer son enlaces para abrir esas aplicaciones).
- **Segundo plano**: la música sigue sonando con la pantalla apagada.
- **Descargas**: las canciones se pueden descargar al teléfono para escuchar
  sin internet.
- **Accesibilidad**: hecha para usarse con lector de pantalla (Jieshuo),
  con etiquetas claras y contenido ordenado.

Basada en [M Music](https://github.com/diegotoribio602-a11y/M-Music) /
[Metrolist](https://github.com/MetrolistGroup/Metrolist) (GPL-3.0).

## Datos del artista

- YouTube Music: `UCedvOgsKFzcK3hA5taf3KoQ`
- Spotify: `7dGJo4pcD2V6oG8kP0tJRR`
- Deezer: `13`

Ver el diseño completo en [DISENO-EMINEM-MUSIC.md](DISENO-EMINEM-MUSIC.md).

## Compilación

La compilación se hace en GitHub Actions (push a `main` o manual):
`./gradlew :app:assembleFossRelease` con `METROLIST_APPLICATION_ID`
(`com.diego.eminemmusic`) y `METROLIST_APP_NAME` (`Eminem Music`).
La llave de firma es propia de esta aplicación (`eminem-release.keystore`,
nunca se sube al repositorio) y se restaura desde los secretos del repositorio.
