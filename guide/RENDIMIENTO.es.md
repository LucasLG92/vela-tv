# Rendimiento de Vela 2.7.55 Preview

[Descargar la APK](https://github.com/LucasLG92/vela-tv/releases/tag/v2.7.55-preview) · [Ver las 47 capturas](../gallery/README.md) · [Volver a Vela](../README.md)

**Navegar por los carteles requiere menos trabajo del hilo de interfaz. La memoria total del proceso sigue siendo el reto.** La primera optimización redujo un 18 % el tiempo de CPU por cambio de foco y un 60 % la memoria de la foto de la guía. Al incorporar las novedades visuales repetimos las pruebas. Se mantiene el ahorro de imágenes, pero el proceso ocupa algo más.

## Las dos etapas de la prueba

La columna «Optimización» recoge la primera compilación local, antes de completar el rediseño. «2.7.55» corresponde al código final de la actualización. Cada cifra es la mediana de tres rondas por compilación.

| Prueba | 2.7.54 | Optimización | 2.7.55 |
| --- | ---: | ---: | ---: |
| RAM en Inicio con biblioteca | 45,51 MiB | 45,51 MiB | 46,06 MiB |
| RAM al volver de la guía | 34,82 MiB | 33,90 MiB | 35,00 MiB |
| RAM dentro de la guía | 36,05 MiB | 36,43 MiB | 37,63 MiB |
| Caché de imágenes llena en HD | 6,00 MiB | 2,92 MiB | 2,92 MiB |
| Foto decodificada de la guía | 1,33 MiB | 0,53 MiB | 0,53 MiB |
| CPU por cambio de cartel | 0,786 ms | 0,644 ms | 0,497 ms |
| Entrada a la guía | 119 ms | 101 ms | 102 ms |
| Vuelta desde la guía | 47 ms | 49 ms | 47 ms |

La caché y las fotos son partes del consumo del proceso. No se pueden sumar sus ahorros y restarlos de la RAM total. En la última prueba el proceso en la guía ocupó **1,58 MiB más** que en 2.7.54. La variabilidad del emulador y el tamaño de la muestra limitan las conclusiones. Queda por medir la memoria gráfica, las vistas retenidas y el comportamiento durante sesiones largas en televisores físicos.

## Qué cambia en pantalla

1. **[Inicio](../gallery/170-home.webp).** El fondo se adapta al contenido y se mueve suavemente al navegar. Al enfocar los tres puntos se muestra el nombre de la acción. El editor permite alternar entre el estilo de cine y una distribución [compacta](../gallery/185-compact.webp).
2. **[Carteles limpios](../gallery/171-recent.webp).** El ajuste opcional acerca las portadas verticales para ocultar etiquetas impresas en los márgenes. Puede recortar parte del dibujo. Las etiquetas integradas en el centro se conservan. Con «Reducir movimiento» el fondo permanece quieto.
3. **[Barra lateral](../gallery/215-preview.webp).** Desde Inicio, detente sobre Televisión para consultar hasta tres canales recientes y la programación disponible. Películas presenta incorporaciones recientes, Series recupera el episodio pendiente y Aplicaciones muestra las últimas utilizadas. HDMI indica las entradas conectadas que comunica la tele. Ajustes muestra el dispositivo y el perfil de rendimiento.
4. **[Guía ampliada](../gallery/216-expanded.webp).** Avanza a los próximos programas para aprovechar el espacio de las categorías. Vuelve hacia la izquierda para recuperarlas. Atrás regresa a la hora actual. Las emisiones que están en sus últimos cinco minutos llevan un indicador.
5. **[Antena en Lite](../gallery/213-lite-options.webp).** El menú de opciones reúne la actualización de la lista y el acceso a la televisión original. Los títulos largos disponen de más espacio.
6. **[Perfil de rendimiento](../gallery/212-performance.webp).** Conserva la selección adaptativa o elige Esencial para limitar efectos, Equilibrado para moderar el tamaño de las imágenes o Cinemático para priorizar el detalle. La recomendación depende de la memoria que comunica Android.

## Cómo repetir la medición

Usamos un emulador Android 16 a 1280 × 720, con datos de demostración, sin cuentas reales. Las capturas 4K sirven para revisar composición y legibilidad. Los tiempos de la tabla son de HD. Comparamos compilaciones de prueba instrumentadas. El tiempo de CPU del hilo excluye la espera del mando, la GPU y el tiempo hasta que el televisor muestra el fotograma.

- [Inicio y carteles](../tests/AndroidHomeCompositionTest.java). Con la biblioteca cargada, se alterna el foco 32 veces entre dos carteles y se calcula la media por movimiento. Se llena la caché en una fase separada.
- [Guía](../tests/AndroidNavigationCostTest.java). Cada ronda toma la mediana de cinco recorridos en caliente con seis canales. La pantalla de retorno tiene una carga distinta de la biblioteca de la primera fila.
- La memoria del proceso usa PSS, que reparte proporcionalmente las páginas compartidas. Un MiB equivale a 1.048.576 bytes. La foto pasó de 1.392.640 a 560.280 bytes.

Con el APK de pruebas instalado en un emulador dedicado, ejecuta estas pruebas con el mismo conjunto local de imágenes en las tres rondas. Parte del mismo estado de demostración en cada repetición.

```sh
python tests/run_refinement.py --serial "$SERIAL" --adb-port 5037 --test home-composition --art "$ART" --language es --fixture night-memory
python tests/run_refinement.py --serial "$SERIAL" --adb-port 5037 --test navigation-cost --art "$ART" --language es
```

[Instalación](INSTALL.es.md) · [Funciones de la aplicación](FEATURES.es.md) · [Compilación y pruebas](BUILD.md)
