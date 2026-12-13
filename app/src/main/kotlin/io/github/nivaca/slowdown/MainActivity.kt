// SPDX-License-Identifier: GPL-3.0-or-later
/*
 * La ventana de Slowdown, ordenada como la de py-slowdown: la onda arriba; la
 * reproducción y el tiempo; las perillas de la velocidad, el volumen y la
 * altura; la selección; y el panel de los marcadores, los bucles, el sonido
 * (los canales, el filtro y el ecualizador) y las notas (la nota de la
 * selección, con su espectro, y el tono de referencia), con sus cuatro pestañas.
 *
 * Lo que se hace con cada archivo (la posición, la velocidad, la altura, el
 * volumen, el ecualizador, la selección, los marcadores, los bucles y la altura seguida) se guarda en su .slx
 * (Sidecar.kt) al salir de la ventana, al cerrar el archivo y al cambiar un
 * marcador o un bucle. El último archivo se abre otra vez al volver.
 */
package io.github.nivaca.slowdown

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.InputType
import android.view.Choreographer
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.util.TypedValue
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

class MainActivity : Activity(), WaveformView.Listener {

    private lateinit var prefs: SharedPreferences
    private lateinit var palette: Palette
    private lateinit var waveform: WaveformView
    private lateinit var hint: TextView
    private lateinit var time: TextView
    private lateinit var status: TextView
    private lateinit var playButton: ImageButton
    private lateinit var repeatButton: ImageButton
    private lateinit var countButton: ImageButton
    private val tapTempo = TapTempo()
    private lateinit var backButton: ImageButton
    private lateinit var forwardButton: ImageButton
    private lateinit var speedKnob: Knob
    private lateinit var volumeKnob: Knob
    private lateinit var semitoneKnob: Knob
    private lateinit var centKnob: Knob
    private lateinit var boost: CheckBox
    private lateinit var originalPitch: Button
    private lateinit var selectionLabel: TextView
    private lateinit var tabBookmarks: TextView
    private lateinit var tabLoops: TextView
    private lateinit var tabSound: TextView
    private lateinit var soundPanel: View
    private lateinit var tabNotes: TextView
    private lateinit var notesPanel: View
    private lateinit var noteFound: TextView
    private lateinit var noteDetail: TextView
    private lateinit var spectrum: SpectrumView
    private lateinit var trackButton: Button
    private lateinit var hearButton: Button
    private lateinit var toneOn: CheckBox
    private lateinit var toneNote: Knob
    private lateinit var toneCents: Knob
    private lateinit var toneVolume: Knob
    private lateinit var toneChord: Spinner
    private lateinit var toneTimbre: Spinner
    private lateinit var tuningBox: Spinner
    private lateinit var channelsBox: Spinner
    private lateinit var filterBox: Spinner
    private lateinit var eqOn: CheckBox
    private lateinit var eqCurve: EqCurve
    private val eqKnobs = mutableListOf<Knob>()
    private lateinit var headerTime: TextView
    private lateinit var list: ListView
    private lateinit var exportButton: Button

    private val handler = Handler(Looper.getMainLooper())
    // Lo que se toca vive en Playback, fuera de la ventana, para que siga sonando sin ella
    private var uri: Uri?
        get() = Playback.uri
        set(value) { Playback.uri = value }
    private var source: Source?
        get() = Playback.source
        set(value) { Playback.source = value }
    private var session: Session
        get() = Playback.session
        set(value) { Playback.session = value }
    private var loaded: Boolean
        get() = Playback.loaded
        set(value) { Playback.loaded = value }
    private var opening = false
    private var menu: Menu? = null
    private var skip = 5
    private var showingLoops = false
    private var showingSound = false
    private var showingNotes = false
    private var tapped: Int? = null  // el tempo marcado (Marcar), hasta que se abre otro archivo
    // Lo leído de un .slx cuya grabación se está eligiendo, y lo que se dirá al abrirla
    private var waiting: Pair<Session, String>? = null
    private var chosen = -1  // la fila elegida de la tabla

    private fun chosenFolder() = Playback.chosenFolder(this)
    private fun stores() = Playback.stores(this)

    private val version by lazy { packageManager.getPackageInfo(packageName, 0).versionName ?: "" }

