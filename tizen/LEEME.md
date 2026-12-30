# Vela para televisores Samsung · 0.3.0-beta.1

[Read in English](README.md) · [Pruebas y permisos del televisor](PRIVILEGIOS.md) · [Créditos de las imágenes y el vídeo](web/media/credits.txt) · [Licencia de Inter](web/media/OFL.txt)

Pasa de tu biblioteca a la guía de televisión o a una entrada HDMI con el mando. **Completa** reúne Plex, Jellyfin y TV en directo. **Lite** da prioridad a las entradas, la antena y las aplicaciones. Puedes cambiar de modo en **Ajustes → Sistema → Modo de Vela**.

**Beta para Samsung** con la familia Q80B y Tizen 6.5 como referencia. Vela se abre desde Smart Hub y el botón Inicio sigue a cargo del sistema. Esta edición usa un WGT firmado y se instala y actualiza por separado de la APK de Android. Falta validar la vinculación de cuentas, AVPlay, los controles de hardware y el consumo de memoria en una Q80B real.

## Probar sin instalar

Extrae **Vela-Samsung-0.3.0-beta.1.zip** o abre la carpeta `tizen/` del repositorio. Ejecuta los comandos desde la carpeta que contiene `preview.py`.

1. En un PC, abre `web/index.html`. Las flechas, Intro y Escape hacen de mando. El idioma se cambia en **Ajustes → Sistema → Idioma**.
2. Para verlo en la tele, conecta un PC Windows con Python 3.12 y el televisor a la misma red doméstica de confianza. Abre `Probar-Samsung.cmd`, pulsa **S** y escribe en Samsung Internet la dirección completa que aparece en el PC. Si el navegador se queda con las flechas, usa el puntero.
3. Elige **Reproducir prueba**. Pausa y reanuda el fragmento de *Sintel* de 40 segundos sin sonido. En **TV en directo** puedes recorrer una guía con horarios simulados. Solo *Sintel* incluye vídeo.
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
