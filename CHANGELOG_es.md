# Registro de cambios

Los cambios de Slowdown, la versión para Android de
[py-slowdown](https://github.com/nivaca/py-slowdown). El código está en
[GitHub](https://github.com/nivaca/slowdown-android).

## 2.4 — 2027-01-01

- El repositorio de F-Droid está ahora en
  `https://nicolasvaughan.org/fdroid/repo`, en GitHub Pages; la dirección
  anterior, en Codeberg, ya no se actualiza. La clave es la misma, pero hay
  que volver a añadirlo en F-Droid.
- `tools/zenodo.py` reúne el depósito en `build/zenodo/` y ya no en
  `dist/`, donde queda solo la versión; `upload --resume` termina un
  borrador cuya subida se cortó y sube solo los archivos que faltan.
- La documentación, revisada en español y en inglés, con comillas “ ” en
  español.

## 2.3 — 2026-12-13

- Ecualizador > Ajustes > Cambiar el nombre de un ajuste, como en
  py-slowdown: uno de los ajustes propios con un nombre nuevo, con el viejo
  propuesto. Si ya hay otro ajuste propio con ese nombre, pregunta antes de
  reemplazarlo. Los ajustes de py-slowdown conservan sus nombres.
- El guion de publicación (`tools/release.py`) pone la etiqueta con la
  dirección de la clave de firma como la de quien etiqueta, para que GitHub
  la muestre como verificada.
- `tools/zenodo.py` solo manda su token al servidor de Zenodo, por https.

## 2.2 — 2026-12-08

- Menú > Abrir una grabación reciente, como en py-slowdown: las grabaciones
  de la pantalla de inicio, la más nueva primero, en gris si ya no están.
  Menú > Lista de grabaciones recientes… elige cuántas se recuerdan, de 5 a
  30; diez si no se elige (eran ocho, fijas), y vacía la lista, después de
  preguntar; también lo hace Vaciar la lista, la última opción de Abrir una
  grabación reciente.
- Menú > Cerrar el archivo subió, bajo Abrir de YouTube.

## 2.1 — 2026-12-07

- El AAC y el Opus los decodifica la aplicación misma, con
  [libopus](https://opus-codec.org) 1.6.1 y
  [FAAD2](https://github.com/knik0/faad2) 2.11.4, tras unos lectores de sus
  contenedores (M4A/MP4, también fragmentado como lo manda YouTube, WebM y
  Ogg): la onda de una canción bajada de YouTube, o de un M4A, se completa
  ahora enseguida, donde los códecs de Android tardaban medio minuto. Como
  hace py-slowdown con FFmpeg, se quitan el retraso del codificador al
  principio y su relleno al final. Lo que los lectores no entienden sigue
  yendo a los códecs de Android.
- Abrir de YouTube es unas cinco veces más rápido: una canción tarda unos 4
  a 7 segundos, donde tardaba 20 a 30. yt-dlp le pide primero al cliente
  visionos de YouTube, que da el mismo audio sin el acertijo en JavaScript
  que QuickJS tardaba 10 a 15 segundos en resolver (si falla, lo intenta de
  nuevo con sus propios clientes, como antes), y corre desde una copia
  desempacada, donde Python guarda sus módulos ya compilados en lugar de
  compilarlos en cada descarga.
- Su barra de progreso cubre toda la descarga, no solo su último segundo:
  nombra cada fase (iniciar yt-dlp, leer la página del video, resolver el
  acertijo cuando hace falta, descargar) y, al descargar, muestra los
  megabytes.

## 2.0 — 2026-12-07

El audio de un video de YouTube, desde su enlace, como Abrir de YouTube de
py-slowdown.

- **Abrir de YouTube**: Compartir un video desde la app de YouTube (o desde
  el navegador) y elegir Slowdown, o menú > Abrir de YouTube, que toma el
  enlace copiado; con un teclado, Ctrl+V abre el enlace copiado y
  Ctrl+Mayús+O pide uno. Se reconocen los enlaces de YouTube y de YouTube
  Music; de una lista se abre solo su video.
- El audio lo descarga [yt-dlp](https://github.com/yt-dlp/yt-dlp) y se
  guarda tal como lo manda YouTube (Opus o AAC) en `Music/Slowdown`, con el
  título y la identidad del video en el nombre; un video que ya está allí
  se abre de inmediato. La descarga sigue con la pantalla apagada o en otra
  app, con una notificación que dice cuánto va.
- yt-dlp viene en la aplicación (2026.12.06), con un Python 3.12 y QuickJS
  para el acertijo en JavaScript de YouTube, tomados de las compilaciones
  de youtubedl-android; la primera descarga los prepara durante unos
  segundos. Menú > Poner al día yt-dlp trae su versión más nueva, porque
  YouTube cambia a menudo. El APK pasa de unos 2 MB a unos 21 MB.
- La aplicación pide el permiso INTERNET, solo para esto. No hay cuenta: la
  de py-slowdown, que lee las cookies de un navegador, no tiene equivalente
  en el teléfono.

## 1.9 — 2026-12-01

- El código y las versiones están solo en GitHub; el repositorio de Codeberg
  ya no se mantiene al día (el repositorio de F-Droid sigue donde está).

## 1.8 — 2026-11-29

- El botón Velocidades muestra un velocímetro en lugar de su nombre, como
  en py-slowdown: un arco con cinco marcas, la aguja y su eje. Mantenido
  apretado, dice qué es.

## 1.7 — 2026-11-29

- **Mandos más grandes**: las perillas y los botones son algo mayores, para
  el dedo, y menú > Tamaño de los mandos elige Normal (como antes), Grande
  (el de omisión) o Más grande. Los íconos crecen con sus botones; una fila
  que ya no cabría en la pantalla estrecha sus perillas y sus botones de
  ícono hasta caber.

## 1.6 — 2026-11-29

Las notas de un pasaje, como en py-slowdown 1.9 y 2.0: la nota de la
selección, su altura seguida nota a nota y un tono de referencia. El análisis
es el de py-slowdown, que viene de
[py-tuner](https://github.com/nivaca/py-tuner), un afinador del mismo autor.

- Una pestaña nueva, **Notas**, y un menú Notas (Buscar la nota, Seguir la
  altura, Borrar la curva de la altura, Tono de referencia, Tono en la nota
  encontrada, Afinación).
- **Buscar la nota**: la nota principal de la selección (o de los dos
  segundos desde la posición), con sus cents y su frecuencia, escrita sobre
  la selección y en la pestaña Notas, con las otras notas que destacan (las
  de un acorde) y cómo se oye con la altura cambiada. Se mide otra vez sobre
  sus armónicos, a centésimas de cent. Debajo, el espectro de la selección,
  con sus picos más claros nombrados y los armónicos de la nota encontrada
  marcados.
- **Seguir la altura**: la altura de la selección (o de la parte a la
  vista), seguida en segundo plano, dibujada como una curva sobre la forma de
  onda, sobre una escala de notas, con el nombre y los cents de cada nota
  hallada. El mismo botón la detiene. La curva y sus notas se guardan en el
  `.slx`, en el mismo `<pitch>` que py-slowdown, de modo que una seguida en el
  teléfono se ve en el ordenador, y al revés.
- **Tono de referencia**: una nota que suena con la grabación o sola, en
  pausa o tocando, con su propio volumen: su nota y sus cents en perillas (♭
  y ♯ la mueven un semitono), un acorde sobre ella (la nota sola, con su
  quinta, con su octava, mayor, menor) y su sonido (puro, suave, brillante).
  **Oírla** lo pone en la nota recién encontrada, como se oye. Sigue
  sonando con la pantalla bloqueada o con otra aplicación delante, en pausa
  o tocando: la notificación lo nombra entonces y trae un botón para
  callarlo (también en la pantalla de bloqueo), y calla si se desconectan
  los auriculares.
- **Afinación**: el La4 de 415 a 446 Hz, para los nombres de las notas y para
  el tono.
- Con un teclado: K busca la nota, P sigue la altura, R enciende y apaga el
  tono, [ y ] lo mueven un semitono.
- py-slowdown 1.9 hizo además que arrastrar sobre la forma de onda
  seleccione. En el teléfono arrastrar sigue moviendo la vista, y mantener el
  dedo y arrastrar selecciona, como antes.

## 1.5 — 2026-11-26

Importar .xsc ya no está en el menú, y con él se va la importación de los
archivos de Transcribe!.

- **Importar .xsc** ya no está en el menú. Era la única manera de abrir un
  archivo de Transcribe! (`.xsc`) en el teléfono, así que Slowdown ya no los
  lee; un `.slx` escrito a partir de uno conserva todo lo que tomó.
  py-slowdown también quita la opción de su menú, pero sigue abriendo esos
  archivos con Archivo > Abrir.

## 1.4 — 2026-11-26

Una pausa vuelve adonde empezó a tocar, con Seguir desde la pausa y Tocar
desde la última pausa, como en py-slowdown; un .slx se puede cargar sin una
grabación abierta, y las opciones del menú que no se pueden usar se ven en
gris en todos los teléfonos.

- **Una pausa vuelve adonde empezó a tocar**, como en py-slowdown (1.3 y
  1.7): Tocar toca entonces otra vez el mismo pasaje. En pausa, una línea de
  puntos roja con el signo de la pausa al pie marca dónde fue, y **Seguir
  desde la pausa** sigue desde allí: manteniendo apretado el botón Tocar, o
  menú > Seguir desde la pausa, o Mayús+Espacio. Con una selección que se
  repite vuelve dentro de ella; llevada a otro lugar mientras suena, a ese
  lugar; al final del archivo, también. **Tocar desde la última pausa** (una
  casilla del menú, apagada al principio, que vale para todos los archivos)
  hace que Tocar mismo siga desde la línea de puntos; llevada a mano a otro
  lugar en pausa, toca desde allí. La notificación y los auriculares hacen lo
  mismo que el botón Tocar.
- **Cargar un .slx…** funciona sin una grabación abierta, como Importar
  .xsc…: lee de qué grabación es el .slx, la pide y la abre con lo que el .slx
  guarda.
- Las opciones del menú que aún no se pueden usar (Cargar un .slx…, Guardar,
  las exportaciones, Cerrar el archivo, mientras no hay una grabación abierta)
  se ven ahora en gris. Algunos teléfonos, los Motorola entre ellos, las
  dibujaban como las demás, y Cargar un .slx… parecía no hacer nada.
- `tools/release.py` publica ahora cada versión en Zenodo
  (`tools/zenodo.py upload --publish`), en vez de dejar un borrador;
  `--zenodo-draft` todavía lo deja. `tools/zenodo.py publish` publica un
  borrador que ya está allí (por omisión, el que espera con el título del
  proyecto).

## 1.3 — 2026-11-26

Lo que py-slowdown ganó en sus versiones 1.4 a 1.6, donde cabe en un teléfono.

- **Un ecualizador de cinco bandas**, el de py-slowdown, en una pestaña
  nueva del panel, Sonido (también menú > Oír > Ecualizador): 60 Hz, 250 Hz,
  1 kHz, 4 kHz y 12 kHz, cada una de −12 a +12 dB, en perillas, con una curva
  de lo que hace de 20 Hz a 20 kHz, Encendido (para comparar), Plano y
  Ajustes: los de py-slowdown para la música (Más graves, Oír la línea del
  bajo, La voz y los solos adelante, Brillante, Cálido, Sin el siseo) y los
  propios, guardados con un nombre y quitados otra vez. Es el mismo filtro
  de fase lineal del ordenador, que el motor aplica bloque tras bloque, con
  un fundido cuando cambia. Cada archivo lo guarda en su `.slx`, en el mismo
  `<equalizer>` de py-slowdown; una exportación como se oye lo aplica, sin
  sus 40 ms de retraso. La pestaña Sonido tiene también los canales y el
  filtro del menú Oír, y los dos dicen siempre lo mismo; dice “· EQ”
  mientras el ecualizador cambia el sonido.
- **Deshacer los cambios del sonido** (menú, o Ctrl+Mayús+N): velocidad
  100 %, la altura de la grabación, sin formantes, los dos canales sin
  filtro y el ecualizador plano, de una vez; el volumen se queda.
- **Los bucles sobre la onda**: cada bucle guardado es una banda de su
  color al pie de la onda, con su nombre; un toque en ella lo elige, lo
  repite y va a su principio.
- **El archivo entero sobre una vista de cerca**: con la onda acercada, una
  franja encima muestra el archivo entero, la parte que se ve sombreada y
  la posición en rojo; un toque o un arrastre allí muestra esa parte, sin
  mover la posición. Una vista corrida a mano ya no vuelve de un salto a la
  posición mientras está en pausa.
- **Acercar a la selección** (menú, o Z) y **Seleccionar el archivo
  entero** (menú, o Ctrl+A).
- **Una pantalla de inicio**: sin un archivo, la onda muestra las
  grabaciones abiertas hace poco, cada una con una figura pequeña de su
  onda; un toque abre una; la que ya no está aparece en gris.
- **Un reloj que cambia**: un toque en el tiempo muestra el que falta y, con
  un primer pulso, el compás y el pulso (al tempo de la cuenta previa, con
  tantos pulsos por compás como golpes tiene); se recuerda.
- **Un menú en cada perilla**: con el dedo quieto sobre una perilla,
  aparecen sus valores de costumbre (las velocidades elegidas; los
  intervalos de 1, 2, 3, 5, 7 y 12 semitonos; pasos de cents, de volumen y
  de decibeles), marcado el de ahora, y Volver al de siempre.
- **La perilla de la velocidad se detiene en las velocidades elegidas**:
  arrastrada, se queda en una de la lista (50 %, 75 %, 100 %…) mientras pasa
  a pocos grados de ella.
- **El valor recién cambiado, en grande sobre la onda**: una velocidad
  cambiada con el teclado, con 1× o con el menú de las velocidades, o una
  altura cambiada con el teclado, se muestra en el medio de la onda por un
  momento, y luego se desvanece.
- **Archivos de Transcribe!** (`.xsc`): menú > Importar .xsc toma sus
  secciones y sus compases con nombre como marcadores, su primer pulso y el
  tempo de sus pulsos, sus bucles, su selección, su velocidad y su
  afinación, que el `.slx` guarda desde entonces. El `.xsc` nombra su
  grabación con una ruta del ordenador, así que la aplicación toma la
  grabación abierta, si tiene ese nombre, o la pide.
- **Marcar** (en los ajustes de la cuenta previa) muestra el tempo marcado
  (“120 BPM”), hasta que se abre otro archivo.

- `tools/zenodo.py`: la descripción del depósito es ahora el README entero
  de la etiqueta, en HTML. El borrador recibe además el colaborador (el
  director del proyecto), los idiomas, el copyright, el repositorio en
  GitHub, el lenguaje de programación y el estado del desarrollo; estos
  últimos, por la API de registros de Zenodo, porque la de depósitos no los
  admite. El token puede guardarse en el llavero del escritorio
  (`secret-tool store --label="Zenodo token" service zenodo`) en vez de en
  `$ZENODO_TOKEN`; `tools/zenodo.py check-token` dice si hay uno.
- `tools/zenodo.py`: la descripción del depósito deja fuera la línea que
  lleva a los README en otras lenguas y la sección Screenshots, cuyas
  imágenes Zenodo no muestra.

## 1.2 — 2026-11-25

- El `.slx` ya puede salir del teléfono, y entrar: menú > Exportar el .slx
  (con el nombre que le da py-slowdown, canción.slx), y Cargar un .slx, que
  toma los marcadores, los bucles y los ajustes de un `.slx` hecho en el
  ordenador (pregunta antes si es de otra grabación). Menú > Carpeta de los
  .slx puede guardarlos en una carpeta elegida, como la de la música, para
  que cada uno quede junto a su grabación, como en el ordenador, y viaje con
  ella; la copia de la aplicación se queda también.
- Sigue sonando con la pantalla apagada, o con otra aplicación delante: un
  servicio de reproducción con su notificación (atrás, tocar/pausa,
  adelante) en la pantalla de bloqueo y en las notificaciones, y los botones
  de los auriculares. La aplicación ya no se pausa al salir de ella; al
  volver, muestra lo que suena. Sigue pausándose si se desconectan los
  auriculares, o si otra aplicación toma el sonido (una llamada).
- La cuenta previa de py-slowdown: golpes antes de tocar (el botón del
  metrónomo; manténgalo apretado para sus ajustes: cuántos golpes, el tempo,
  que puede seguir la velocidad, y el desfase de la grabación). El tempo se
  puede medir marcando el pulso (Marcar, o T); con el primer pulso de la
  grabación marcado (Mayús+C), la grabación entra en el pulso más cercano
  donde sea que empiece a sonar, e Ir al principio va a ese pulso. El pulso
  que suena se ve grande sobre la onda. Cada archivo guarda su tempo en su
  `.slx`.
- Las maneras de oír de py-slowdown (menú > Oír), para sacar una parte de
  una mezcla: un canal, los dos en uno (mono), sin el centro (donde suelen
  estar la voz y el solo), solo los graves o todo menos los graves. Los
  filtros son los mismos, de fase lineal, a 250 Hz; cada archivo guarda su
  manera en su `.slx`.
- Exporta la grabación, o la selección, como suena (menú > Exportar el
  audio): a la velocidad y la altura elegidas y, si se pide, como se oye
  (los canales, el filtro, el volumen). WAV (16 bits) o M4A (AAC, con el
  codificador de Android). El FLAC, el MP3 y el Opus de py-slowdown todavía
  no están: Android no puede escribir un archivo FLAC, no tiene codificador
  de MP3, y su codificador de Opus solo toma 48 kHz.
- La pantalla de las licencias, en español, lo dice todo en español (dos
  notas estaban en inglés); capturas nuevas, con el metrónomo.

## 1.1 — 2026-11-25

- En español, la fila de la velocidad y el volumen ya no se sale de la
  pantalla (“Velocidad” quedaba cortada y “Refuerzo” partido en dos): las
  perillas y los botones de al lado son un poco más pequeños.
- El idioma de la aplicación se puede elegir aparte del del teléfono, en
  los ajustes de Android de la aplicación (inglés o español).
- Capturas de pantalla para F-Droid, en inglés y en español.

## 1.0 — 2026-11-25

La primera versión.

- Toca audio más lento o más rápido (de 0,25× a 3×) sin cambiar su altura,
  con el motor R3 de la biblioteca Rubber Band, como py-slowdown; a 1× el
  archivo suena tal cual, muestra por muestra.
- Sube o baja la altura en semitonos y cents, con los formantes
  conservados si se pide; una perilla de volumen con Refuerzo (de ×1,2 a
  ×3, elegido en el menú).
- La ventana de py-slowdown 1.3, para un teléfono: la onda con sus colores,
  los botones de la reproducción, las perillas y el panel de los
  marcadores y los bucles.
- Repite una selección, o el archivo entero, sin hueco; marcadores con
  nombre, y bucles guardados con un nombre.
- Lee por sí misma MP3, FLAC, WAV y AIFF (una canción de cinco minutos en
  medio segundo), y lo demás con los códecs de Android.
- Guarda cómo se tocó cada archivo en un `.slx`, el mismo de py-slowdown.
- Interfaz en inglés y en español.
