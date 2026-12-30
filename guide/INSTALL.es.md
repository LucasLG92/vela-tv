# Instalar y actualizar Vela

**Samsung TV** · [Prueba la beta de Vela para Tizen](../tizen/LEEME.md). Esta guía cubre Android TV y Google TV.

[Descargar la APK](https://github.com/LucasLG92/vela-tv/releases/tag/v3.0.13) · [Funciones](FEATURES.es.md) · [Capturas](../gallery/README.md) · [English](INSTALL.md)

Usa la misma APK para los dos modos. En Android TV o Google TV con Android 11 o posterior puedes elegir **Completa** o **Lite**. Los equipos con Android 8, 9 o 10 admiten Lite.

## Primera instalación

1. En [GitHub Releases](https://github.com/LucasLG92/vela-tv/releases), abre la versión de Vela que quieras instalar. En **Assets**, descarga el archivo `Vela-<versión>.apk`.
2. Pasa el archivo a la televisión y ábrelo con un gestor de archivos. Si Android lo pide, concede al gestor permiso para instalar esa aplicación.
3. Elige el modo y la distribución de Inicio. Prueba la navegación con el mando antes de cambiar el inicio predeterminado.
4. Si necesitas cambiar el idioma de Vela, entra en **Ajustes → Apariencia → Idioma**.

## Qué configurar primero

- **Biblioteca**. En el modo completo, abre Cuentas para vincular Plex o Jellyfin. Para reproducir los títulos, instala también la aplicación correspondiente.
- **Televisión**. En el modo completo, entra en **Ajustes → Televisión → Listas y ajustes**. En Lite, sintoniza primero la antena desde el televisor. El acceso a los canales depende del fabricante.
- **HDMI**. Conecta el dispositivo al televisor. Si instalas Vela en un reproductor externo, Android no le da acceso al sintonizador ni a los puertos de la pantalla.
- **Inicio**. Mantén pulsado **OK** en Inicio, o en HDMI si usas Lite, para ordenar las secciones. Guarda los cambios antes de salir.

## Elegir Vela como inicio y volver al original

En **Ajustes → Sistema → Pantalla de inicio**, elige Vela. Algunos equipos piden autorizar la conexión local de depuración. Comprueba que puedes volver a **Original** desde el mismo apartado. Las funciones del botón de inicio dependen del fabricante.

## Actualizar

Abre **Ajustes → Actualizaciones**. En **Completa**, pulsa **Buscar ahora**. Completa y Lite comparten la preferencia de versiones preliminares. Desactívala para recibir solo actualizaciones estables. En **Lite**, pulsa **Buscar actualización**. Vela puede descargar la APK automáticamente y la verifica antes de instalarla. Android puede pedir permiso y confirmación para instalarla. Los dos modos reciben la misma actualización.

Si todavía usas la aplicación Lite independiente, conserva esa instalación hasta haber importado el perfil y comprobado el nuevo Inicio. [Migrar desde Lite](UNIFIED.md#moving-from-the-old-standalone-lite-app).

[Ver capturas](../gallery/README.md) · [Novedades de Vela 3.0.13](releases/3.0.13.md) · [Historial de versiones](../CHANGELOG.md)
