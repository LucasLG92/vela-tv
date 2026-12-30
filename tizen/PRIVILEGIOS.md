# Vela para Samsung · Funciones del televisor

Estas pruebas requieren Vela instalada y firmada para el televisor. El [navegador de Samsung](https://developer.samsung.com/smarttv/develop/faq/user-interaction.html) permite revisar la interfaz, pero carece de las API del dispositivo. El modelo, la región, el idioma y el firmware pueden limitar algunas funciones.

| Pantalla | Privilegios públicos | Prueba en la TV |
| --- | --- | --- |
| Mando | `tv.inputdevice` | En **Ajustes → Mando y voz**, asigna funciones distintas a la pulsación corta y larga de un botón de color disponible. En una emisión, prueba CH+ y CH−. |
| Fuentes y cuentas | `internet` | Comprueba una fuente HTTPS autorizada y verifica que la sesión es temporal por defecto. Si activas **Recordar conexiones** en tu perfil, vuelve a abrir la app y comprueba la reconexión. Desactiva la opción y vuelve a abrir para comprobar el borrado. |
| Entradas HDMI | `tv.window` | Enciende un dispositivo, pulsa **Actualizar** y selecciona su puerto. Compara **Vista previa** con **Ver ahora**. **Atrás** cierra la imagen. |
| Antena | `tv.window` | Sintoniza un canal en Samsung y abre **Antena** en Vela. Prueba la señal y vuelve con **Atrás**. Para resintonizar o cambiar de canal usa la TV en directo de Samsung. |
| Aplicaciones | `application.info`, `appmanager.launch` | Mantén **OK** en una app o elige **Anclar**. Comprueba el acceso en la barra y su desaparición al desanclar. El acceso directo depende de que Samsung permita abrir otras apps. |
| USB | `filesystem.read`, `externalstorage` | Conecta un USB y elige **Entradas HDMI → Explorar USB**. Abre una carpeta y reproduce un vídeo compatible. Si el televisor pregunta, permite la lectura solo si deseas usarla. |
| Voz | `voicecontrol` de Samsung | Elige **Activar comandos**. Pulsa el micrófono del mando y pide al asistente que seleccione una de las cuatro opciones visibles. Prueba también el botón de búsqueda con teclado. |

## Alcance

- [SystemInfo](https://developer.samsung.com/smarttv/develop/api-references/tizen-web-device-api-references/systeminfo-api.html) distingue fuentes conectadas y desconectadas. [TVWindow](https://developer.samsung.com/smarttv/develop/api-references/tizen-web-device-api-references/tvwindow-api.html) muestra la señal elegida. Una conexión detectada no garantiza imagen. Vela no deduce marcas de consola basándose en el número de entrada.
- [Application](https://developer.samsung.com/smarttv/develop/api-references/tizen-web-device-api-references/application-api.html) permite consultar aplicaciones que el sistema expone. Vela guarda los identificadores de hasta 12 accesos por perfil. Si el sistema no ofrece la apertura, usa Smart Hub.
- [Filesystem](https://developer.samsung.com/smarttv/develop/api-references/tizen-web-device-api-references/filesystem-api.html) da acceso de lectura para navegar por unidades externas montadas. El explorador se abre a petición, sin rastrear discos en segundo plano, modificar archivos ni conservar sus rutas.
- [VoiceInteraction](https://developer.samsung.com/smarttv/develop/api-references/samsung-product-api-references/voiceinteraction-api.html) entrega órdenes reconocidas por el asistente de Samsung. Vela comparte con él los cuatro nombres de opciones de la pantalla de voz. No recibe audio del micrófono ni una transcripción libre y deja de atender órdenes al salir de esta vista.

Los privilegios de Tizen usan el prefijo `http://tizen.org/privilege/`. El de voz usa `http://developer.samsung.com/privilege/`. Consulta la [lista de privilegios web de Tizen](https://github.com/Samsung/tizen-docs/blob/master/docs/application/web/reference/security-privileges.md).
