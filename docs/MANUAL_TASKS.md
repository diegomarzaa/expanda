# Tareas manuales pendientes (requieren hardware real o cuentas externas)

Este documento enumera únicamente las tareas que no pueden automatizarse ni verificarse completamente dentro de la VM sin acceso a cuentas externas, firma de release o dispositivos físicos variados.

## 1. Verificación automática CI y pruebas en dispositivos reales

- [ ] **Ejecutar Robolectric (13 tests) y Lint en local o GitHub Actions (`ci.yml`):** `./gradlew :app:testFossDebugUnitTest :app:testPlayDebugUnitTest :app:lintFossDebug :app:lintPlayDebug` *(los tests ya compilan y los 166 tests JVM puros pasan en `foss`/`play`, pero la VM devolvió HTTP 429 de Maven Central al intentar descargar `android-all-instrumented` para Robolectric y `groovy` para Lint).*
- [ ] **Ejecutar CI de emulador / `:test-host` E2E en API 28 y API 34:** lanzar manualmente el workflow *Emulator E2E & Benchmarks* en GitHub Actions (`.github/workflows/ci-emulator.yml`) o ejecutar `./gradlew :test-host:connectedDebugAndroidTest` con Expanda instalada y su servicio de accesibilidad activado en un dispositivo de pruebas dedicado en inglés. La suite instala ejemplos y sustituye el portapapeles de prueba. Verificar también la recuperación al desactivar y reactivar el servicio.
- [ ] **Samsung One UI 8.5 / Android 16 (#6):** confirmar en dispositivo real que escribir en apps externas ya no dispara el aviso de acceso al portapapeles ni cierra el teclado IME cuando la variable `{{clipboard}}` no corresponde a la regla evaluada.
- [ ] **Obsidian mobile (#8 / Capacitor):** probar expansión y posicionamiento del cursor en Android 14+ con `FLAG_INPUT_METHOD_EDITOR` activado.
- [ ] **Xiaomi HyperOS / MIUI, Pixel (Android 14–16), Oppo/OnePlus:** comprobar guía de batería, estabilidad en segundo plano y diálogos de onboarding hasta la primera expansión real (`:hi`).
- [ ] **Prueba cruzada en apps críticas:** WhatsApp, Telegram, Gmail compose, Chrome (formularios y campos `contenteditable`), Discord y gestores de contraseñas/banca (verificar que nunca expande en contraseñas ni en apps excluidas).
- [ ] **Plugin experimental Helper IME & Image Snippets:** activar ambos en *Plugins*, habilitar *Teclado auxiliar de Expanda* en Ajustes de idioma y comprobar inserción directa de imagen PNG en Telegram/WhatsApp/Messages.
- [ ] **Sincronización bidireccional SAF:** vincular una carpeta de desktop Espanso, modificar un `.yml` fuera de la app, revocar y revincular permiso SAF para verificar el banner de recuperación sin pérdida de datos.

## 2. Publicación y distribución

- [ ] **Release Signing (`signing.properties`):** generar y compilar localmente `:app:assembleFossRelease` y `:app:bundlePlayRelease` con tus claves privadas.
- [ ] **GitHub Release & Merge:** cuando valides manualmente esta versión, hacer merge de `v0.4.0` -> `main`, crear el tag `v0.4.0` y subir los APKs firmados + notas de versión (mencionando a todos los contribuidores de `CHANGELOG.md`).
- [ ] **Google Play Console (flavor `play`):**
  - Grabar el vídeo demostrativo de uso legítimo de `AccessibilityService` (onboarding + expansión en tiempo real + rechazo de contraseñas).
  - Completar el formulario de declaración de Accesibilidad y Seguridad de datos (`0` permisos de red).
  - Subir AAB de `playRelease` y capturas/textos de `fastlane/metadata/android/`.
- [ ] **F-Droid / IzzyOnDroid / Obtainium (flavor `foss`):**
  - Abrir o actualizar la receta de compilación reproducible apuntando al flavor `fossRelease` (sin `dependenciesInfo` ni Google Play Services).
  - Actualizar `fastlane/` y capturas en `docs/media/` reflejando las 5 pestañas nuevas (`Snippets`, `Portapapeles`, `Acciones`, `Plugins`, `Ajustes`).

## 3. Crecimiento orgánico y comunidad (cuando decidas promocionar)

- [ ] Revisar y cerrar issues/PRs resueltos en `0.4.0` (`#3`, `#6`, `#8`, `#11`, `#12`, `#15`, `#16`, `#17`, `#18`) agradeciendo explícitamente a `@sdjc84`, `@Crunchbits`, `@Narendraparidwal`, `@barccelo`, `@andersoal`, `@tamim282`, `@k3b`, `@hlecuanda`, `@taufanpr`, `@ahips` y `@MitchSchwartz`.
- [ ] Actualizar capturas y GIFs de portada del `README.md` y Store mostrando el catálogo de recetas, el Diagnostic Playground y la pestaña Plugins.
- [ ] Preparar publicaciones de lanzamiento en comunidades relevantes (`r/fossdroid`, `r/androidapps`, `r/espanso`, `r/ObsidianMD`, Hacker News / Lemmy / Obtainium) destacando: *100% offline, compatible con Espanso YAML, arquitectura modular de plugins y código abierto GPLv3*.
