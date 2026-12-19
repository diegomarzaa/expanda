# Tareas manuales pendientes (requieren hardware real o cuentas externas)

Este documento enumera únicamente las tareas que no pueden automatizarse ni verificarse completamente dentro de la VM sin acceso a cuentas externas, firma de release o dispositivos físicos variados.

## 1. Verificación automática CI y pruebas en dispositivos reales

- [ ] Confirmar Fast CI en main y E2E en los emuladores API 28 y 34 con Expanda Dev y los ejemplos de `test-host/fixtures/base.yml`.
- [ ] Probar la actualización desde 0.3.2 y 0.4.0-beta en un dispositivo de prueba. Verificar los snippets guardados, el servicio de accesibilidad y la navegación entre pestañas.
- [ ] Probar cadenas, scripts con y sin soporte de WebView, importación de acciones y deshacer.
- [ ] **Samsung One UI 8.5 / Android 16 (#6):** confirmar en dispositivo real que escribir en apps externas ya no dispara el aviso de acceso al portapapeles ni cierra el teclado IME cuando la variable `{{clipboard}}` no corresponde a la regla evaluada.
- [ ] **Obsidian mobile (#8 / Capacitor):** probar expansión y posicionamiento del cursor en Android 14+ con `FLAG_INPUT_METHOD_EDITOR` activado.
- [ ] **Xiaomi HyperOS / MIUI, Pixel (Android 14–16), Oppo/OnePlus:** comprobar guía de batería, estabilidad en segundo plano y diálogos de onboarding hasta la primera expansión real (`;hello`).
- [ ] **Prueba cruzada en apps críticas:** WhatsApp, Telegram, Gmail compose, Chrome (formularios y campos `contenteditable`), Discord y gestores de contraseñas/banca (verificar que nunca expande en contraseñas ni en apps excluidas).
- [ ] Probar el plugin experimental de imágenes en aplicaciones compatibles.
- [ ] **Sincronización bidireccional SAF:** vincular una carpeta de desktop Espanso, modificar un `.yml` fuera de la app, revocar y revincular permiso SAF para verificar el banner de recuperación sin pérdida de datos.

## 2. Publicación y distribución

- [ ] Generar y validar el AAB firmado con `:app:bundlePlayRelease` antes de distribuir por Google Play.
- [ ] Publicar la estable después de validar la beta, con un código de versión superior a 9.
- [ ] **Google Play Console (flavor `play`):**
  - Grabar el vídeo demostrativo de uso legítimo de `AccessibilityService` (onboarding + expansión en tiempo real + rechazo de contraseñas).
  - Completar el formulario de declaración de Accesibilidad y Seguridad de datos (`0` permisos de red).
  - Subir AAB de `playRelease` y capturas/textos de `fastlane/metadata/android/`.
- [ ] **F-Droid / IzzyOnDroid / Obtainium (flavor `foss`):**
  - Abrir o actualizar la receta de compilación reproducible apuntando al flavor `fossRelease` (sin `dependenciesInfo` ni Google Play Services).
  - Actualizar `fastlane/` y capturas en `docs/media/` reflejando las 4 pestañas (`Snippets`, `Acciones`, `Plugins`, `Ajustes`).

## 3. Crecimiento orgánico y comunidad (cuando decidas promocionar)

- [ ] Revisar y cerrar issues/PRs resueltos en la serie 0.4 (`#3`, `#6`, `#8`, `#11`, `#12`, `#15`, `#16`, `#17`, `#18`) agradeciendo explícitamente a `@sdjc84`, `@Crunchbits`, `@Narendraparidwal`, `@barccelo`, `@andersoal`, `@tamim282`, `@k3b`, `@hlecuanda`, `@taufanpr`, `@ahips` y `@MitchSchwartz`.
- [ ] Actualizar capturas y GIFs de portada del `README.md` y Store mostrando los paquetes de snippets, el Diagnostic Playground y la pestaña Plugins.
- [ ] Preparar publicaciones de lanzamiento en comunidades relevantes (`r/fossdroid`, `r/androidapps`, `r/espanso`, `r/ObsidianMD`, Hacker News / Lemmy / Obtainium) destacando: *100% offline, compatible con Espanso YAML, arquitectura modular de plugins y código abierto GPLv3*.
