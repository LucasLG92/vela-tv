# Vela para televisores Samsung · 0.6.3-beta.1

Explora la guía, los ajustes, las aplicaciones y las entradas HDMI desde la barra lateral. Películas y Series muestran las últimas incorporaciones.

[Read in English](README.md) · [Pruebas y permisos del televisor](PRIVILEGIOS.md) · [Créditos de las imágenes y el vídeo](web/media/credits.txt) · [Licencia de Inter](web/media/OFL.txt)

Pasa de tu biblioteca a la guía de televisión o a una entrada HDMI con el mando. **Completa** reúne Plex, Jellyfin y TV en directo. **Lite** da prioridad a las entradas, la antena y las aplicaciones. Puedes cambiar de modo en **Ajustes → Sistema → Modo de Vela**.

**Beta para Samsung** con la familia Q80B y Tizen 6.5 como referencia. Vela se abre desde Smart Hub y el botón Inicio sigue a cargo del sistema. Esta edición usa un WGT firmado y se instala y actualiza por separado de la APK de Android. Falta validar la vinculación de cuentas, AVPlay, los controles de hardware y el consumo de memoria en una Q80B real.

[Configurar las actualizaciones automáticas en Windows](#actualizaciones-desde-github)

## Inicio en Samsung

Ve a **Ajustes → Sistema → Inicio en Samsung** en Vela. **Al abrir Vela** permite elegir una sección fija o recuperar la última sección de ese perfil. El acceso a **Última sección** guarda solo el identificador de la pantalla. Las búsquedas, los ajustes y los formularios quedan fuera. **Al volver a Vela** permite continuar donde estabas o volver a la pantalla de arranque. Pulsa **Probar inicio** y luego **Atrás** para volver a los ajustes.

### Al encender tu Q80B

1. En el menú de Samsung, abre **Todos los ajustes → General y privacidad → Opción de pantalla Inicio** y activa **Ejecutar automáticamente la última aplicación**. Los nombres pueden cambiar con el firmware. [Instrucciones de Samsung](https://www.samsung.com/es/support/tv-audio-video/como-activar-o-desactivar-el-smart-hub/).
2. Abre Vela, déjala en primer plano, apaga la TV con el mando y vuelve a encenderla. [Samsung advierte que depende de la aplicación](https://www.samsung.com/au/support/tv-audio-video/use-autorun-start-screen-options-on-your-samsung-tv/). No está confirmado para esta beta instalada en modo desarrollador.
3. En **Apps**, busca los ajustes de **Vela Beta**. Si aparece **Añadir a Inicio**, elígelo. Si está disponible, utiliza **Mover** para colocar el acceso primero. El botón Inicio del mando sigue abriendo Smart Hub. Vela no puede sustituirlo.

### Apertura opcional desde el portátil

Si ya tenías una versión anterior, extrae el ZIP de la 0.6.3 y usa la opción **2** de `Actualizar-Samsung.cmd` para renovar el asistente de Windows. La actualización del WGT solo cambia la aplicación de TV. Para instalar por primera vez utiliza la opción **1** una vez completados los pasos de certificados.

| Opción | Función |
| --- | --- |
| 7 | Solicita abrir Vela en la Samsung configurada. |
| 8 | Activa una tarea opcional que comprueba la conexión de desarrollo una vez por minuto. Tras dos comprobaciones consecutivas sin respuesta, intenta abrir Vela una sola vez cuando la conexión vuelve. |
| 9 | Desactiva la apertura automática y conserva las actualizaciones. |

El portátil tiene que estar encendido, con sesión iniciada y conectado a la misma red. Hace falta que la tele autorice ese portátil en modo desarrollador. **La conexión no indica con certeza que la tele se haya encendido.** Un corte de red puede abrir Vela sobre otra app. Un apagado breve o un televisor que mantiene la conexión durante el reposo pueden pasar inadvertidos. No se envía ninguna orden de encendido. Empieza por probar la opción de Samsung y utiliza la del portátil solo si la necesitas.

## Qué probar en la beta 0.6.3

- **Organizar la barra lateral.** Entra en **Ajustes → Inicio y aspecto → Barra lateral**. Mantén OK, mueve la sección con las flechas y confirma con OK. Pulsa derecha para ocultar o mostrar una sección. Revisa los iconos y elige **Guardar cambios** o **Cancelar**. Cada perfil guarda por separado el orden de Completa y Lite. Inicio y Ajustes permanecen fijos. Puedes mover Aplicaciones, que siempre queda accesible.
- **Elegir cómo ver los HDMI.** En **Inicio y aspecto → Vista de HDMI**, elige **Tarjetas**, **Monitor** o **Cine**. Puedes recorrer los puertos sin cambiar la señal. Si hay conexión, el icono puede reflejar el nombre que le des al dispositivo. La vista previa y el cambio de entrada dependen de los permisos de Samsung.
- **Buscar en varias fuentes.** Usa los filtros sobre los seis resultados para ver películas, series, canales, apps o entradas HDMI disponibles. Prueba con un número de puerto o un nombre personalizado. La selección se mantiene aunque la biblioteca tarde en responder.
- **Configurar el salvapantallas.** En **Ajustes → Widgets → Fondo del salvapantallas**, elige arte de muestra o reloj oscuro. En Completa puedes activar las imágenes de tu biblioteca ya cargada. Pulsa **Vista previa** para comprobarlo. Si hay previsión disponible, verás el tiempo. Invitado y Lite solo ofrecen fondos públicos u oscuros.
- **Encontrar tus apps ancladas.** En Aplicaciones, las favoritas siguen el orden de la barra y se identifican con una estrella.

### Inicio, biblioteca y televisión

- **Navegar por Inicio.** Baja a los carteles. El título, los datos y la sinopsis cambian con la selección. Al volver a una fila se recupera su último cartel. En la aplicación instalada, **Play** inicia la película o episodio compatible y **OK** abre la ficha. En la barra lateral, detente en Películas o Series para ver una selección de tu biblioteca con las imágenes disponibles.
- **Explorar la biblioteca.** Películas y Series muestran hasta siete carteles a la vez. Pulsa arriba para acceder a las opciones y vuelve con abajo. En el navegador puedes probar Películas con los cortos de muestra sin conectar una cuenta.
- **Ajustar la tele.** Muévete por las categorías de la izquierda y pulsa derecha para entrar en las opciones. En **Fuentes y cuentas → TV en directo** elige la miniatura de Guía o Lista. En **Inicio y aspecto → Intensidad del fondo** elige el nivel de imagen que te resulte más cómodo.
- **Usar los widgets.** Configura un **Acceso rápido** en **Ajustes → Widgets**. En Inicio pulsa arriba desde la cabecera. Con una ciudad configurada puedes abrir la previsión de tres días. Cuando tengas un aviso o un cambio programado, el widget del próximo programa te lleva a su horario sin comenzar la reproducción.
- **Buscar una emisión.** En **TV en directo → Qué ver** puedes recorrer seis programas por página. Alterna Ahora, Esta noche y A continuación o filtra por género según la información de la guía.
- **Cambiar de canal.** Durante un directo, pulsa arriba o abajo o escribe la posición en la lista si el mando tiene números. **OK** confirma el cambio. **Atrás** cancela la selección. Con la información visible, mantén OK para cambiar el favorito. En una señal real, OK muestra u oculta la información y Atrás la cierra antes de salir. En el vídeo de muestra, OK pausa y reanuda.

### Otros controles

- **Personalizar Inicio.** En la barra lateral, mantén OK sobre Inicio. En Lite también funciona sobre Entradas HDMI. Mantén OK en una fila, muévela con las flechas y confirma con OK. Pulsa derecha para ver sus opciones. Baja hasta **Guardar cambios** o **Cancelar**. Atrás deshace el movimiento en curso.
- **Elegir contenido.** En la pestaña **Contenido** puedes unir o separar Plex y Jellyfin en Seguir viendo. Las filas **Ahora en TV** y **Esta noche** necesitan una fuente activa con programación. La vista previa muestra las filas disponibles en ese momento.
- **Volver a una serie.** Con una biblioteca conectada y un formato compatible, pulsa OK sobre **Continuar** para reanudar desde la cabecera. Mantén OK para abrir la ficha o marcar el título como visto. Al acabar un episodio desde su ficha, Vela ofrece el siguiente si el servidor confirma la secuencia.
- **Televisión.** Elige guía o lista en **Ajustes → Fuentes y cuentas → TV en directo**. Al actualizar la misma fuente, Vela conserva la selección si el canal sigue disponible. El reproductor limita los reintentos de una señal bloqueada y recuerda durante la sesión qué alternativa funcionó.
- **Probar sin cuentas.** Reproduce varios segundos de la muestra y pulsa Atrás. Verás el progreso en Inicio y podrás probar el editor. Los canales de la guía de muestra son ficticios.

## Probar sin instalar

Extrae **Vela-Samsung-0.6.3-beta.1.zip** o abre la carpeta `tizen/` del repositorio. Ejecuta los comandos desde la carpeta que contiene `preview.py`.

1. En un PC, abre `web/index.html`. Las flechas, Intro y Escape hacen de mando. El idioma se cambia en **Ajustes → Sistema → Idioma**.
2. Para verlo en la tele, conecta un PC Windows con Python 3.12 y el televisor a la misma red doméstica de confianza. Abre `Probar-Samsung.cmd`, pulsa **S** y escribe en Samsung Internet la dirección completa que aparece en el PC. Si el navegador se queda con las flechas, usa el puntero.
3. Elige **Reproducir prueba**. Pausa y reanuda el fragmento de *Sintel* de 40 segundos sin sonido. En **TV en directo** puedes recorrer una guía con horarios simulados. Solo *Sintel* incluye vídeo. Ábrelo en la guía y pulsa derecha para comprobar el panel de canales.
4. Pulsa Ctrl+C en el PC para dejar de compartir. La prueba termina automáticamente a los 30 minutos. Mantén la dirección en privado. Deja el cortafuegos y el router con su configuración habitual.

En el navegador utiliza solo enlaces HTTPS públicos sin claves ni datos personales. La vista previa se comparte por HTTP en tu red. Las reglas de acceso del servidor y los formatos compatibles pueden limitar la reproducción. Las funciones propias del televisor requieren instalar Vela.

## Instalar en el televisor

1. Prepara la CLI de Tizen, Samsung TV Extension y Samsung Certificate Extension. Sigue [las instrucciones de Samsung](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html) para activar el modo de desarrollador, conectar con Device Manager y autorizar la instalación.
2. Crea un [perfil de certificados Samsung TV](https://developer.samsung.com/smarttv/develop/getting-started/setting-up-sdk/creating-certificates.html) de nivel público. Incluye el DUID de la TV en el certificado de distribuidor. Mantén en privado el DUID, las claves y las contraseñas.
3. Sustituye los nombres del ejemplo por tu perfil de certificados y el destino de Device Manager. Este comando firma, instala y abre Vela en ese televisor.

```powershell
python -B install.py --profile "MiPerfil" --target MI_TV
```

Si hace falta, añade `--tizen "ruta a tizen.bat"`. Para solo firmar, ejecuta `python -B package.py --profile "MiPerfil"`. Sin perfil, el WGT de `out/` sirve únicamente para inspección. Para actualizar, repite la instalación desde la versión nueva con el mismo certificado de autor.

## Actualizaciones desde GitHub

En **Ajustes → Sistema → Actualizaciones**, pulsa **Comprobar ahora** para ver la versión disponible y las novedades de las tres últimas betas. La aplicación instalada consulta GitHub una vez al día mientras Vela está abierta y en reposo. En el navegador la opción empieza desactivada. **Comprobación diaria** controla los avisos en la tele. La tarea de instalación se controla en Windows.

### Configuración inicial en Windows

1. Extrae el ZIP, instala Python 3.12 y completa los pasos de Tizen Studio y certificados anteriores. Espera a que termine cualquier actualización de firmware de Samsung. Mantén el modo desarrollador y el permiso de instalación para ese PC.
2. Abre **Actualizar-Samsung.cmd**. La opción **1** firma e instala el kit local y activa el asistente. Si ya tienes Vela en la tele, la opción **2** registra la versión instalada sin reinstalarla. Indica la IP privada **de la TV**, el nombre del perfil de certificados del PC y, en la opción 2, la versión que muestra Vela. No escribas la contraseña en el asistente.
3. Pulsa **3** para comprobar e instalar ahora o espera a que se ejecute la tarea. Con **4** consultas el estado y con **5** desactivas la tarea y borras la configuración del televisor en el PC. La opción **6** comprueba la descarga pública sin conectar con la TV.

La tarea de Windows se ejecuta al iniciar sesión y cada cuatro horas, con la sesión abierta y conexión de red. El PC y la TV deben estar encendidos en la misma red para instalar. Si la TV no responde, se reintentará en otro ciclo. La instalación puede interrumpir Vela. El asistente no abre la app por su cuenta. Si cambia la IP o actualizas manualmente, vuelve a usar la opción 2 con los datos actuales.

El asistente conserva una copia local en `%LOCALAPPDATA%\VelaSamsung`, con la dirección, el destino, el nombre del perfil, las rutas de las herramientas y la última versión confirmada o declarada. Los certificados y contraseñas siguen en Tizen Studio. **Conserva el mismo certificado de autor**. El asistente descarga solo el WGT de Samsung, valida SHA-256, versión, identidad y permisos, y firma en el PC. Los archivos temporales se eliminan al terminar. Si una beta cambia el manifiesto o se actualiza el asistente, revisa el nuevo kit manualmente.

Si tu SDK está en otra carpeta, ejecuta `python -I -B updater.py setup --help` para indicar las rutas con `--tizen` y `--sdb`. El comando `python -I -B updater.py verify` realiza la prueba sin instalación.

## Manejo con el mando

| Pantalla | Qué puedes hacer |
| --- | --- |
| Inicio | Ordena, renombra u oculta filas en **Ajustes → Inicio y aspecto → Organizar filas**. Cambia de perfil, ajusta el contraste y el movimiento o asigna pulsaciones cortas y largas a los botones de color disponibles. |
| Biblioteca | Vincula Plex con un código o conecta Jellyfin por HTTPS. Explora películas y series, aplica filtros y reanuda títulos. Mantén OK sobre un título de Seguir viendo para marcarlo como visto. La reproducción requiere AVPlay y un formato compatible en reproducción directa. |
| TV en directo | Conecta una lista M3U o Xtream autorizada por HTTPS y, si quieres, una guía XMLTV. La guía muestra seis canales y tres horas. Pulsa izquierda desde el primer programa disponible para ver las categorías. Mantén OK para editar favoritos, ocultar canales o corregir la programación. |
| Guía | En **Qué ver** consulta las emisiones actuales y las de esta noche. Elige un programa futuro para crear un aviso o programar un cambio de canal con una lista real. Deja Vela en primer plano, en Inicio o TV en directo. Si no puede cambiar de canal, puede mostrar un aviso. |
| Reproductor | Pulsa derecha para ver canales, favoritos y recientes. Ahí puedes mantener OK para añadir o quitar un favorito. Con la información visible, pulsa izquierda para acceder al audio, subtítulos y formato. El diferido y el retroceso dependen de la fuente. |
| Dispositivos | Abre la señal de antena sintonizada, previsualiza HDMI, explora vídeos de USB o ancla hasta 12 aplicaciones en la barra lateral. Para cambiar o resintonizar los canales de antena usa la TV en directo de Samsung. Las funciones varían según el firmware y la región. |

## Conexiones y límites

Las sesiones son temporales por defecto. En el modo Completa de la aplicación instalada, **Ajustes → Fuentes y cuentas → Recordar conexiones** permite recuperar las sesiones de biblioteca y la última fuente de TV de ese perfil. Esto incluye los tokens de acceso y las credenciales necesarias de la lista. Vela cifra los registros de IndexedDB mediante Web Crypto con una clave local del perfil. **Los perfiles no tienen PIN.** Cualquier persona que entre al perfil puede usar las conexiones guardadas. Desactiva la opción para borrarlas. Si falla el borrado, selecciona **Borrar conexiones** para reintentarlo. El invitado y el navegador no pueden recordarlas. Si el almacenamiento no está disponible o caduca una sesión, vuelve a conectar manualmente.

Las preferencias y favoritos se guardan en la tele cuando es posible. El tiempo es opcional y consulta la ciudad elegida en [Open-Meteo](https://open-meteo.com/). Vela no incluye suscripciones ni canales de pago. Esta beta usa un solo reproductor, admite hasta 4.000 canales y 24.000 emisiones, y no importa la guía del sintonizador Samsung. Quedan fuera la grabación local, la multivista simultánea, la sincronización entre televisores, el panel móvil por QR y el actualizador de Android.

## Ejecutar las pruebas

Desde `tizen/` en el repositorio, utiliza Python 3.12 y Node.js 24. Las dependencias se instalan en una carpeta temporal del PC de desarrollo. Si editas las traducciones, regenera los recursos con `python -B locales.py`.

```powershell
$deps = Join-Path ([System.IO.Path]::GetTempPath()) ([System.Guid]::NewGuid().ToString())
npm install --prefix "$deps" --no-audit --no-fund --ignore-scripts jsdom@26.1.0 fake-indexeddb@6.2.4
$env:NODE_PATH = Join-Path $deps 'node_modules'
node --test tests/*.test.js
python -B -m unittest discover -s tests
python -B package.py
```

Las pruebas automáticas simulan servicios y API del televisor. Comprueba por separado en la TV la firma, instalación, reproducción real y selección de entradas.