    // --- el ciclo de la ventana

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.main)
        setActionBar(findViewById(R.id.toolbar))
        prefs = getSharedPreferences("settings", MODE_PRIVATE)
        palette = Palette(this)
        Playback.toneShown = toneShown
        skip = prefs.getInt("skip", 5)
        bind()
        applyControlSize()
        // De borde a borde (obligatorio desde Android 15): nada queda bajo la barra de estado ni la de navegación
        findViewById<View>(R.id.root).setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        Engine.setQuality(prefs.getInt("quality", Engine.QUALITY_HIGH))
        val incoming = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data
        val last = prefs.getString("last", null)?.let(Uri::parse)
        // (con un enlace compartido no se reabre lo último: se abrirá lo de YouTube)
        val sharing = state == null && intent?.action == Intent.ACTION_SEND
        when {
            incoming != null && incoming != uri -> open(incoming)
            // Lo que ya suena (la ventana se cerró y vuelve): se muestra, sin abrirlo otra vez
            loaded && Engine.duration() > 0 -> attach()
            last != null && hasPermission(last) && !sharing -> open(last)
            else -> showEmpty()
        }
        // (un enlace compartido desde la app de YouTube, o desde el navegador: se descarga y se abre)
        if (state == null) shared(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (shared(intent)) return
        if (intent.action == Intent.ACTION_VIEW) intent.data?.let { open(it) }
    }

    override fun onResume() {
        super.onResume()
        Choreographer.getInstance().postFrameCallback(ticker)
        if (loaded) showPlaying()
        // (el tono pudo callarse desde la notificación mientras la ventana no estaba)
        showTone()
    }

    override fun onPause() {
        super.onPause()
        Choreographer.getInstance().removeFrameCallback(ticker)
        save()
    }

    // Al salir de la ventana sigue sonando (el servicio de reproducción la reemplaza); al cerrarla del todo
    // sin que suene, el archivo se cierra
    // --- el tamaño de los mandos: las perillas y los botones, algo mayores para el dedo (el ajuste Tamaño de los mandos)

    private fun controlScale(): Float = CONTROL_SIZES[prefs.getString("control_size", DEFAULT_CONTROL_SIZE)]
        ?: CONTROL_SIZES.getValue(DEFAULT_CONTROL_SIZE)

    private fun setControlSize(key: String) {
        prefs.edit().putString("control_size", key).apply()
        applyControlSize()
        updateMenu()
    }

    private var fittedWidth = -1  // (el ancho para el que se ajustaron las filas; al girar la pantalla, otra vez)

    /** Sizes the knobs and the buttons by the setting, from what the layout gave them; then the rows that would
     * no longer fit the screen are narrowed. */
    private fun applyControlSize() {
        val root = findViewById<ViewGroup>(R.id.root)
        scaleControls(root, controlScale())
        root.requestLayout()
        fittedWidth = -1
        root.post { fitRows(root) }
        if (!fitListening) {
            fitListening = true
            root.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
                if (r - l != fittedWidth && fittedWidth != -1) applyControlSize()
            }
        }
    }

    private var fitListening = false

    private fun scaleControls(view: View, s: Float) {
        // (la onda, el espectro, la curva y las listas no son mandos: su tamaño es otro asunto)
        if (view is WaveformView || view is SpectrumView || view is EqCurve || view is ListView) return
        val lp = view.layoutParams
        // lo que medía al principio: ancho, alto, letra, ancho mínimo (en píxeles)
        val original = view.getTag(R.id.original_size) as? FloatArray ?: floatArrayOf(
            lp?.width?.toFloat() ?: 0f, lp?.height?.toFloat() ?: 0f,
            (view as? TextView)?.textSize ?: 0f, view.minimumWidth.toFloat()).also { view.setTag(R.id.original_size, it) }
        fun sized(px: Float) = if (px > 0) (px * s).roundToInt() else px.toInt()
        val density = resources.displayMetrics.density
        when (view) {
            is Knob -> {
                view.scale = s
                lp.width = (Knob.SIZE_DP * density * s).roundToInt()
                lp.height = lp.width
            }
            is ImageButton -> {
                lp.width = sized(original[0])
                lp.height = sized(original[1])
                // el ícono (de 24 dp) crece con el botón
                val icon = 24 * density * s
                val pad = ((minOf(lp.width, lp.height) - icon) / 2).coerceAtLeast(0f).roundToInt()
                view.scaleType = ImageView.ScaleType.FIT_CENTER
                view.setPadding(pad, pad, pad, pad)
            }
            is CompoundButton -> view.setTextSize(TypedValue.COMPLEX_UNIT_PX, original[2] * s)
            is Button -> {
                lp.height = sized(original[1])
                view.setTextSize(TypedValue.COMPLEX_UNIT_PX, original[2] * s)
                view.minWidth = sized(original[3])
                view.minimumWidth = view.minWidth
            }
            is Spinner -> lp.height = sized(original[1])
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) scaleControls(view.getChildAt(i), s)
    }

    /** The rows of controls wider than the screen are narrowed: the knobs and the icon buttons shrink together,
     * as much as needed (the knobs stay round). */
    private fun fitRows(root: ViewGroup) {
        fittedWidth = root.width
        fun visit(view: View) {
            if (view is LinearLayout && view.orientation == LinearLayout.HORIZONTAL &&
                (0 until view.childCount).any { view.getChildAt(it) is Knob || view.getChildAt(it) is ImageButton }) {
                val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                view.measure(free, free)
                val wanted = view.measuredWidth
                val room = view.width
                if (room in 1 until wanted) {
                    val shrinkable = (0 until view.childCount).map { view.getChildAt(it) }
                        .filter { it is Knob || it is ImageButton }
                    val theirs = shrinkable.sumOf { it.layoutParams.width }
                    if (theirs > 0) {
                        // lo que sobra sale de ellos solos; los botones de texto quedan como están
                        val factor = ((theirs - (wanted - room) - 2).toFloat() / theirs).coerceIn(0.6f, 1f)
                        for (child in shrinkable) {
                            child.layoutParams.width = (child.layoutParams.width * factor).toInt()
                            if (child is Knob) child.layoutParams.height = child.layoutParams.width
                            child.requestLayout()
                        }
                    }
                }
                return
            }
            if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        visit(root)
    }

    // Lo que la ventana hace cuando el tono se calla desde fuera (la notificación, los auriculares)
    private val toneShown: () -> Unit = { runOnUiThread { showTone() } }

    override fun onDestroy() {
        super.onDestroy()
        if (tracking) Engine.trackCancel()  // (lo seguido llegaría a esta ventana, que ya no está)
        if (fetching) {
            ytdlp.stop()  // (y lo descargado también)
            DownloadService.stop(this)
        }
        if (Playback.toneShown === toneShown) Playback.toneShown = null
        if (isFinishing && !Engine.playing()) {
            save()
            Playback.toneOff(this, tell = false)  // (con el archivo cerrado, el tono no suena)
            Engine.nativeClose()
            loaded = false
            Playback.abandonFocus(this)
            PlaybackService.update(this)
        }
    }

    // --- los mandos

    private fun bind() {
        waveform = findViewById(R.id.waveform)
        waveform.listener = this
        hint = findViewById(R.id.hint)
        time = findViewById(R.id.time)
        status = findViewById(R.id.status)
        playButton = findViewById(R.id.play)
        repeatButton = findViewById(R.id.repeat)
        countButton = findViewById(R.id.count)
        backButton = findViewById(R.id.back)
        forwardButton = findViewById(R.id.forward)
        speedKnob = findViewById(R.id.speed)
        volumeKnob = findViewById(R.id.volume)
        semitoneKnob = findViewById(R.id.semitones)
        centKnob = findViewById(R.id.cents)
        boost = findViewById(R.id.boost)
        originalPitch = findViewById(R.id.original_pitch)
        selectionLabel = findViewById(R.id.selection)
        time.typeface = android.graphics.Typeface.MONOSPACE  // (el tipo del teléfono puede cambiar «monospace»)
        tabBookmarks = findViewById(R.id.tab_bookmarks)
        tabLoops = findViewById(R.id.tab_loops)
        tabSound = findViewById(R.id.tab_sound)
        soundPanel = findViewById(R.id.sound_panel)
        tabNotes = findViewById(R.id.tab_notes)
        notesPanel = findViewById(R.id.notes_panel)
        channelsBox = findViewById(R.id.channels)
        filterBox = findViewById(R.id.filter)
        eqOn = findViewById(R.id.eq_on)
        eqCurve = findViewById(R.id.eq_curve)
        headerTime = findViewById(R.id.header_time)
        list = findViewById(R.id.list)
        exportButton = findViewById(R.id.export)

        playButton.setOnClickListener { toggle() }
        playButton.setOnLongClickListener { continuePlaying(); true }
        findViewById<View>(R.id.stop).setOnClickListener {
            Playback.stop()
            showPlaying()
            PlaybackService.update(this)
        }
        // Al principio; con la cuenta previa, al primer pulso, si lo hay
        findViewById<View>(R.id.to_start).setOnClickListener {
            seek(Playback.firstBeat()?.takeIf { Playback.countIn(this).on } ?: 0.0)
        }
        countButton.setOnClickListener { setCountOn(!Playback.countIn(this).on) }
        countButton.setOnLongClickListener {
            countDialog()
            true
        }
        findViewById<View>(R.id.to_end).setOnClickListener { seek(Engine.duration()) }
        repeating(backButton) { jump(-skip.toDouble()) }
        repeating(forwardButton) { jump(skip.toDouble()) }
        updateSkipDescriptions()
        repeatButton.setOnClickListener { setRepeat(!session.repeat) }

        // La velocidad, en por ciento, con 100 % arriba: de 25 a 100 a la izquierda, de 100 a 300 a la derecha
        speedKnob.apply {
            minimum = (Engine.MIN_SPEED * 100).roundToInt()
            maximum = (Engine.MAX_SPEED * 100).roundToInt()
            top = 100
            home = 100
            ticks = SPEED_TICKS
            format = { "$it%" }
            show(100)
            detents = SPEED_PRESETS  // (arrastrada, se detiene en las velocidades de siempre)
            onChange = { setSpeed(it / 100.0, fromKnob = true) }
            onMenu = { knobMenu(it, SPEED_PRESETS) { v -> setSpeed(v / 100.0, announce = true) } }
        }
        findViewById<View>(R.id.normal_speed).setOnClickListener { setSpeed(1.0, announce = true) }
        findViewById<View>(R.id.speeds).setOnClickListener { speedMenu(it) }

        // El volumen: hasta 100 % (el sonido de la grabación); con el refuerzo, por 1,5, en rojo donde lo pasa
        volumeKnob.apply {
            minimum = 0
            maximum = NORMAL_VOLUME
            home = NORMAL_VOLUME
            ticks = VOLUME_TICKS
            format = { "$it%" }
            show(NORMAL_VOLUME)
            onChange = { setVolume(it) }
            onMenu = { knobMenu(it, VOLUME_TICKS) { v -> volumeKnob.show(v); setVolume(v) } }
        }
        boost.isChecked = prefs.getBoolean("volume_boost", false)
        boost.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("volume_boost", on).apply()
            applyVolume()
        }

        // La altura: semitonos y cents, cada uno con su perilla, 0 arriba
        semitoneKnob.apply {
            minimum = -Engine.MAX_PITCH.toInt()
            maximum = Engine.MAX_PITCH.toInt()
            top = 0
            ticks = (minimum..maximum).filter { it % SEMITONE_TICK == 0 || it == minimum || it == maximum }
            format = signed(getString(R.string.st))
            show(0)
            onChange = { setPitch(it, centKnob.value) }
            onMenu = { knobMenu(it, symmetric(SEMITONE_CHOICES)) { v -> setPitch(v, centKnob.value) } }
        }
        centKnob.apply {
            minimum = -MAX_CENTS
            maximum = MAX_CENTS
            top = 0
            ticks = (minimum..maximum).filter { it % CENT_TICK == 0 }
            format = signed(" ¢")
            show(0)
            onChange = { setPitch(semitoneKnob.value, it) }
            onMenu = { knobMenu(it, symmetric(CENT_CHOICES)) { v -> setPitch(semitoneKnob.value, v) } }
        }
        originalPitch.setOnClickListener { setPitch(0, 0) }

        findViewById<View>(R.id.mark_a).setOnClickListener { selectionEdge(start = true) }
        findViewById<View>(R.id.mark_b).setOnClickListener { selectionEdge(start = false) }
        findViewById<View>(R.id.clear).setOnClickListener { setSelection(null) }

        // El reloj: un toque muestra el tiempo que falta, y luego (con un primer pulso) el compás y el pulso
        time.setOnClickListener { switchClock() }
        time.tooltipText = getString(R.string.clock_hint)

        // El panel de los marcadores, los bucles y el sonido
        tabBookmarks.setOnClickListener { showTab(loops = false) }
        tabLoops.setOnClickListener { showTab(loops = true) }
        tabSound.setOnClickListener { showSoundTab() }
        tabNotes.setOnClickListener { showNotesTab() }
        bindSound()
        bindNotes()
        findViewById<View>(R.id.table_header).setBackgroundColor(palette.ruler)
        findViewById<View>(R.id.table).setBackgroundColor(palette.base)
        list.adapter = table
        list.setOnItemClickListener { _, _, position, _ -> choose(position) }
        list.setOnItemLongClickListener { _, _, position, _ ->
            choose(position)
            edit(position)
            true
        }
        findViewById<View>(R.id.add).setOnClickListener {
            if (showingLoops) saveLoop() else if (loaded) addBookmark(Engine.position())
        }
        findViewById<View>(R.id.remove).setOnClickListener { removeChosen() }
        exportButton.setOnClickListener { exportBookmarks() }
        showTab(loops = false)

        for (id in listOf(R.id.to_start, R.id.back, R.id.play, R.id.stop, R.id.forward, R.id.to_end, R.id.repeat,
            R.id.normal_speed, R.id.speeds, R.id.original_pitch, R.id.mark_a, R.id.mark_b, R.id.clear)) {
            val view = findViewById<View>(id)
            view.tooltipText = view.contentDescription ?: (view as? TextView)?.text
        }
        for (id in listOf(R.id.mark_a, R.id.mark_b)) {
            val view = findViewById<View>(id)
            view.tooltipText = "${view.contentDescription}. ${getString(R.string.no_selection)}"
        }
    }

    // El panel Sonido: los canales y el filtro (siempre de acuerdo con el menú Oír) y las cinco bandas del ecualizador
    private fun bindSound() {
        fun spinner(box: Spinner, names: List<Int>, chosen: (Int) -> Unit) {
            box.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, names.map { getString(it) }).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            box.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) = chosen(position)
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        spinner(channelsBox, listOf(R.string.hear_both, R.string.hear_left, R.string.hear_right, R.string.hear_mono,
            R.string.hear_no_centre)) { i -> if (CHANNELS[i] != session.channels) setHearing(CHANNELS[i], session.filter) }
        spinner(filterBox, listOf(R.string.hear_none, R.string.hear_bass, R.string.hear_no_bass)) { i ->
            if (FILTERS[i] != session.filter) setHearing(session.channels, FILTERS[i])
        }
        val row = findViewById<LinearLayout>(R.id.eq_knobs)
        for ((i, band) in Equalizer.BANDS.withIndex()) {
            val name = if (band >= 1000) "${band / 1000} kHz" else "$band Hz"
            val knob = Knob(this).apply {
                minimum = -Equalizer.MAX_GAIN
                maximum = Equalizer.MAX_GAIN
                top = 0
                home = 0
                ticks = (minimum..maximum).filter { it % 3 == 0 }
                format = signed("")
                show(0)
                tooltipText = getString(R.string.eq_band_hint, name)
                onChange = { setBand(i, it) }
                onMenu = { knobMenu(it, symmetric(EQ_CHOICES)) { v -> setBand(i, v) } }
            }
            eqKnobs += knob
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                addView(knob)
                addView(TextView(this@MainActivity).apply {
                    text = name
                    textSize = 11f
                    gravity = android.view.Gravity.CENTER
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        eqOn.tooltipText = getString(R.string.eq_on_hint)
        eqOn.setOnCheckedChangeListener { _, on ->
            if (on != session.eqOn) {
                session.eqOn = on
                applyEqualizer()
            }
        }
        findViewById<View>(R.id.eq_flat).apply {
            tooltipText = getString(R.string.eq_flat_hint)
            setOnClickListener { setEqualizer(Equalizer.FLAT) }
        }
        findViewById<View>(R.id.eq_presets).setOnClickListener { presetMenu(it) }
    }

    private fun setBand(band: Int, gain: Int) {
        setEqualizer(session.eq.toMutableList().also { it[band] = gain })
    }

    private fun setEqualizer(gains: List<Int>) {
        session.eq = Equalizer.clamp(gains)
        if (!Equalizer.isFlat(session.eq)) session.eqOn = true
        applyEqualizer()
    }

    private fun applyEqualizer() {
        Engine.setEqualizer((if (session.eqOn) session.eq else Equalizer.FLAT).toIntArray())
        showSound()
    }

    private fun showSound() {
        channelsBox.setSelection(CHANNELS.indexOf(session.channels).coerceAtLeast(0))
        filterBox.setSelection(FILTERS.indexOf(session.filter).coerceAtLeast(0))
        channelsBox.isEnabled = !loaded || Engine.channels() == 2
        for ((i, knob) in eqKnobs.withIndex()) knob.show(session.eq[i])
        eqOn.isChecked = session.eqOn
        eqCurve.gains = session.eq
        eqCurve.on = session.eqOn
        // La pestaña, del color del resaltado mientras el ecualizador cambia el sonido
        val active = session.eqOn && !Equalizer.isFlat(session.eq)
        tabSound.text = getString(R.string.sound) + if (active) " · EQ" else ""
        if (!showingSound) tabSound.setTextColor(if (active) palette.wave else palette.faint)
    }

    // Los ajustes del ecualizador: los de py-slowdown y los propios; guardar el de ahora, cambiarle el nombre a uno
    // propio o quitarlo
    private fun ownPresets() = Equalizer.readPresets(prefs.getString("eq_presets", null))

    private fun presetMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val own = ownPresets()
        val all = Equalizer.PRESETS.map { (key, gains) -> getString(PRESET_NAMES.getValue(key)) to gains } + own
        for ((i, preset) in all.withIndex()) {
            popup.menu.add(0, i, i, preset.first).apply {
                isCheckable = true
                isChecked = preset.second == session.eq
            }
        }
        popup.menu.add(1, SAVE_PRESET, all.size, R.string.eq_save_preset)
        if (own.isNotEmpty()) {
            popup.menu.add(1, RENAME_PRESET, all.size + 1, R.string.eq_rename_preset)
            popup.menu.add(1, REMOVE_PRESET, all.size + 2, R.string.eq_remove_preset)
        }
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                SAVE_PRESET -> ask(getString(R.string.eq_preset_name), "") { name ->
                    if (name.isNotEmpty()) {
                        prefs.edit().putString("eq_presets", Equalizer.writePresets(Equalizer.withPreset(own, name, session.eq))).apply()
                    }
                }
                RENAME_PRESET -> AlertDialog.Builder(this)
                    .setTitle(R.string.eq_rename_preset)
                    .setItems(own.map { it.first }.toTypedArray()) { _, which -> renamePreset(own, own[which].first) }
                    .show()
                REMOVE_PRESET -> AlertDialog.Builder(this)
                    .setTitle(R.string.eq_remove_preset)
                    .setItems(own.map { it.first }.toTypedArray()) { _, which ->
                        prefs.edit().putString("eq_presets", Equalizer.writePresets(own.filterIndexed { i, _ -> i != which })).apply()
                    }
                    .show()
                else -> all.getOrNull(item.itemId)?.let { setEqualizer(it.second) }
            }
            true
        }
        popup.show()
    }

    // El nombre nuevo de un ajuste propio, con el viejo propuesto; si ya hay otro con ese nombre, se pregunta antes
    // de reemplazarlo
    private fun renamePreset(own: List<Pair<String, List<Int>>>, old: String) {
        ask(getString(R.string.eq_new_preset_name), old) { name ->
            if (name.isEmpty() || name == old) return@ask
            val save = { prefs.edit().putString("eq_presets", Equalizer.writePresets(Equalizer.renamed(own, old, name))).apply() }
            if (own.none { it.first == name }) {
                save()
            } else {
                AlertDialog.Builder(this)
                    .setTitle(R.string.eq_rename_preset)
                    .setMessage(getString(R.string.eq_preset_exists, name))
                    .setPositiveButton(R.string.eq_replace) { _, _ -> save() }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        }
    }

    // El menú de una perilla (mantener el dedo en ella): sus valores de costumbre, el de ahora marcado, y volver al
    // de siempre
    private fun knobMenu(knob: Knob, values: List<Int>, choose: (Int) -> Unit) {
        val popup = PopupMenu(this, knob)
        val shown = values.filter { it in knob.minimum..knob.maximum }
        for ((i, v) in shown.withIndex()) {
            popup.menu.add(0, i, i, knob.format(v)).apply {
                isCheckable = true
                isChecked = v == knob.value
            }
        }
        popup.menu.add(1, shown.size, shown.size, getString(R.string.back_to, knob.format(knob.home)))
        popup.setOnMenuItemClickListener { item ->
            choose(shown.getOrNull(item.itemId) ?: knob.home)
            true
        }
        popup.show()
    }

    private fun symmetric(steps: List<Int>) = (steps + steps.map { -it } + 0).distinct().sorted()

    private fun signed(unit: String): (Int) -> String = { value ->
        val sign = if (value > 0) "+" else if (value < 0) "−" else ""
        "$sign${kotlin.math.abs(value)}$unit"
    }

    // Un botón que, mantenido, se repite (como en el ordenador)
    private fun repeating(button: View, action: () -> Unit) {
        val again = object : Runnable {
            override fun run() {
                action()
                handler.postDelayed(this, 300)
            }
        }
        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    action()
                    handler.postDelayed(again, 500)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    handler.removeCallbacks(again)
                    if (event.actionMasked == MotionEvent.ACTION_UP) view.performClick()
                }
            }
            true
        }
    }

    private fun updateSkipDescriptions() {
        backButton.contentDescription = getString(R.string.back, skip)
        forwardButton.contentDescription = getString(R.string.forward, skip)
        backButton.tooltipText = backButton.contentDescription
        forwardButton.tooltipText = forwardButton.contentDescription
    }

    // --- abrir y cerrar

    // (lo descargado de YouTube está en MediaStore, y la app que lo guardó lo lee sin permiso aparte)
    private fun hasPermission(uri: Uri) =
        uri.scheme == "file" || uri.authority == MediaStore.AUTHORITY ||
            contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }

    private fun pick() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*", "application/ogg"))
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, PICK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(request, result, data)
        if (result != RESULT_OK) return
        val target = data?.data ?: return
        when (request) {
            PICK -> {
                try {
                    contentResolver.takePersistableUriPermission(target, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                    // (algunos proveedores no lo permiten: se puede tocar igual, pero no reabrir)
                }
                open(target)
            }
            EXPORT -> writeBookmarks(target)
            EXPORT_SLX -> writeSlx(target)
            EXPORT_AUDIO -> exportAudioTo(target)
            IMPORT_SLX -> readSlx(target)
            PICK_FOR_SESSION -> {
                try {
                    contentResolver.takePersistableUriPermission(target, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                }
                waiting?.let { (session, done) -> open(target, session, done) }
                waiting = null
            }
            TREE -> {
                contentResolver.takePersistableUriPermission(target,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                prefs.edit().putString("slx_tree", target.toString()).apply()
                save(announce = true)
            }
        }
    }

    private fun describe(uri: Uri): Source {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "audio"
        var size = -1L
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.let { name = it }
                        if (!cursor.isNull(1)) size = cursor.getLong(1)
                    }
                }
        } catch (_: Exception) {
        }
        return Source(uri.toString(), name, size)
    }

    // --- abrir de YouTube, como Archivo > Abrir de YouTube de py-slowdown: yt-dlp, que va en el APK, descarga el
    // audio a Música/Slowdown, y se abre

    private val ytdlp by lazy { YtDlp(this) }
    private var fetching = false  // si yt-dlp descarga (o se pone al día) ahora

    // The YouTube link copied, or "" if the clipboard holds none
    private fun clipboardLink(): String {
        val clip = (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        return Youtube.linkIn(clip.getItemAt(0).coerceToText(this)?.toString() ?: "") ?: ""
    }

    // Lo que otra app comparte (ACTION_SEND): si trae el enlace de un video de YouTube, se abre; si no, se dice
    private fun shared(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND) return false
        val id = Youtube.linkIn(intent.getStringExtra(Intent.EXTRA_TEXT) ?: "")?.let(Youtube::videoId)
        if (id != null) openYoutube(id)
        else Toast.makeText(this, R.string.no_link_shared, Toast.LENGTH_LONG).show()
        return true
    }

    // Menu > Open from YouTube: the link (the one copied, if any), and where the audio goes
    private fun askYoutube() {
        if (fetching) return
        val field = EditText(this).apply {
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            hint = "https://www.youtube.com/watch?v=…"
            setText(clipboardLink())
        }
        val label = TextView(this).apply { text = getString(R.string.youtube_link) }
        val note = TextView(this).apply {
            text = getString(R.string.youtube_note, ytdlp.version)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(8), 0, 0)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(label)
            addView(field)
            addView(note)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.youtube_title)
            .setView(box)
            .setPositiveButton(R.string.download_open, null)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.update_ytdlp) { _, _ -> updateYtDlp() }
            .show()
        // (un enlace que no sirve deja el diálogo abierto, con el error en el campo)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val id = Youtube.videoId(field.text.toString())
            if (id == null) {
                field.error = getString(R.string.not_youtube_link)
                return@setOnClickListener
            }
            dialog.dismiss()
            openYoutube(id)
        }
    }

    // Ctrl+V: el video cuyo enlace está copiado, sin el diálogo
    private fun pasteLink() {
        val id = Youtube.videoId(clipboardLink())
        if (id == null) Toast.makeText(this, R.string.clipboard_no_link, Toast.LENGTH_SHORT).show()
        else openYoutube(id)
    }

    // Una ventanita con su barra, mientras yt-dlp trabaja; Cancelar lo detiene
    private fun youtubeProgress(text: String): Triple<AlertDialog, android.widget.ProgressBar, TextView> {
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            isIndeterminate = true
        }
        val line = TextView(this).apply {
            this.text = text
            maxLines = 3
            setPadding(0, 0, 0, dp(8))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
            addView(line)
            addView(bar)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.youtube_title)
            .setView(box)
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> ytdlp.stop() }
            .show()
        return Triple(dialog, bar, line)
    }

    /** Open the audio of the YouTube video ID: the one already in Music/Slowdown, or downloaded now. */
    private fun openYoutube(id: String) {
        if (fetching) return
        YtDlp.downloaded(this, id)?.let {
            open(it)
            return
        }
        fetching = true
        ytdlp.begin()
        val first = ytdlp.needsPreparing()
        val progress = Youtube.Progress(SystemClock.elapsedRealtime(),
            if (first) Youtube.Phase.PREPARING else Youtube.Phase.STARTING)
        val (dialog, bar, line) = youtubeProgress(getString(if (first) R.string.preparing_ytdlp else R.string.ytdlp_starting))
        bar.isIndeterminate = false
        // (con el servicio, la descarga sigue aunque se vuelva a YouTube o se apague la pantalla)
        DownloadService.start(this, line.text.toString())
        var audio = ""
        val title = java.util.concurrent.atomic.AtomicReference<String?>(null)
        var shown = -1  // (la notificación cambia con cada centésima entera, no con cada línea)
        // Cada 200 ms: la barra, la fase en palabras y, al descargar, los MB
        val tick = object : Runnable {
            override fun run() {
                if (!fetching || isDestroyed) return
                val at = progress.at(SystemClock.elapsedRealtime())
                bar.progress = (at * 1000).toInt()
                val name = title.get()
                line.text = when (progress.phase) {
                    Youtube.Phase.PREPARING -> getString(R.string.preparing_ytdlp)
                    Youtube.Phase.STARTING -> getString(R.string.ytdlp_starting)
                    Youtube.Phase.READING -> getString(R.string.ytdlp_reading)
                    Youtube.Phase.SOLVING -> getString(R.string.ytdlp_solving)
                    Youtube.Phase.DOWNLOADING -> {
                        val head = if (name != null) getString(R.string.downloading_title, name)
                                   else getString(R.string.downloading_youtube)
                        if (progress.total > 0) head + "\n" + getString(R.string.downloading_bytes,
                            megabytes(progress.done), megabytes(progress.total)) else head
                    }
                }
                if ((at * 100).toInt() != shown) {
                    shown = (at * 100).toInt()
                    DownloadService.update(this@MainActivity, line.text.toString().substringBefore("\n"), at)
                }
                handler.postDelayed(this, 200)
            }
        }
        handler.post(tick)
        thread(name = "youtube") {
            val result = runCatching {
                val file = ytdlp.download(id, progress, titled = { title.set(it) }, heard = { audio = it })
                YtDlp.keep(this, file)
            }
            handler.post {
                fetching = false
                handler.removeCallbacks(tick)
                DownloadService.stop(this)
                if (isDestroyed) return@post
                dialog.dismiss()
                result.onSuccess { uri ->
                    open(uri)
                    if (audio.isNotEmpty()) Toast.makeText(this, getString(R.string.downloaded_youtube, audio), Toast.LENGTH_LONG).show()
                }
                result.onFailure { e -> if (e !is YtDlp.Cancelled) youtubeFailed(id, e) }
            }
        }
    }

    // Bytes as megabytes with one decimal, in the language of the phone (3.4, or 3,4 in Spanish)
    private fun megabytes(bytes: Long) = String.format(java.util.Locale.getDefault(), "%.1f", bytes / 1e6)

    // What went wrong; and, only when yt-dlp failed in a way a newer one may not, the offer to update it
    // (YouTube changes often). The network, a private video or the saving are not yt-dlp's fault.
    private fun youtubeFailed(id: String, e: Throwable) {
        val why = e.message ?: e.javaClass.simpleName
        android.util.Log.w("Slowdown", "Open from YouTube failed: $why", e)
        val update = e is YtDlp.Failure && e.update
        val text = getString(R.string.cannot_download, Youtube.watchUrl(id), why)
        val dialog = AlertDialog.Builder(this).setTitle(R.string.youtube_title)
        if (update) {
            val help = if ((e as YtDlp.Failure).solver) R.string.youtube_solver else R.string.youtube_old
            dialog.setMessage(text + "\n\n" + getString(help))
                .setPositiveButton(R.string.update_ytdlp) { _, _ -> updateYtDlp() }
                .setNegativeButton(R.string.cancel, null)
        } else {
            dialog.setMessage(text).setPositiveButton(R.string.ok, null)
        }
        dialog.show()
    }

    // Menu > Update yt-dlp: to its newest stable release, from its own page on GitHub
    private fun updateYtDlp() {
        if (fetching) return
        fetching = true
        ytdlp.begin()
        val before = ytdlp.version
        val (dialog, _, line) = youtubeProgress(getString(R.string.updating_ytdlp, before))
        DownloadService.start(this, line.text.toString())
        thread(name = "yt-dlp update") {
            val result = runCatching { ytdlp.update() }
            handler.post {
                fetching = false
                DownloadService.stop(this)
                if (isDestroyed) return@post
                dialog.dismiss()
                result.onSuccess { now ->
                    val text = if (now == before) getString(R.string.ytdlp_newest, now) else getString(R.string.ytdlp_updated, now)
                    Toast.makeText(this, text, Toast.LENGTH_LONG).show()
                }
                result.onFailure { e ->
                    if (e !is YtDlp.Cancelled) Toast.makeText(this, getString(R.string.cannot_update_ytdlp,
                        e.message ?: e.javaClass.simpleName), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // OVERRIDE: lo que se toma en lugar del .slx (de otro .slx), y se guarda luego en
    // él; DONE, lo que se dice entonces
    private fun open(target: Uri, override: Session? = null, done: String? = null) {
        if (opening) return
        save()
        Engine.pause()
        forgetNotes()
        opening = true
        loaded = false
        val described = describe(target)
        title = described.name
        hint.text = getString(R.string.reading, described.name)
        hint.visibility = View.VISIBLE
        thread(name = "open") {
            val error = try {
                contentResolver.openAssetFileDescriptor(target, "r").use { afd ->
                    if (afd == null) "unreadable"
                    else Engine.nativeOpen(afd.parcelFileDescriptor.fd, afd.startOffset, afd.declaredLength)
                }
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            val kept = override ?: stores().firstNotNullOfOrNull { folder ->
                try { Sidecar.load(described, folder) } catch (_: Exception) { null }
            }
            handler.post {
                opening = false
                if (error != null) {
                    showEmpty()
                    val text = if (error == "output") getString(R.string.cannot_play, described.name)
                    else getString(R.string.cannot_read, described.name, error)
                    Toast.makeText(this, text, Toast.LENGTH_LONG).show()
                    if (prefs.getString("last", null) == target.toString()) prefs.edit().remove("last").apply()
                    return@post
                }
                uri = target
                source = described
                prefs.edit().putString("last", target.toString()).apply()
                tapped = null
                summarized = false
                remember(Recent(target.toString(), described.name, FloatArray(Recents.COLUMNS)))
                loaded(kept ?: Session())
                if (override != null) {
                    save()
                    done?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
                }
            }
        }
    }

    // La ventana vuelve a lo que suena: lo de la sesión, sin tocar el motor
    private fun attach() {
        title = source?.name ?: getString(R.string.app_name)
        hint.visibility = View.GONE
        waveform.rate = Engine.rate()
        waveform.duration = 0.0
        waveform.duration = Engine.duration()
        volumeKnob.show(session.volume ?: NORMAL_VOLUME)
        waveform.selection = session.selection
        waveform.pitchTrack = session.pitchTrack
        showTone()
        showSelection()
        showRepeat()
        waveform.update(Engine.position())
        chosen = -1
        showSpeed()
        showPitch()
        showMarks()
        showCount()
        showSound()
        showPlaying()
        updateMenu()
    }

    private fun loaded(kept: Session) {
        loaded = true
        Playback.forget()
        session = kept
        hint.visibility = View.GONE
        waveform.rate = Engine.rate()
        waveform.duration = 0.0
        waveform.duration = Engine.duration()
        Engine.setFormants(session.formants)
        applyHearing()
        session.eq = Equalizer.clamp(session.eq)
        applyEqualizer()
        session.speed = Engine.clampSpeed(session.speed)
        Engine.setSpeed(session.speed)
        session.pitch = session.pitch.coerceIn(-Engine.MAX_PITCH, Engine.MAX_PITCH)
        Engine.setPitch(session.pitch)
        session.volume?.let { kept ->
            if (kept > NORMAL_VOLUME) {
                // (de py-slowdown 1.3, más fuerte que la grabación: con el refuerzo, lo que suena casi igual)
                boost.isChecked = true
                session.volume = minOf(NORMAL_VOLUME, (kept / sqrt(boostFactor())).roundToInt())
            }
        }
        volumeKnob.show(session.volume ?: NORMAL_VOLUME)
        applyVolume()
        setSelection(session.selection, save = false)
        waveform.pitchTrack = session.pitchTrack
        Engine.setTone(Playback.tone)
        showTone()
        if (session.position > 0) Engine.seek(session.position)
        waveform.update(session.position)
        chosen = -1
        showSpeed()
        showPitch()
        showMarks()
        showCount()
        updateMenu()
        PlaybackService.update(this)  // (la notificación, si la hay, muestra el archivo nuevo)
    }

    private fun showEmpty() {
        loaded = false
        title = getString(R.string.app_name)
        hint.text = getString(R.string.open_hint)
        waveform.duration = 0.0
        waveform.bookmarks = emptyList()
        waveform.loops = emptyList()
        waveform.selection = null
        waveform.pitchTrack = null
        // La pantalla de inicio: las grabaciones de hace poco (gris la que ya no está); sin ellas, la explicación
        waveform.recentsTitle = getString(R.string.recent_recordings)
        waveform.recents = recents().map { it to reachable(Uri.parse(it.uri)) }
        hint.visibility = if (waveform.recents.isEmpty()) View.VISIBLE else View.GONE
        showClock("0:00.0 / 0:00.0")
        status.text = ""
        session = Session()
        chosen = -1
        showSpeed()
        showPitch()
        showMarks()
        showSelection()
        Engine.setEqualizer(Equalizer.FLAT.toIntArray())
        showSound()
        updateMenu()
    }

    // --- las grabaciones de hace poco: la pantalla de inicio

    private var summarized = false  // si la de ahora ya tiene su figura

    // Cuántas se recuerdan: lo elegido en el menú, o diez
    private fun recentCount() = prefs.getInt("recent_count", Recents.DEFAULT)

    private fun recents() = Recents.read(prefs.getString("recents", null), recentCount())

    private fun remember(recent: Recent) {
        val keep = recentCount()
        prefs.edit().putString("recents", Recents.write(Recents.opened(recents(), recent, keep), keep)).apply()
    }

    // Menu > Open a recent recording: the same list as the start screen, the newest first; grey the ones that
    // are no longer there (deleted, or their permission gone), as on the start screen
    private fun fillRecent(menu: Menu) {
        val list = menu.findItem(R.id.open_recent)?.subMenu ?: return
        list.clear()
        val recents = recents()
        recents.forEachIndexed { i, r -> enable(list.add(Menu.NONE, RECENT_ITEM + i, i, r.name), reachable(Uri.parse(r.uri))) }
        if (recents.isEmpty()) list.add(Menu.NONE, Menu.NONE, 0, R.string.none_recent).isEnabled = false
        // Al final, en un grupo aparte, vaciar la lista (pregunta antes)
        else list.add(RECENT_CLEAR_GROUP, RECENT_CLEAR, recents.size, R.string.clear_recent)
    }

    // Menu > Recent recordings list: how many are kept (5 to 30; a smaller number forgets the oldest at once),
    // and a button to clear the list, after asking
    private fun chooseRecentCount() {
        val choices = Recents.CHOICES
        AlertDialog.Builder(this)
            .setTitle(R.string.recent_count)
            .setNeutralButton(R.string.clear_recent) { _, _ -> clearRecent() }
            .setNegativeButton(R.string.cancel, null)
            .setSingleChoiceItems(choices.map { it.toString() }.toTypedArray(), choices.indexOf(recentCount())) { dialog, which ->
                val keep = choices[which]
                val kept = recents().take(keep)
                prefs.edit().putInt("recent_count", keep).putString("recents", Recents.write(kept, keep)).apply()
                // (sin archivo, la pantalla de inicio muestra ya la lista nueva)
                if (!loaded) showEmpty()
                dialog.dismiss()
            }
            .show()
    }

    // La figura de la onda de lo abierto, cuando está leído hasta su final
    private fun summarize() {
        if (summarized || !loaded || !Engine.done()) return
        summarized = true
        val target = uri ?: return
        val name = source?.name ?: return
        val peaks = FloatArray(2 * Recents.COLUMNS)
        Engine.peaks(0.0, Engine.duration() * Engine.rate() / Recents.COLUMNS, peaks)
        remember(Recent(target.toString(), name, Recents.summary(peaks)))
    }

    private fun reachable(target: Uri): Boolean {
        if (!hasPermission(target)) return false
        return try {
            contentResolver.openAssetFileDescriptor(target, "r")?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    // Olvidar todas las grabaciones recientes (no los archivos ni sus .slx), si se confirma
    private fun clearRecent() {
        if (recents().isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_recent)
            .setMessage(R.string.clear_recent_ask)
            .setPositiveButton(R.string.clear_recent) { _, _ ->
                prefs.edit().remove("recents").apply()
                if (!loaded) showEmpty()
                Toast.makeText(this, R.string.recent_cleared, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onRecent(recent: Recent) {
        open(Uri.parse(recent.uri))
    }

    private fun closeFile() {
        save()
        Engine.pause()
        forgetNotes()
        Playback.forget()
        Engine.nativeClose()
        loaded = false
        PlaybackService.update(this)
        uri = null
        source = null
        prefs.edit().remove("last").apply()
        showEmpty()
    }

    private fun save(announce: Boolean = false) {
        // En la carpeta elegida, si la hay, y siempre en la de la aplicación
        val (shown, errors) = Playback.save(this)
        for (error in errors) Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        if (announce && shown != null) Toast.makeText(this, getString(R.string.saved, shown), Toast.LENGTH_SHORT).show()
    }

    // --- tocar

    private fun toggle() {
        if (!loaded) {
            pick()
            return
        }
        Playback.toggle(this)
        showPlaying()
    }

    private fun seek(seconds: Double) {
        if (!loaded) return
        Playback.seek(this, seconds)
        waveform.update(Engine.position())
        showPauseMark()
    }

    // Seguir desde la última pausa (Mayús+Espacio, o el botón de tocar mantenido); sin pausa, tocar sin más
    private fun continuePlaying() {
        if (!loaded) return
        if (Engine.playing()) return
        Playback.continuePlaying(this)
        showPlaying()
    }

    // La última pausa, mientras no suena (y no es la posición misma): desde allí sigue Seguir desde la pausa
    private fun showPauseMark() {
        val paused = Playback.pausedAt?.takeIf { !Engine.playing() && abs(it - Engine.position()) > 0.01 }
        waveform.pauseMark = paused
    }

    private fun jump(seconds: Double) {
        if (loaded) seek(Engine.position() + seconds)
    }

    // ANNOUNCE: el valor, grande un momento sobre la onda (cambiado con el teclado o un menú, no con la perilla)
    private fun setSpeed(speed: Double, fromKnob: Boolean = false, announce: Boolean = false) {
        session.speed = Engine.clampSpeed(Math.round(speed * 100) / 100.0)
        Engine.setSpeed(session.speed)
        if (!fromKnob) showSpeed()
        if (announce && loaded) waveform.flash("${(session.speed * 100).roundToInt()}%")
    }

    private fun announcePitch() {
        if (!loaded) return
        val st = semitoneKnob.format(semitoneKnob.value).trim()
        waveform.flash(if (centKnob.value != 0) "$st ${centKnob.format(centKnob.value)}" else st)
    }

    // Deshacer los cambios del sonido: velocidad 100 %, la altura de la grabación, sin formantes, los dos canales sin
    // filtro y el ecualizador plano, de una vez; el volumen se queda
    private fun resetSound() {
        setSpeed(1.0)
        setPitch(0, 0)
        session.formants = false
        Engine.setFormants(false)
        session.eq = Equalizer.FLAT
        session.eqOn = true
        setHearing("both", "none")
        applyEqualizer()
        updateMenu()
        if (loaded) waveform.flash(getString(R.string.sound_reset))
    }

    private fun selectAll() {
        if (loaded && Engine.duration() > 0) setSelection(0.0 to Engine.duration())
    }

    private fun zoomToSelection() {
        session.selection?.let { (a, b) -> waveform.zoomTo(a, b) }
    }

    // --- el reloj: lo pasado, lo que falta, o (con un primer pulso) el compás y el pulso

    private fun clockText(position: Double, length: Double): String {
        val mode = prefs.getString("clock", "elapsed")
        val first = Playback.firstBeat()
        if (mode == "bars" && first != null) {
            val count = Playback.countIn(this)
            val beats = prefs.getInt("countin_beats", 4).coerceIn(1, CountInRules.MAX_BEATS)
            val where = CountInRules.barAndBeat(position, first, count.bpm.toDouble(), beats)
            return if (where == null) getString(R.string.before_first_beat) else getString(R.string.bar_beat, where.first, where.second)
        }
        if (mode == "remaining") return "−${TimeFormat.long(maxOf(0.0, length - position))} / ${TimeFormat.long(length)}"
        return "${TimeFormat.long(position)} / ${TimeFormat.long(length)}"
    }

    private fun switchClock() {
        val modes = if (Playback.firstBeat() != null) listOf("elapsed", "remaining", "bars") else listOf("elapsed", "remaining")
        val now = prefs.getString("clock", "elapsed")
        val next = modes.getOrNull(modes.indexOf(now) + 1) ?: modes[0]
        prefs.edit().putString("clock", next).apply()
        if (loaded) showClock(clockText(Engine.position(), Engine.duration()))
    }

    // (el compás y el pulso, más largos que el tiempo, en una letra menor: la fila no se sale de la pantalla)
    private fun showClock(text: String) {
        if (time.text.toString() == text) return
        time.text = text
        time.textSize = if (text.length > 20) 14f else 18f
    }

    private fun showSpeed() {
        speedKnob.show((session.speed * 100).roundToInt())
    }

    private fun speedMenu(anchor: View) {
        // Las velocidades de siempre, con la de ahora marcada si está entre ellas
        val popup = PopupMenu(this, anchor)
        val now = (session.speed * 100).roundToInt()
        for ((i, percent) in SPEED_PRESETS.withIndex()) {
            popup.menu.add(0, i, i, "$percent%").apply {
                isCheckable = true
                isChecked = percent == now
            }
        }
        popup.setOnMenuItemClickListener { item ->
            setSpeed(SPEED_PRESETS[item.itemId] / 100.0, announce = true)
            true
        }
        popup.show()
    }

    private fun setPitch(semitones: Int, cents: Int) {
        val whole = semitones.coerceIn(-Engine.MAX_PITCH.toInt(), Engine.MAX_PITCH.toInt())
        session.pitch = (whole + cents.coerceIn(-MAX_CENTS, MAX_CENTS) / 100.0).coerceIn(-Engine.MAX_PITCH, Engine.MAX_PITCH)
        Engine.setPitch(session.pitch)
        showPitch()
    }

    private fun showPitch() {
        // Los semitonos y los cents: los cents como decimales de la altura (−2,30: −2 st, −30 ¢)
        val whole = session.pitch.toInt()
        val cents = Math.round((session.pitch - whole) * 100).toInt()
        semitoneKnob.show(whole)
        centKnob.show(cents)
        originalPitch.isEnabled = session.pitch != 0.0
    }

    private fun setVolume(value: Int) {
        session.volume = value
        applyVolume()
    }

    // Por cuánto multiplica el sonido el refuerzo: uno de BOOSTS, elegido en el menú (como en py-slowdown)
    private fun boostFactor(): Double = prefs.getFloat("volume_boost_factor", BOOST.toFloat()).toDouble()
        .let { saved -> BOOSTS.firstOrNull { kotlin.math.abs(it - saved) < 1e-6 } ?: BOOST }

    private fun setBoostFactor(factor: Double) {
        prefs.edit().putFloat("volume_boost_factor", factor.toFloat()).apply()
        applyVolume()
        updateMenu()
    }

    private fun gain(value: Int): Double =
        // Una curva cuadrada (los pasos de la perilla suenan más parejos al oído), por el refuerzo si está puesto
        (value / 100.0) * (value / 100.0) * (if (boost.isChecked) boostFactor() else 1.0)

    private fun applyVolume() {
        val value = volumeKnob.value
        val factor = boostFactor()
        Engine.setVolume(gain(value))
        // (en rojo desde el primer valor que, con el refuerzo, pasa del sonido de la grabación: 75 % con ×1,8)
        volumeKnob.warn = if (boost.isChecked) ceil(100 / sqrt(factor)).toInt() - 1 else null
        var tip = getString(R.string.volume_value, value)
        if (boost.isChecked) tip += " " + getString(R.string.boosted, number(factor))
        if (gain(value) > 1.0) tip += " " + getString(R.string.louder)
        volumeKnob.tooltipText = tip + "; " + getString(R.string.volume_home)
        boost.tooltipText = getString(R.string.boost_hint, number(factor))
    }

    private fun showPlaying() {
        val playing = Engine.playing()
        playButton.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        playButton.contentDescription = getString(when {
            playing -> R.string.pause_back
            Playback.fromPause(this) && Playback.pausedAt != null -> R.string.play_from_pause_button
            else -> R.string.play
        })
        playButton.tooltipText = playButton.contentDescription
        showPauseMark()
        // Mientras suena, la pantalla no se apaga (se practica mirándola)
        if (playing) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private var trackingShown = false  // (el avance del seguimiento de la altura, en lugar del de la lectura)

    // Cada cuadro de la pantalla: la posición, el tiempo y el final
    private val ticker = object : Choreographer.FrameCallback {
        private var wasPlaying = false
        private var decoding = false

        override fun doFrame(frameTimeNanos: Long) {
            if (loaded) {
                val here = Engine.position()
                waveform.update(here)
                showClock(clockText(here, Engine.duration()))
                val done = Engine.done()
                if (!done || decoding) {
                    decoding = !done
                    waveform.duration = Engine.duration()
                    val total = Engine.duration() * Engine.rate()
                    status.text = if (done) "" else "${(100 * Engine.decoded() / maxOf(1.0, total)).roundToInt()} %"
                    if (done) applyRepeat()  // (el archivo entero se repite cuando está leído hasta su final)
                }
                if (tracking) status.text = getString(R.string.tracking, (100 * Engine.trackProgress()).roundToInt())
                else if (trackingShown && done) status.text = ""
                trackingShown = tracking
                if (done && !summarized) summarize()
                // El pulso de la cuenta previa, grande sobre la onda (antes del primer golpe, nada)
                val counting = Engine.counting()
                waveform.count = if (counting >= 100) counting / 100 else null
                if (Playback.takeEnded() || wasPlaying != Engine.playing()) {
                    wasPlaying = Engine.playing()
                    showPlaying()
                }
                showPauseMark()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    // --- la selección y la repetición

    private fun selectionEdge(start: Boolean) {
        // A: la selección empieza aquí (y acaba donde acababa, o al final); B: acaba aquí
        if (!loaded) return
        val here = Engine.position()
        val current = session.selection
        val next = if (start) here to (current?.second?.takeIf { it > here } ?: Engine.duration())
        else (current?.first?.takeIf { it < here } ?: 0.0) to here
        setSelection(if (next.second - next.first > 0.05) next else null)
    }

    private fun setSelection(selection: Pair<Double, Double>?, save: Boolean = true) {
        if (selection != session.selection && found != null) {
            found = null  // (la nota hallada era de la selección de antes)
            hearButton.isEnabled = false
        }
        session.selection = selection
        waveform.selection = selection
        applyRepeat()
        showSelection()
        updateMenu()
        if (save) save()
    }

    private fun setRepeat(on: Boolean) {
        session.repeat = on
        if (on && session.selection == null && loaded) {
            Toast.makeText(this, R.string.repeat_whole, Toast.LENGTH_SHORT).show()
        }
        applyRepeat()
    }

    private fun applyRepeat() {
        // La selección, o el archivo entero si no hay (cuando esté leído hasta su final)
        val selection = session.selection
        if (loaded) {
            when {
                session.repeat && selection != null -> Engine.setLoop(selection.first, selection.second)
                session.repeat && Engine.done() -> Engine.setLoop(0.0, Engine.duration())
                Engine.looping() && !session.repeat -> Engine.setLoop(-1.0, -1.0)
            }
        }
        showRepeat()
    }

    // --- la exportación del audio: como suena, en WAV o M4A

    private data class ExportChoice(val range: Pair<Double, Double>?, val m4a: Boolean, val heard: Boolean)
    private var exportChoice: ExportChoice? = null

    private fun exportAudioDialog() {
        if (!loaded) return
        if (!Engine.done()) {
            Toast.makeText(this, R.string.still_reading, Toast.LENGTH_SHORT).show()
            return
        }
        val selection = session.selection
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        fun label(text: Int) = TextView(this).apply { setText(text); setPadding(0, dp(8), 0, 0) }
        val what = android.widget.RadioGroup(this)
        val whole = android.widget.RadioButton(this).apply { id = View.generateViewId(); setText(R.string.export_whole) }
        val part = android.widget.RadioButton(this).apply {
            id = View.generateViewId()
            text = selection?.let { getString(R.string.export_selection, TimeFormat.long(it.first), TimeFormat.long(it.second)) } ?: ""
            isEnabled = selection != null
        }
        what.addView(whole)
        what.addView(part)
        what.check(if (selection != null) part.id else whole.id)
        val format = android.widget.RadioGroup(this)
        val wav = android.widget.RadioButton(this).apply { id = View.generateViewId(); setText(R.string.format_wav) }
        val m4a = android.widget.RadioButton(this).apply { id = View.generateViewId(); setText(R.string.format_m4a) }
        format.addView(wav)
        format.addView(m4a)
        format.check(if (prefs.getBoolean("export_m4a", false)) m4a.id else wav.id)
        val heard = CheckBox(this).apply { setText(R.string.export_heard); isChecked = prefs.getBoolean("export_heard", true) }
        val st = semitoneKnob.format(semitoneKnob.value) + if (centKnob.value != 0) " " + centKnob.format(centKnob.value) else ""
        val note = TextView(this).apply {
            text = getString(R.string.export_note, number(session.speed), st)
            setPadding(0, dp(8), 0, 0)
        }
        box.addView(label(R.string.export_what))
        box.addView(what)
        box.addView(label(R.string.export_format))
        box.addView(format)
        box.addView(heard)
        box.addView(note)
        AlertDialog.Builder(this)
            .setTitle(R.string.export_audio_title)
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton(R.string.export) { _, _ ->
                val choice = ExportChoice(if (what.checkedRadioButtonId == part.id) selection else null,
                    format.checkedRadioButtonId == m4a.id, heard.isChecked)
                prefs.edit().putBoolean("export_m4a", choice.m4a).putBoolean("export_heard", choice.heard).apply()
                exportChoice = choice
                val stem = source?.name?.substringBeforeLast('.') ?: "audio"
                val speed = if (session.speed != 1.0) " (${Math.round(session.speed * 100)}%)" else ""
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = if (choice.m4a) "audio/mp4" else "audio/wav"
                    putExtra(Intent.EXTRA_TITLE, "$stem$speed.${if (choice.m4a) "m4a" else "wav"}")
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, EXPORT_AUDIO)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun exportAudioTo(target: Uri) {
        val choice = exportChoice ?: return
        val name = describe(target).name
        val pfd = try {
            contentResolver.openFileDescriptor(target, "rw")
        } catch (e: Exception) {
            null
        }
        if (pfd == null) {
            Toast.makeText(this, getString(R.string.cannot_export, name, "?"), Toast.LENGTH_LONG).show()
            return
        }
        val channels = if (choice.heard) CHANNELS.indexOf(session.channels).coerceAtLeast(0) else 0
        val filter = if (choice.heard) FILTERS.indexOf(session.filter).coerceAtLeast(0) else 0
        val eq = if (choice.heard && session.eqOn) session.eq else Equalizer.FLAT
        val volume = volumeKnob.value
        val gain = if (choice.heard) (volume / 100.0) * (volume / 100.0) * (if (boost.isChecked) boostFactor() else 1.0) else 1.0
        val (start, end) = choice.range ?: (0.0 to -1.0)
        val failed = Engine.exportStart(pfd.fd, if (choice.m4a) 1 else 0, start, end, session.speed, session.pitch,
            session.formants, prefs.getInt("quality", Engine.QUALITY_HIGH), channels, filter, eq.toIntArray(), gain)
        pfd.close()  // (el motor tiene su propia copia)
        if (failed != null) {
            Toast.makeText(this, getString(R.string.cannot_export, name, failed), Toast.LENGTH_LONG).show()
            return
        }
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.exporting, name))
            .setView(bar)
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> Engine.exportCancel() }
            .show()
        val poll = object : Runnable {
            override fun run() {
                bar.progress = (Engine.exportProgress() * 1000).toInt()
                if (!Engine.exportDone()) {
                    handler.postDelayed(this, 200)
                    return
                }
                dialog.dismiss()
                val error = Engine.exportError()
                Engine.exportRelease()
                if (error == null) {
                    Toast.makeText(this@MainActivity, getString(R.string.exported, name), Toast.LENGTH_SHORT).show()
                } else {
                    // (lo que quedó a medias se borra)
                    try { android.provider.DocumentsContract.deleteDocument(contentResolver, target) } catch (_: Exception) { }
                    if (error != "cancelled") Toast.makeText(this@MainActivity, getString(R.string.cannot_export, name, error), Toast.LENGTH_LONG).show()
                }
            }
        }
        handler.post(poll)
    }

    // --- cómo se oye: los nombres son los del .slx de py-slowdown

    private fun applyHearing() {
        Engine.setHearing(CHANNELS.indexOf(session.channels).coerceAtLeast(0), FILTERS.indexOf(session.filter).coerceAtLeast(0))
    }

    // Desde el menú Oír o desde el panel Sonido: los dos dicen siempre lo mismo
    private fun setHearing(channels: String, filter: String) {
        session.channels = channels
        session.filter = filter
        applyHearing()
        updateMenu()
        showSound()
    }

    // --- la cuenta previa

    private fun setCountOn(on: Boolean) {
        Playback.setCountIn(this, Playback.countIn(this).copy(on = on))
        showCount()
    }

    private fun showCount() {
        val on = Playback.countIn(this).on
        countButton.imageTintList = if (on) ColorStateList.valueOf(palette.wave) else null
        countButton.setBackgroundColor(if (on) (palette.wave and 0x00ffffff) or 0x33000000 else Color.TRANSPARENT)
    }

    // Un golpe con el pulso de la música: el tempo de la grabación (si sigue la velocidad, lo oído a esa velocidad)
    private fun tap(): Int? {
        val heard = tapTempo.tap(System.nanoTime() / 1e9)
        if (heard == null) {
            Toast.makeText(this, R.string.tap_again, Toast.LENGTH_SHORT).show()
            return null
        }
        val follow = prefs.getBoolean("countin_follow", true)
        val bpm = CountInRules.recordingTempo(heard, session.speed, follow)
        Playback.setCountIn(this, Playback.countIn(this).copy(bpm = bpm))
        tapped = Math.round(heard).toInt()
        Toast.makeText(this, getString(R.string.tempo_taps, bpm, tapTempo.taps), Toast.LENGTH_SHORT).show()
        return bpm
    }

    // El primer pulso de la grabación aquí: un marcador propio, uno solo por archivo
    private fun firstBeatHere() {
        if (!loaded) return
        val here = Math.round(Engine.position() * 1000) / 1000.0
        session.bookmarks.forEach { it.firstBeat = false }
        val near = session.bookmarks.firstOrNull { kotlin.math.abs(it.time - here) < 0.05 }
        if (near != null) near.firstBeat = true else session.bookmarks.add(Bookmark(here, "", true))
        changed()
    }

    private fun countDialog() {
        val count = Playback.countIn(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        fun row(label: Int, view: View): View = LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply { setText(label) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(view)
        }
        val on = android.widget.Switch(this).apply { setText(R.string.count_toggle); isChecked = count.on }
        val beats = android.widget.NumberPicker(this).apply {
            minValue = 1
            maxValue = CountInRules.MAX_BEATS
            value = prefs.getInt("countin_beats", 4).coerceIn(1, CountInRules.MAX_BEATS)
        }
        val bpm = android.widget.NumberPicker(this).apply {
            minValue = CountInRules.MIN_BPM
            maxValue = CountInRules.MAX_BPM
            value = count.bpm.coerceIn(CountInRules.MIN_BPM, CountInRules.MAX_BPM)
            wrapSelectorWheel = false
        }
        // Marcar: muestra el tempo oído mientras se marca («…» tras el primer golpe), y lo guarda hasta otro archivo
        val tapButton = Button(this).apply {
            text = tapped?.let { getString(R.string.tap_bpm, it) } ?: getString(R.string.tap)
            minEms = 5
            tooltipText = getString(R.string.tap_hint)
            setOnClickListener {
                val got = tap()
                if (got != null) bpm.value = got
                text = tapped?.takeIf { got != null }?.let { getString(R.string.tap_bpm, it) } ?: "…"
            }
        }
        val follow = CheckBox(this).apply {
            setText(R.string.follow_speed)
            isChecked = prefs.getBoolean("countin_follow", true)
        }
        val offset = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(String.format(java.util.Locale.ROOT, "%.2f", count.offset))
            minEms = 4
        }
        val summary = TextView(this).apply { setPadding(0, dp(8), 0, 0) }
        fun explain() {
            val tempo = CountInRules.tempo(bpm.value, session.speed, follow.isChecked)
            var text = getString(R.string.count_summary, number(session.speed), beats.value, Math.round(tempo).toInt())
            Playback.firstBeat()?.let { text += " " + getString(R.string.first_beat_grid, TimeFormat.long(it)) }
            summary.text = text
            offset.isEnabled = Playback.firstBeat() == null  // (con un primer pulso, el desfase lo da él)
        }
        beats.setOnValueChangedListener { _, _, _ -> explain() }
        bpm.setOnValueChangedListener { _, _, _ -> explain() }
        follow.setOnCheckedChangeListener { _, _ -> explain() }
        box.addView(on)
        box.addView(row(R.string.clicks, beats))
        box.addView(row(R.string.tempo_bpm, LinearLayout(this).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            addView(bpm)
            addView(tapButton)
        }))
        box.addView(follow)
        box.addView(row(R.string.recording_offset, offset))
        box.addView(summary)
        explain()
        AlertDialog.Builder(this)
            .setTitle(R.string.count_in)
            .setView(android.widget.ScrollView(this).apply { addView(box) })
            .setPositiveButton(R.string.ok) { _, _ ->
                val seconds = offset.text.toString().replace(',', '.').toDoubleOrNull() ?: count.offset
                prefs.edit().putInt("countin_beats", beats.value).putBoolean("countin_follow", follow.isChecked).apply()
                Playback.setCountIn(this, CountIn(on.isChecked, bpm.value,
                    seconds.coerceIn(-CountInRules.MAX_OFFSET, CountInRules.MAX_OFFSET)))
                showCount()
                save()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showRepeat() {
        waveform.repeating = session.repeat && session.selection != null
        repeatButton.isActivated = session.repeat
        repeatButton.imageTintList = if (session.repeat) ColorStateList.valueOf(palette.wave) else null
        repeatButton.setBackgroundColor(if (session.repeat) (palette.wave and 0x00ffffff) or 0x33000000 else Color.TRANSPARENT)
    }

    private fun showSelection() {
        val selection = session.selection
        selectionLabel.text = if (selection == null) getString(R.string.selection_none)
        else getString(R.string.selection, TimeFormat.long(selection.first), TimeFormat.long(selection.second))
    }

    override fun onSelect(start: Double, end: Double) {
        setSelection(start to end)
    }

    override fun onSeek(seconds: Double) {
        seek(seconds)
    }

    override fun onBookmarkAt(seconds: Double) {
        addBookmark(seconds)
    }

    // Un bucle tocado al pie de la onda: se elige, se repite y se va a su principio
    override fun onLoop(loop: Loop) {
        setSelection(loop.start to loop.end)
        setRepeat(true)
        seek(loop.start)
        if (showingLoops) {
            chosen = sortedLoops().indexOf(loop)
            table.notifyDataSetChanged()
        }
    }

    // --- las notas: la nota de la selección, la altura seguida y el tono de referencia (como en py-slowdown)

    private val noteNames by lazy { getString(R.string.note_names).split(" ") }
    private var found: NoteFound? = null  // lo hallado en la selección (o desde la posición)
    private var tracking = false  // se sigue la altura, en un hilo
    private var trackJob = 0  // (el último: lo de uno detenido no se dibuja)
    private var finding = false
    private var showingTone = false  // (mientras los mandos muestran el tono, sin cambiarlo otra vez)

    private fun noteName(midi: Int) = Notes.name(midi, noteNames)

    private fun tuningName(hz: Double) = getString(R.string.tuning_name, number(hz))

    private fun bindNotes() {
        noteFound = findViewById(R.id.note_found)
        noteDetail = findViewById(R.id.note_detail)
        spectrum = findViewById(R.id.spectrum)
        trackButton = findViewById(R.id.track_pitch)
        hearButton = findViewById(R.id.hear_note)
        toneOn = findViewById(R.id.tone_on)
        toneChord = findViewById(R.id.tone_chord)
        toneTimbre = findViewById(R.id.tone_timbre)
        tuningBox = findViewById(R.id.tuning)
        waveform.noteNames = noteNames
        if (!Playback.toneRead) {
            Playback.tone = readTone()
            Playback.toneRead = true
        }
        spectrum.tooltipText = getString(R.string.spectrum_hint)
        findViewById<Button>(R.id.find_note).apply {
            tooltipText = getString(R.string.find_button_hint)
            setOnClickListener { findNote() }
        }
        hearButton.tooltipText = getString(R.string.hear_hint)
        hearButton.setOnClickListener { toneToFound() }
        trackButton.tooltipText = getString(R.string.track_hint)
        trackButton.setOnClickListener { trackPitch() }
        toneOn.tooltipText = getString(R.string.tone_on_hint)
        toneOn.setOnCheckedChangeListener { _, on -> if (!showingTone) setTone(Playback.tone.copy(on = on)) }
        findViewById<View>(R.id.tone_down).setOnClickListener { setTone(Playback.tone.copy(midi = Playback.tone.midi - 1)) }
        findViewById<View>(R.id.tone_up).setOnClickListener { setTone(Playback.tone.copy(midi = Playback.tone.midi + 1)) }
        for (id in listOf(R.id.tone_down, R.id.tone_up)) findViewById<View>(id).let { it.tooltipText = it.contentDescription }
        // Las perillas del tono: su nota (un semitono por paso, los Do marcados), sus cents y su volumen
        toneNote = Knob(this).apply {
            minimum = Notes.LOWEST_TONE
            maximum = Notes.HIGHEST_TONE
            home = ToneSettings().midi
            ticks = (minimum..maximum).filter { Math.floorMod(it, 12) == 0 }
            format = { noteName(it) }
            tooltipText = getString(R.string.tone_note_hint)
            onChange = { setTone(Playback.tone.copy(midi = it)) }
            onMenu = { knobMenu(it, TONE_CHOICES) { v -> setTone(Playback.tone.copy(midi = v)) } }
        }
        toneCents = Knob(this).apply {
            minimum = -MAX_CENTS
            maximum = MAX_CENTS
            top = 0
            ticks = (minimum..maximum).filter { it % 10 == 0 }
            format = signed(" ¢")
            tooltipText = getString(R.string.tone_cents_hint)
            onChange = { setTone(Playback.tone.copy(cents = it)) }
            onMenu = { knobMenu(it, symmetric(CENT_CHOICES)) { v -> setTone(Playback.tone.copy(cents = v)) } }
        }
        toneVolume = Knob(this).apply {
            minimum = 0
            maximum = 100
            home = ToneSettings().volume
            ticks = VOLUME_TICKS
            format = { "$it%" }
            tooltipText = getString(R.string.tone_volume_hint)
            onChange = { setTone(Playback.tone.copy(volume = it)) }
            onMenu = { knobMenu(it, listOf(10, 25, 50, 75, 100)) { v -> setTone(Playback.tone.copy(volume = v)) } }
        }
        val row = findViewById<LinearLayout>(R.id.tone_knobs)
        for ((knob, name) in listOf(toneNote to R.string.tone_note, toneCents to R.string.tone_cents,
            toneVolume to R.string.tone_volume)) {
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                addView(knob)
                addView(TextView(this@MainActivity).apply {
                    setText(name)
                    textSize = 11f
                    gravity = android.view.Gravity.CENTER
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        fun spinner(box: Spinner, names: List<String>, chosen: (Int) -> Unit) {
            box.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, names).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            box.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    if (!showingTone) chosen(position)
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        spinner(toneChord, listOf(R.string.chord_note, R.string.chord_fifth, R.string.chord_octave, R.string.chord_major,
            R.string.chord_minor).map { getString(it) }) { i -> setTone(Playback.tone.copy(chord = Notes.CHORDS[i])) }
        spinner(toneTimbre, listOf(R.string.timbre_pure, R.string.timbre_soft, R.string.timbre_bright).map { getString(it) }) { i ->
            setTone(Playback.tone.copy(timbre = Notes.TIMBRES[i]))
        }
        spinner(tuningBox, Notes.TUNINGS.map { tuningName(it) }) { i -> setTuning(Notes.TUNINGS[i]) }
        tuningBox.tooltipText = getString(R.string.tuning_hint)
        showTone()
        showFound(null, null)
    }

    // El tono como quedó (apagado al empezar)
    private fun readTone(): ToneSettings {
        val default = ToneSettings()
        val chord = prefs.getString("tone_chord", default.chord) ?: default.chord
        val timbre = prefs.getString("tone_timbre", default.timbre) ?: default.timbre
        val a4 = prefs.getFloat("tone_a4", default.a4.toFloat()).toDouble()
        return ToneSettings(
            midi = prefs.getInt("tone_midi", default.midi).coerceIn(Notes.LOWEST_TONE, Notes.HIGHEST_TONE),
            cents = prefs.getInt("tone_cents", 0).coerceIn(-MAX_CENTS, MAX_CENTS),
            chord = if (chord in Notes.CHORDS) chord else default.chord,
            timbre = if (timbre in Notes.TIMBRES) timbre else default.timbre,
            volume = prefs.getInt("tone_volume", default.volume).coerceIn(0, 100),
            a4 = Notes.TUNINGS.firstOrNull { abs(it - a4) < 0.01 } ?: default.a4,
        )
    }

    /** The reference tone as WANTED: it sounds at once, if on (only with a file open), and the panel and the menu
     * show it. */
    private fun setTone(wanted: ToneSettings) {
        var tone = wanted.copy(midi = wanted.midi.coerceIn(Notes.LOWEST_TONE, Notes.HIGHEST_TONE))
        if (tone.on && !loaded) tone = tone.copy(on = false)
        val before = Playback.tone
        if (tone == before) {
            showTone()
            return
        }
        Playback.tone = tone
        Engine.setTone(tone)
        // El servicio de reproducción lo sigue: al sonar, el tono sigue con la pantalla bloqueada, y la notificación
        // lo dice y trae un botón para callarlo
        PlaybackService.update(this, starting = tone.on && !before.on)
        prefs.edit().putInt("tone_midi", tone.midi).putInt("tone_cents", tone.cents).putString("tone_chord", tone.chord)
            .putString("tone_timbre", tone.timbre).putInt("tone_volume", tone.volume).putFloat("tone_a4", tone.a4.toFloat())
            .apply()
        showTone()
        if (tone.on && loaded && (tone.midi != before.midi || tone.cents != before.cents || tone.chord != before.chord)) {
            waveform.flash("${noteName(tone.midi)} ${Notes.centsText(tone.cents.toDouble())}".trimEnd())
        }
    }

    private fun showTone() {
        if (!::toneNote.isInitialized) return
        val tone = Playback.tone
        showingTone = true
        toneOn.isChecked = tone.on
        toneNote.show(tone.midi)
        toneCents.show(tone.cents)
        toneVolume.show(tone.volume)
        toneChord.setSelection(Notes.CHORDS.indexOf(tone.chord).coerceAtLeast(0), false)
        toneTimbre.setSelection(Notes.TIMBRES.indexOf(tone.timbre).coerceAtLeast(0), false)
        tuningBox.setSelection(Notes.TUNINGS.indexOf(tone.a4).coerceAtLeast(0), false)
        showingTone = false
        for (view in listOf<View>(toneOn, toneNote, toneCents, toneVolume, toneChord, toneTimbre,
            findViewById(R.id.find_note), findViewById(R.id.tone_down), findViewById(R.id.tone_up), trackButton)) {
            view.isEnabled = loaded
        }
        hearButton.isEnabled = loaded && found?.found == true
        trackButton.setText(if (tracking) R.string.stop_tracking else R.string.track_pitch)
        // La pestaña, del color del resaltado mientras suena el tono
        if (!showingNotes) tabNotes.setTextColor(if (tone.on) palette.wave else palette.faint)
        updateMenu()
    }

    /** The frequency of A4: for the tone and the names of the notes found. */
    private fun setTuning(a4: Double) {
        if (a4 == Playback.tone.a4) return
        setTone(Playback.tone.copy(a4 = a4))
        waveform.pitchA4 = a4  // (las notas de la curva, con los nombres de esta afinación)
        if (found != null) findNote()  // (los mismos hertz, con otros nombres y otros cents)
    }

    private fun where(start: Double, end: Double?) =
        if (end == null) TimeFormat.long(start) else "${TimeFormat.long(start)} – ${TimeFormat.long(end)}"

    /** Finds the main note of the selection (or of the two seconds from the position), writes it on the selection
     * and shows it, with its spectrum, in the panel Notes. */
    private fun findNote() {
        if (!loaded || finding) return
        val selection = session.selection
        val (start, end) = selection ?: (Engine.position() to Engine.position() + 2.0)
        val a4 = Playback.tone.a4
        val pitch = session.pitch
        finding = true
        if (!showingNotes) showNotesTab()
        thread(name = "find note") {
            val result = NoteFound.of(Engine.findNote(start, end, a4))
            handler.post {
                finding = false
                if (!loaded || session.selection != selection) return@post  // (otro archivo, u otra selección)
                found = result
                showFound(result, where(start, if (selection != null) end else null), pitch)
                val text = result?.takeIf { it.found }?.let { Notes.text(it.hz, a4, noteNames) }
                    ?: getString(R.string.no_clear_note)
                if (selection != null) waveform.note = text else waveform.flash(text)
                showTone()
            }
        }
    }

    // Lo hallado en WHERE (un tiempo o dos), con el cambio de altura de la reproducción (PITCH, semitonos); o la
    // explicación, si aún no se buscó
    private fun showFound(result: NoteFound?, where: String?, pitch: Double = 0.0) {
        val a4 = Playback.tone.a4
        if (result == null || where == null) {
            noteFound.text = "—"
            noteDetail.text = if (where == null) getString(R.string.find_hint) else getString(R.string.no_clear_note_at, where)
            spectrum.clear()
            return
        }
        val peaks = result.peaks.map { (hz, _) ->
            val (midi, cents) = Notes.nearest(hz, a4)
            hz to "${noteName(midi)} ${"%+d".format(Math.rint(cents).toInt())}"
        }
        spectrum.show(result.freqs, result.levels, peaks, if (result.found) result.hz else 0.0)
        if (!result.found) {
            noteFound.text = "—"
            noteDetail.text = getString(R.string.no_clear_note_at, where)
            return
        }
        noteFound.text = Notes.text(result.hz, a4, noteNames)
        val lines = mutableListOf("${"%.1f".format(result.hz)} Hz · $where")
        if (result.others.isNotEmpty()) lines += getString(R.string.also_notes, result.others.joinToString(", ") { noteName(it) })
        if (abs(pitch) >= 0.005) {
            lines += getString(R.string.heard_as, Notes.text(result.hz * Math.pow(2.0, pitch / 12), a4, noteNames))
        }
        noteDetail.text = lines.joinToString("\n")
    }

    /** The reference tone on the note found, as it is heard (the pitch of playback moved too), on. */
    private fun toneToFound() {
        val result = found?.takeIf { it.found } ?: return
        val exact = 69 + 12 * kotlin.math.log2(result.hz / Playback.tone.a4) + session.pitch
        var midi = Math.rint(exact).toInt()
        while (midi < Notes.LOWEST_TONE) midi += 12
        while (midi > Notes.HIGHEST_TONE) midi -= 12
        setTone(Playback.tone.copy(midi = midi, cents = Math.rint((exact - Math.rint(exact)) * 100).toInt(), on = true))
    }

    /** Tracks the pitch of the selection, or of the part in view, in a thread: its curve and its notes are drawn
     * over the waveform when it ends, and kept in the .slx. While it runs, the same stops it. */
    private fun trackPitch() {
        if (!loaded) return
        if (tracking) {
            Engine.trackCancel()
            tracking = false
            Toast.makeText(this, R.string.tracking_stopped, Toast.LENGTH_SHORT).show()
            showTone()
            return
        }
        val (start, end) = session.selection ?: waveform.visibleRange()
        if (end - start < Notes.MIN_NOTE) return
        if (!Engine.done() && Engine.decoded() < end * Engine.rate()) {
            Toast.makeText(this, R.string.still_reading, Toast.LENGTH_SHORT).show()
            return
        }
        val opened = uri
        val job = ++trackJob
        tracking = true
        showTone()
        thread(name = "track pitch") {
            val track = PitchTrack.of(Engine.trackPitch(start, end))
            handler.post {
                if (!tracking || job != trackJob || uri != opened || !loaded) return@post  // (detenido, u otro archivo)
                tracking = false
                showTone()
                track ?: return@post
                val place = where(track.start, track.end)
                if (!track.found) {
                    Toast.makeText(this, getString(R.string.no_clear_pitch, place), Toast.LENGTH_LONG).show()
                    return@post
                }
                session.pitchTrack = track
                waveform.pitchA4 = Playback.tone.a4
                waveform.pitchTrack = track
                Toast.makeText(this, resources.getQuantityString(R.plurals.notes_at, track.notes.size, track.notes.size, place), Toast.LENGTH_SHORT).show()
                updateMenu()
                save()
            }
        }
    }

    /** Notes > Clear the pitch curve: no curve over the waveform (and none in the .slx). */
    private fun clearPitch() {
        if (session.pitchTrack == null) return
        session.pitchTrack = null
        waveform.pitchTrack = null
        updateMenu()
        save()
    }

    // Al cerrar el archivo (o abrir otro): el tono calla, lo hallado se olvida, el seguimiento se detiene
    private fun forgetNotes() {
        if (tracking) Engine.trackCancel()
        tracking = false
        found = null
        if (Playback.tone.on) {
            Playback.tone = Playback.tone.copy(on = false)
            Engine.setTone(Playback.tone)
        }
        waveform.note = null
        waveform.pitchTrack = null
        if (::noteFound.isInitialized) showFound(null, null)
        showTone()
    }

    // --- el panel de los marcadores y los bucles

    private fun showTab(loops: Boolean, sound: Boolean = false, notes: Boolean = false) {
        showingLoops = loops && !sound && !notes
        showingSound = sound && !notes
        showingNotes = notes
        val panel = showingSound || notes  // (en lugar de la tabla y sus botones)
        chosen = -1
        for ((tab, on) in listOf(tabBookmarks to (!loops && !panel), tabLoops to showingLoops, tabSound to showingSound,
            tabNotes to notes)) {
            tab.setTextColor(if (on) palette.text else palette.faint)
            tab.setBackgroundColor(if (on) palette.base else Color.TRANSPARENT)
            tab.paint.isFakeBoldText = on
            tab.invalidate()
        }
        // El sonido, en lugar de la tabla y sus botones
        findViewById<View>(R.id.table).visibility = if (panel) View.GONE else View.VISIBLE
        findViewById<View>(R.id.panel_buttons).visibility = if (panel) View.GONE else View.VISIBLE
        soundPanel.visibility = if (showingSound) View.VISIBLE else View.GONE
        notesPanel.visibility = if (notes) View.VISIBLE else View.GONE
        findViewById<TextView>(R.id.panel_title).setText(when {
            notes -> R.string.notes
            showingSound -> R.string.sound
            else -> R.string.bookmarks_and_loops
        })
        headerTime.text = getString(R.string.time)
        exportButton.isEnabled = !loops
        table.notifyDataSetChanged()
        if (::eqCurve.isInitialized) showSound()
    }

    private fun showSoundTab() = showTab(loops = false, sound = true)

    private fun showNotesTab() = showTab(loops = false, notes = true)

    private fun choose(position: Int) {
        chosen = position
        table.notifyDataSetChanged()
        if (showingLoops) {
            // Un bucle: se elige su trecho y se repite
            val loop = sortedLoops().getOrNull(position) ?: return
            setSelection(loop.start to loop.end)
            setRepeat(true)
            seek(loop.start)
        } else {
            session.bookmarks.getOrNull(position)?.let { seek(it.time) }
        }
    }

    private fun sortedLoops() = session.loops.sortedWith(compareBy({ it.start }, { it.end }))

    private val table = object : BaseAdapter() {
        override fun getCount() = if (showingLoops) session.loops.size else session.bookmarks.size
        override fun getItem(position: Int): Any = if (showingLoops) sortedLoops()[position] else session.bookmarks[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                minimumHeight = dp(40)
                gravity = android.view.Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    fontFeatureSettings = "tnum"
                    setPadding(dp(6), 0, dp(10), 0)
                })
                addView(TextView(context).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            val left = row.getChildAt(0) as TextView
            val right = row.getChildAt(1) as TextView
            if (showingLoops) {
                val loop = sortedLoops()[position]
                left.text = "${TimeFormat.long(loop.start)} – ${TimeFormat.long(loop.end)}"
                right.text = loop.label
            } else {
                val mark = session.bookmarks[position]
                left.text = TimeFormat.long(mark.time)
                right.text = if (mark.firstBeat) (if (mark.label.isEmpty()) "1" else "1 · ${mark.label}") else mark.label
            }
            // La fila elegida, como en el ordenador: con el color del resaltado y el texto en blanco
            val on = position == chosen
            row.setBackgroundColor(if (on) palette.wave else Color.TRANSPARENT)
            val ink = if (on) Color.WHITE else palette.text
            left.setTextColor(ink)
            right.setTextColor(ink)
            return row
        }
    }

    private fun ask(title: String, initial: String, done: (String) -> Unit) {
        val field = EditText(this).apply {
            setText(initial)
            setSelection(initial.length)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = true
        }
        val box = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(field, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(R.string.ok) { _, _ -> done(field.text.toString().trim()) }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        field.requestFocus()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun changed() {
        showMarks()
        save()
    }

    private fun addBookmark(seconds: Double) {
        if (!loaded) return
        val mark = Bookmark(Math.round(seconds * 1000) / 1000.0)
        session.bookmarks.add(mark)
        if (showingLoops || showingSound || showingNotes) showTab(loops = false)
        changed()
        chosen = session.bookmarks.indexOf(mark)
        table.notifyDataSetChanged()
        list.smoothScrollToPosition(chosen)
        ask(getString(R.string.bookmark_at, TimeFormat.long(mark.time)), "") { label ->
            mark.label = label
            changed()
        }
    }

    private fun edit(position: Int) {
        if (showingLoops) {
            val loop = sortedLoops().getOrNull(position) ?: return
            ask(getString(R.string.loop_name, TimeFormat.long(loop.start), TimeFormat.long(loop.end)), loop.label) {
                loop.label = it
                changed()
            }
            return
        }
        val mark = session.bookmarks.getOrNull(position) ?: return
        val items = arrayOf(getString(R.string.rename), getString(R.string.first_beat), getString(R.string.remove))
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.bookmark_at, TimeFormat.long(mark.time)))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> ask(getString(R.string.bookmark_at, TimeFormat.long(mark.time)), mark.label) {
                        mark.label = it
                        changed()
                    }
                    1 -> {
                        // (uno solo por archivo)
                        val was = mark.firstBeat
                        session.bookmarks.forEach { it.firstBeat = false }
                        mark.firstBeat = !was
                        changed()
                    }
                    2 -> {
                        session.bookmarks.remove(mark)
                        chosen = -1
                        changed()
                    }
                }
            }
            .show()
    }

    private fun removeChosen() {
        if (chosen < 0) return
        if (showingLoops) sortedLoops().getOrNull(chosen)?.let { session.loops.remove(it) }
        else session.bookmarks.getOrNull(chosen)?.let { session.bookmarks.remove(it) }
        chosen = -1
        changed()
    }

    private fun saveLoop() {
        val selection = session.selection
        if (!loaded || selection == null) {
            Toast.makeText(this, R.string.no_selection, Toast.LENGTH_SHORT).show()
            return
        }
        val (a, b) = selection
        ask(getString(R.string.loop_name, TimeFormat.long(a), TimeFormat.long(b)), "") { label ->
            session.loops.add(Loop(Math.round(a * 1000) / 1000.0, Math.round(b * 1000) / 1000.0, label))
            if (!showingLoops) showTab(loops = true)
            changed()
        }
    }

    private fun showMarks() {
        session.bookmarks.sortBy { it.time }
        waveform.bookmarks = session.bookmarks.toList()
        waveform.loops = session.loops.toList()
        if (chosen >= table.count) chosen = -1
        table.notifyDataSetChanged()
    }

    // Los marcadores como texto, uno por línea: el tiempo, un tabulador y el nombre (como py-slowdown)
    private fun exportBookmarks() {
        val source = source ?: return
        if (session.bookmarks.isEmpty()) return
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, source.name.substringBeforeLast('.') + ".bookmarks.txt")
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, EXPORT)
    }

    private fun writeBookmarks(target: Uri) {
        val source = source ?: return
        try {
            contentResolver.openOutputStream(target, "wt")?.use {
                it.write(exportText(session.bookmarks, source.name).toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, getString(R.string.saved, describe(target).name), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, e.message ?: e.toString(), Toast.LENGTH_LONG).show()
        }
    }

    // --- el menú

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        this.menu = menu
        updateMenu()
        return true
    }

    private fun updateMenu() {
        val menu = menu ?: return
        menu.findItem(R.id.formants).isChecked = session.formants
        menu.findItem(when (prefs.getString("control_size", DEFAULT_CONTROL_SIZE)) {
            "normal" -> R.id.size_normal
            "larger" -> R.id.size_larger
            else -> R.id.size_large
        }).isChecked = true
        val quality = prefs.getInt("quality", Engine.QUALITY_HIGH)
        menu.findItem(when (quality) {
            Engine.QUALITY_LIGHT -> R.id.quality_light
            Engine.QUALITY_R2 -> R.id.quality_r2
            else -> R.id.quality_high
        }).isChecked = true
        for (id in listOf(R.id.save, R.id.close, R.id.export_slx, R.id.export_audio, R.id.select_all,
            R.id.find_note_item, R.id.track_pitch_item, R.id.tone_item)) {
            enable(menu.findItem(id), loaded)
        }
        // Las notas: el tono (encendido o no), seguir la altura o dejar de hacerlo, las afinaciones
        menu.findItem(R.id.tone_item).isChecked = Playback.tone.on
        menu.findItem(R.id.track_pitch_item).setTitle(if (tracking) R.string.stop_tracking else R.string.track_pitch)
        enable(menu.findItem(R.id.track_pitch_item), loaded)
        enable(menu.findItem(R.id.clear_pitch), loaded && session.pitchTrack != null)
        enable(menu.findItem(R.id.tone_found), loaded && found?.found == true)
        menu.findItem(R.id.tunings).subMenu?.let { tunings ->
            if (tunings.size() == 0) {
                Notes.TUNINGS.forEachIndexed { i, hz -> tunings.add(TUNING_GROUP, TUNING_ITEM + i, i, tuningName(hz)) }
                tunings.setGroupCheckable(TUNING_GROUP, true, true)
            }
            tunings.findItem(TUNING_ITEM + Notes.TUNINGS.indexOf(Playback.tone.a4))?.isChecked = true
        }
        enable(menu.findItem(R.id.zoom_selection), loaded && session.selection != null)
        enable(menu.findItem(R.id.continue_pause), loaded && !Engine.playing() && Playback.pausedAt != null)
        menu.findItem(R.id.from_pause).isChecked = Playback.fromPause(this)
        // Cómo se oye: los canales (no con un archivo mono) y el filtro
        menu.findItem(HEAR_CHANNELS.entries.firstOrNull { it.value == session.channels }?.key ?: R.id.hear_both).isChecked = true
        menu.findItem(HEAR_FILTERS.entries.firstOrNull { it.value == session.filter }?.key ?: R.id.hear_none).isChecked = true
        for (id in HEAR_CHANNELS.keys) enable(menu.findItem(id), !loaded || Engine.channels() == 2)
        // El refuerzo: ×1,2 … ×3, el de ahora marcado
        val boosts = menu.findItem(R.id.boost_factor).subMenu ?: return
        if (boosts.size() == 0) {
            BOOSTS.forEachIndexed { i, factor -> boosts.add(BOOST_GROUP, BOOST_ITEM + i, i, "×${number(factor)}") }
            boosts.setGroupCheckable(BOOST_GROUP, true, true)
        }
        val factor = boostFactor()
        // (solo el de ahora: en un grupo exclusivo, setChecked(false) también marca la opción)
        boosts.findItem(BOOST_ITEM + BOOSTS.indexOf(factor))?.isChecked = true
    }

    // Una opción que no se puede usar ahora: apagada, y gris a la vista (el tema del sistema de algunos teléfonos,
    // como los Motorola, la dibuja igual que las demás, y parecía no hacer nada)
    private fun enable(item: MenuItem, on: Boolean) {
        item.isEnabled = on
        val title = item.title?.toString() ?: return
        item.title = if (on) title else SpannableString(title).apply {
            setSpan(ForegroundColorSpan(disabledColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private val disabledColor by lazy {
        val attrs = obtainStyledAttributes(intArrayOf(android.R.attr.textColorPrimary))
        val color = attrs.getColor(0, Color.GRAY)
        attrs.recycle()
        Color.argb(97, Color.red(color), Color.green(color), Color.blue(color))  // (el 38 % de los textos apagados)
    }

    // (cada vez que se abre: la pausa cambia sin que el menú lo sepa)
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        updateMenu()
        fillRecent(menu)
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.continue_pause -> continuePlaying()
            R.id.from_pause -> {
                Playback.setFromPause(this, !Playback.fromPause(this))
                updateMenu()
                showPlaying()
            }
            R.id.open -> pick()
            R.id.open_youtube -> askYoutube()
            R.id.update_ytdlp -> updateYtDlp()
            R.id.formants -> {
                session.formants = !session.formants
                Engine.setFormants(session.formants)
                updateMenu()
            }
            R.id.size_normal -> setControlSize("normal")
            R.id.size_large -> setControlSize("large")
            R.id.size_larger -> setControlSize("larger")
            R.id.quality_high, R.id.quality_light, R.id.quality_r2 -> {
                val quality = when (item.itemId) {
                    R.id.quality_light -> Engine.QUALITY_LIGHT
                    R.id.quality_r2 -> Engine.QUALITY_R2
                    else -> Engine.QUALITY_HIGH
                }
                prefs.edit().putInt("quality", quality).apply()
                Engine.setQuality(quality)
                updateMenu()
            }
            in RECENT_ITEM until RECENT_ITEM + Recents.CHOICES.max() ->
                recents().getOrNull(item.itemId - RECENT_ITEM)?.let { open(Uri.parse(it.uri)) }
            R.id.recent_count -> chooseRecentCount()
            RECENT_CLEAR -> clearRecent()
            in BOOST_ITEM until BOOST_ITEM + BOOSTS.size -> setBoostFactor(BOOSTS[item.itemId - BOOST_ITEM])
            in TUNING_ITEM until TUNING_ITEM + Notes.TUNINGS.size -> setTuning(Notes.TUNINGS[item.itemId - TUNING_ITEM])
            R.id.find_note_item -> findNote()
            R.id.track_pitch_item -> trackPitch()
            R.id.clear_pitch -> clearPitch()
            R.id.tone_item -> setTone(Playback.tone.copy(on = !Playback.tone.on))
            R.id.tone_found -> toneToFound()
            R.id.notes_panel_item -> showNotesTab()
            R.id.skip -> {
                val choices = intArrayOf(1, 2, 3, 5, 10, 15, 30, 60)
                AlertDialog.Builder(this)
                    .setTitle(R.string.skip_length)
                    .setSingleChoiceItems(choices.map { getString(R.string.seconds, it) }.toTypedArray(),
                        choices.indexOf(skip)) { dialog, which ->
                        skip = choices[which]
                        prefs.edit().putInt("skip", skip).apply()
                        updateSkipDescriptions()
                        dialog.dismiss()
                    }
                    .show()
            }
            R.id.save -> save(announce = true)
            R.id.close -> closeFile()
            in HEAR_CHANNELS.keys -> setHearing(HEAR_CHANNELS.getValue(item.itemId), session.filter)
            in HEAR_FILTERS.keys -> setHearing(session.channels, HEAR_FILTERS.getValue(item.itemId))
            R.id.hear_equalizer -> showSoundTab()
            R.id.reset_sound -> resetSound()
            R.id.select_all -> selectAll()
            R.id.zoom_selection -> zoomToSelection()
            R.id.licenses -> showLicenses()
            R.id.export_audio -> exportAudioDialog()
            R.id.export_slx -> exportSlx()
            R.id.import_slx -> importSlx()
            R.id.slx_folder -> slxFolderDialog()
            R.id.about -> AlertDialog.Builder(this)
                .setTitle(R.string.about)
                .setMessage(getString(R.string.about_text, version))
                .setPositiveButton(R.string.ok, null)
                .show()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    // --- el .slx fuera de la aplicación: exportarlo, cargar uno, y la carpeta donde se guardan

    private fun exportSlx() {
        val source = source ?: return
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = TreeFolder.MIME
            putExtra(Intent.EXTRA_TITLE, Sidecar.names(source).first())  // (canción.slx, como en py-slowdown)
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, EXPORT_SLX)
    }

    private fun writeSlx(target: Uri) {
        val source = source ?: return
        session.position = Engine.position()
        try {
            contentResolver.openOutputStream(target, "wt")?.use {
                it.write(Sidecar.format(session, source, version).toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, getString(R.string.saved, describe(target).name), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, e.message ?: e.toString(), Toast.LENGTH_LONG).show()
        }
    }

    private fun importSlx() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, IMPORT_SLX)
    }

    private fun readSlx(target: Uri) {
        val text = try {
            contentResolver.openInputStream(target)?.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (_: Exception) {
            null
        }
        val kept = text?.let { Sidecar.read(it) }
        if (kept == null) {
            Toast.makeText(this, getString(R.string.not_slx, describe(target).name), Toast.LENGTH_LONG).show()
            return
        }
        val of = Sidecar.owner(text)?.second.orEmpty()
        // Sin una grabación abierta, se elige la suya
        val source = source
        if (!loaded || source == null) {
            chooseRecording(kept, of, getString(R.string.slx_loaded, describe(target).name))
            return
        }
        val apply = {
            loaded(kept)
            save(announce = true)
        }
        // Si es de otra grabación (por su nombre), se pregunta antes
        if (of.isEmpty() || of == source.name) apply()
        else AlertDialog.Builder(this)
            .setMessage(getString(R.string.slx_of_other, of, source.name))
            .setPositiveButton(R.string.ok) { _, _ -> apply() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // La grabación de un .slx leído, llamada RECORDING: se elige, y se abre con SESSION
    private fun chooseRecording(session: Session, recording: String, done: String) {
        waiting = session to done
        Toast.makeText(this, getString(R.string.choose_recording, recording.ifEmpty { "?" }), Toast.LENGTH_LONG).show()
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "video/*", "application/ogg"))
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, PICK_FOR_SESSION)
    }

    private fun slxFolderDialog() {
        val chosen = chosenFolder()
        val items = arrayOf(getString(R.string.slx_in_app),
            getString(R.string.slx_choose) + (chosen?.let { " (${it.label()})" } ?: ""))
        AlertDialog.Builder(this)
            .setTitle(R.string.slx_folder_title)
            .setSingleChoiceItems(items, if (chosen == null) 0 else 1) { dialog, which ->
                dialog.dismiss()
                if (which == 0) {
                    // (y deja el permiso sobre la carpeta, que ya no hace falta)
                    prefs.getString("slx_tree", null)?.let { tree ->
                        try {
                            contentResolver.releasePersistableUriPermission(Uri.parse(tree),
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                        } catch (_: SecurityException) {
                        }
                    }
                    prefs.edit().remove("slx_tree").apply()
                } else {
                    @Suppress("DEPRECATION")
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), TREE)
                }
            }
            .show()
    }

    // --- las licencias: lo que lleva el APK, y el texto de cada una (de sus assets)

    private fun showLicenses() {
        val rows = Licenses.components.map { c ->
            val version = if (c.name == "Slowdown") version else c.version
            val title = if (version.isEmpty()) c.name else "${c.name} $version"
            // (lo que no es un aviso de derechos, en el idioma de la interfaz)
            val note = when (c.name) {
                "minimp3" -> " · " + getString(R.string.lic_public_domain)
                "Material Icons" -> " (" + getString(R.string.lic_buttons) + ")"
                else -> ""
            }
            val holder = c.holder + if (c.name == "minimp3") note else ""
            val name = title + if (c.name == "Material Icons") note else ""
            "$name\n${c.license} · $holder"
        }.toTypedArray()
        val header = TextView(this).apply {
            text = getString(R.string.licenses_intro)
            setPadding(dp(24), dp(12), dp(24), dp(4))
        }
        AlertDialog.Builder(this)
            .setCustomTitle(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = getString(R.string.licenses)
                    setTextAppearance(android.R.style.TextAppearance_DeviceDefault_DialogWindowTitle)
                    setPadding(dp(24), dp(20), dp(24), 0)
                })
                addView(header)
            })
            .setItems(rows) { _, which -> showLicense(Licenses.components[which]) }
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun showLicense(component: Component) {
        val text = component.files.joinToString("\n\n" + "=".repeat(40) + "\n\n") { name ->
            try {
                Licenses.reflow(assets.open(name).bufferedReader().use { it.readText() })
            } catch (e: java.io.IOException) {
                name
            }
        }
        val body = TextView(this).apply {
            this.text = "${component.name}\n${component.holder}\n${component.license}\n${component.url}\n\n$text"
            textSize = 13f
            setTextIsSelectable(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        AlertDialog.Builder(this)
            .setTitle(component.license)
            .setView(android.widget.ScrollView(this).apply { addView(body) })
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    // --- el teclado (también un pedal que manda teclas) y los botones de los auriculares

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // Con un teclado, como en py-slowdown: Ctrl+V abre el enlace de YouTube copiado, Ctrl+Shift+O pide uno
        if (event.isCtrlPressed && keyCode == KeyEvent.KEYCODE_V) {
            pasteLink()
            return true
        }
        if (event.isCtrlPressed && event.isShiftPressed && keyCode == KeyEvent.KEYCODE_O) {
            askYoutube()
            return true
        }
        if (!loaded) return super.onKeyDown(keyCode, event)
        val shift = event.isShiftPressed
        val ctrl = event.isCtrlPressed
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE -> if (shift) continuePlaying() else toggle()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> toggle()
            KeyEvent.KEYCODE_MEDIA_PLAY -> if (!Engine.playing()) toggle()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> if (Engine.playing()) toggle()
            KeyEvent.KEYCODE_DPAD_LEFT -> when {
                ctrl -> nextBookmark(-1)
                shift -> jump(-1.0)
                else -> jump(-skip.toDouble())
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> when {
                ctrl -> nextBookmark(1)
                shift -> jump(1.0)
                else -> jump(skip.toDouble())
            }
            KeyEvent.KEYCODE_PAGE_UP -> nextBookmark(-1)
            KeyEvent.KEYCODE_PAGE_DOWN -> nextBookmark(1)
            KeyEvent.KEYCODE_MOVE_HOME -> seek(0.0)
            KeyEvent.KEYCODE_MOVE_END -> seek(Engine.duration())
            KeyEvent.KEYCODE_DPAD_UP -> if (ctrl) { setPitch(semitoneKnob.value + 1, centKnob.value); announcePitch() }
                else setSpeed(session.speed + SPEED_STEP, announce = true)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (ctrl) { setPitch(semitoneKnob.value - 1, centKnob.value); announcePitch() }
                else setSpeed(session.speed - SPEED_STEP, announce = true)
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS -> setSpeed(session.speed + SPEED_STEP, announce = true)
            KeyEvent.KEYCODE_MINUS -> setSpeed(session.speed - SPEED_STEP, announce = true)
            KeyEvent.KEYCODE_N -> when {
                ctrl && shift -> resetSound()
                shift -> { setPitch(0, 0); announcePitch() }
                else -> setSpeed(1.0, announce = true)
            }
            KeyEvent.KEYCODE_A -> if (ctrl) selectAll() else return super.onKeyDown(keyCode, event)
            KeyEvent.KEYCODE_Z -> zoomToSelection()
            KeyEvent.KEYCODE_S -> { Playback.stop(); showPlaying(); PlaybackService.update(this) }
            KeyEvent.KEYCODE_B -> addBookmark(Engine.position())
            KeyEvent.KEYCODE_I -> selectionEdge(start = true)
            KeyEvent.KEYCODE_O -> selectionEdge(start = false)
            KeyEvent.KEYCODE_L -> if (shift) saveLoop() else setRepeat(!session.repeat)
            KeyEvent.KEYCODE_C -> if (shift) firstBeatHere() else setCountOn(!Playback.countIn(this).on)
            KeyEvent.KEYCODE_T -> tap()
            KeyEvent.KEYCODE_K -> findNote()
            KeyEvent.KEYCODE_P -> trackPitch()
            KeyEvent.KEYCODE_R -> setTone(Playback.tone.copy(on = !Playback.tone.on))
            KeyEvent.KEYCODE_LEFT_BRACKET -> setTone(Playback.tone.copy(midi = Playback.tone.midi - 1))
            KeyEvent.KEYCODE_RIGHT_BRACKET -> setTone(Playback.tone.copy(midi = Playback.tone.midi + 1))
            KeyEvent.KEYCODE_ESCAPE -> setSelection(null)
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    private fun nextBookmark(direction: Int) {
        val here = Engine.position()
        val marks = session.bookmarks.map { it.time }.sorted()
        val target = if (direction > 0) marks.firstOrNull { it > here + 0.05 }
        else marks.lastOrNull { it < here - 0.5 } ?: 0.0
        target?.let { seek(it) }
    }

    companion object {
        private const val PICK = 1
        private const val EXPORT = 2
        private const val EXPORT_SLX = 3
        private const val IMPORT_SLX = 4
        private const val TREE = 5
        private const val EXPORT_AUDIO = 6
        private const val PICK_FOR_SESSION = 8
        private const val SAVE_PRESET = 1000
        private const val REMOVE_PRESET = 1001
        private const val RENAME_PRESET = 1002
        val CHANNELS = listOf("both", "left", "right", "mono", "no_centre")  // los nombres del .slx de py-slowdown
        val FILTERS = listOf("none", "bass", "no_bass")
        val SEMITONE_CHOICES = listOf(1, 2, 3, 5, 7, 12)  // los intervalos de costumbre, en el menú de la perilla
        val CENT_CHOICES = listOf(5, 10, 25, 50)
        val EQ_CHOICES = listOf(3, 6, 9, 12)
        private val PRESET_NAMES = mapOf("eq_flat" to R.string.eq_flat, "eq_bass_up" to R.string.eq_bass_up,
            "eq_bass_line" to R.string.eq_bass_line, "eq_voice" to R.string.eq_voice, "eq_bright" to R.string.eq_bright,
            "eq_warm" to R.string.eq_warm, "eq_hiss" to R.string.eq_hiss)
        const val SPEED_STEP = 0.05
        const val NORMAL_VOLUME = 100  // por ciento: el sonido de la grabación, lo más que da la perilla
        val BOOSTS = listOf(1.2, 1.5, 1.8, 2.0, 2.5, 3.0)  // por cuánto puede multiplicar el sonido el refuerzo
        const val BOOST = 1.8  // el de siempre; la perilla no cambia de número
        private const val BOOST_GROUP = 10
        private const val BOOST_ITEM = 100
        // El tamaño de los mandos: cuánto más grandes que en la disposición (Grande, el de omisión, desde la 1.7)
        val CONTROL_SIZES = mapOf("normal" to 1f, "large" to 1.15f, "larger" to 1.3f)
        const val DEFAULT_CONTROL_SIZE = "large"
        private const val TUNING_GROUP = 11
        private const val TUNING_ITEM = 200
        private const val RECENT_ITEM = 300  // las grabaciones de Abrir una grabación reciente
        private const val RECENT_CLEAR = 299  // y, al final de ellas, Vaciar la lista
        private const val RECENT_CLEAR_GROUP = 12
        // Las notas que el menú de la perilla de la nota del tono ofrece: el Do y el La de cada octava
        val TONE_CHOICES = (Notes.LOWEST_TONE..Notes.HIGHEST_TONE).filter { Math.floorMod(it, 12) in setOf(0, 9) }

        /** VALUE as the language of the phone writes it (1,8 in Spanish), without needless decimals. */
        fun number(value: Double, locale: java.util.Locale = java.util.Locale.getDefault()): String =
            java.text.NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(value)
        const val MAX_CENTS = 50
        const val SEMITONE_TICK = 3
        const val CENT_TICK = 5
        val SPEED_TICKS = listOf(25, 50, 75, 100, 150, 200, 250, 300)  // alrededor de la perilla de la velocidad
        val VOLUME_TICKS = listOf(0, 25, 50, 75, 100)
        private val HEAR_CHANNELS = mapOf(R.id.hear_both to "both", R.id.hear_left to "left",
            R.id.hear_right to "right", R.id.hear_mono to "mono", R.id.hear_no_centre to "no_centre")
        private val HEAR_FILTERS = mapOf(R.id.hear_none to "none", R.id.hear_bass to "bass", R.id.hear_no_bass to "no_bass")
        val SPEED_PRESETS = listOf(50, 60, 70, 75, 80, 90, 100, 110, 125, 150)  // las de py-slowdown

        /** The bookmarks as plain text, one per line: time, a tab, the label (as py-slowdown exports them). */
        fun exportText(bookmarks: List<Bookmark>, audioName: String): String =
            (listOf("# $audioName") + bookmarks.sortedBy { it.time }.map { "${TimeFormat.long(it.time)}\t${it.label}" })
                .joinToString("\n") + "\n"
    }
}
