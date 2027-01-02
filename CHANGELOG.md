# Changelog

All notable changes to Slowdown, the Android version of
[py-slowdown](https://github.com/nivaca/py-slowdown). The source is on
[GitHub](https://github.com/nivaca/slowdown-android).

## 2.4 — 2027-01-01

- The F-Droid repository is now at `https://nicolasvaughan.org/fdroid/repo`,
  on GitHub Pages; the old address on Codeberg is no longer updated. Its key
  is the same, but it has to be added again in F-Droid.
- `tools/zenodo.py` collects the deposit in `build/zenodo/`, no longer in
  `dist/`, which keeps only the release; `upload --resume` finishes a
  draft whose upload was cut, and sends only the files that are missing.
- The documentation was revised, in English and in Spanish: plainer wording,
  no contractions, and curly quotes in the Spanish.

## 2.3 — 2026-12-13

- Equalizer > Presets > Rename a preset, as in py-slowdown: one of your
  own presets under a new name, with the old one proposed. If another of
  your presets has that name already, it asks before replacing it. The
  presets of py-slowdown keep their names.
- The release script (`tools/release.py`) makes the tag with the address of
  the signing key as the tagger's, so that GitHub shows the tag as
  verified.
- `tools/zenodo.py` sends its token only to Zenodo's own host, over https.

## 2.2 — 2026-12-08

- Menu > Open a recent recording, as in py-slowdown: the recordings of the
  start screen, the newest first, greyed if no longer there. Menu > Recent
  recordings list… chooses how many are kept, from 5 to 30, 10 by default
  (it was 8, fixed), and clears the list, after asking; so does Clear the
  list, the last item of Open a recent recording.
- Menu > Close the file moved up, under Open from YouTube.

## 2.1 — 2026-12-07

- AAC and Opus are decoded by the app itself, with
  [libopus](https://opus-codec.org) 1.6.1 and
  [FAAD2](https://github.com/knik0/faad2) 2.11.4, behind readers of their
  containers (M4A/MP4, also fragmented as YouTube sends it, WebM and
  Ogg): the waveform of a song downloaded from YouTube, or of an M4A, now
  fills in at once, where Android's codecs took half a minute. As
  py-slowdown does with FFmpeg, the encoder's delay at the start and its
  padding at the end are left out. What the readers do not understand
  still goes to Android's codecs.
- Open from YouTube is about five times faster: a song takes some 4 to 7
  seconds where it took 20 to 30. yt-dlp asks first YouTube's visionos
  client, which gives the same audio without the JavaScript challenge that
  QuickJS took 10 to 15 seconds to solve (if that fails, it tries again
  with its own clients, as before), and it runs from an unpacked copy, where
  Python keeps its compiled modules instead of compiling them on every
  download.
- Its progress bar covers the whole download, not only its last second:
  it names each phase (starting yt-dlp, reading the video's page, solving
  the challenge when needed, downloading) and, while downloading, shows
  the megabytes.

## 2.0 — 2026-12-07

The audio of a YouTube video, from its link, as py-slowdown's Open from
YouTube.

- **Open from YouTube**: Share a video from the YouTube app (or the
  browser) and choose Slowdown, or menu > Open from YouTube, which takes
  the link copied; with a keyboard, Ctrl+V opens the link copied and
  Ctrl+Shift+O asks for one. Links of YouTube and YouTube Music are
  recognised; a link of a list opens only its video.
- The audio is downloaded with [yt-dlp](https://github.com/yt-dlp/yt-dlp)
  and kept as YouTube sends it (Opus or AAC) in `Music/Slowdown`, named
  after the video's title and id; a video already there opens at once.
  The download goes on with the screen off or in another app, with a
  notification that shows how far it has gone.
- yt-dlp comes in the app (2026.12.06), with a Python 3.12 and QuickJS for
  YouTube's JavaScript challenge, taken from the builds of
  youtubedl-android; the first download prepares them for some seconds.
  Menu > Update yt-dlp brings its newest release, as YouTube changes often.
  The APK grows from about 2 MB to about 21 MB.
- The app asks for the INTERNET permission, for this alone. There is no
  account: py-slowdown's, which reads a browser's cookies, has no
  counterpart on the phone.

## 1.9 — 2026-12-01

- The source and the releases are on GitHub only; the Codeberg repository
  is no longer kept up to date (the F-Droid repository stays where it is).

## 1.8 — 2026-11-29

- The button Speeds shows a speedometer instead of its name, as in
  py-slowdown: an arc with five ticks, the needle and its hub. Held, it
  says what it is.

## 1.7 — 2026-11-29

- **Larger controls**: the knobs and the buttons are a little larger, for
  the finger, and menu > Size of the controls chooses Normal (as before),
  Large (the default) or Larger. The icons grow with their buttons; a row
  that would no longer fit the screen has its knobs and icon buttons
  narrowed until it fits.

## 1.6 — 2026-11-29

The notes of a passage, as in py-slowdown 1.9 and 2.0: the note of the
selection, its pitch followed note by note, and a reference tone. The
analysis is py-slowdown's, which comes from
[py-tuner](https://github.com/nivaca/py-tuner), a tuner by the same author.

- A new tab **Notes**, and a menu Notes (Find the note, Track the pitch,
  Clear the pitch curve, Reference tone, Tone on the note found, Tuning).
- **Find the note**: the main note of the selection (or of the two seconds
  from the position), with its cents and its frequency, written on the
  selection and in the tab Notes, with the other notes that stand out (those
  of a chord) and how it is heard with the pitch moved. It is measured again
  on its harmonics, to hundredths of a cent. Under it, the spectrum of the
  selection, with its clearest peaks named and the harmonics of the note
  found marked.
- **Track the pitch**: the pitch of the selection (or of the part in view),
  followed in the background, drawn as a curve over the waveform on a scale
  of notes, with each note found named and its cents. The same button stops
  it. The curve and its notes are kept in the `.slx`, in the same `<pitch>`
  as py-slowdown's, so that one tracked on the phone is seen on the computer,
  and the other way round.
- **Reference tone**: a note that sounds with the recording or alone, paused
  or playing, with its own volume: its note and cents on knobs (♭ and ♯ move
  it a semitone), a chord on it (the note alone, with its fifth, with its
  octave, major, minor) and its sound (pure, soft, bright). **Hear it** puts
  it on the note just found, as it is heard. It goes on sounding with the
  screen locked or another app in front, paused or playing: the media
  notification then names it and has a button to stop it (also on the
  lock screen), and it stops when the headphones are unplugged.
- **Tuning**: A4 from 415 to 446 Hz, for the names of the notes and for the
  tone.
- With a keyboard: K finds the note, P tracks the pitch, R turns the tone on
  and off, [ and ] move it a semitone.
- py-slowdown 1.9 also made dragging on the waveform select. On the phone a
  drag still moves the view, and holding a finger and dragging selects, as
  before.

## 1.5 — 2026-11-26

Import .xsc is gone from the menu, and with it the import of the files of
Transcribe!.

- **Import .xsc** is no longer in the menu. It was the only way to open a
  file of Transcribe! (`.xsc`) on the phone, so Slowdown no longer reads
  them; a `.slx` already written from one keeps all it took. py-slowdown
  takes the item off its menu too, but still opens these files with File >
  Open.

## 1.4 — 2026-11-26

A pause goes back to where playing started, with Continue from the pause
and Play from the last pause, as in py-slowdown; a .slx can be loaded with
no recording open; and the menu items that cannot be used are grey on every
phone.

- **A pause goes back to where playing started**, as in py-slowdown (1.3
  and 1.7): Play then plays the same passage again. While paused, a red
  dotted line with a pause sign at its foot marks where it was paused, and
  **Continue from the pause** goes on from there: hold the Play button, or
  menu > Continue from the pause, or Shift+Space. With a repeated selection
  it goes back inside it; moved while it plays, to the new place; at the
  end of the file, too. **Play from the last pause** (a checkbox in the
  menu, off by default, kept for every file) makes Play itself go on from
  the dotted line; moved by hand while paused, it plays from there. The
  notification and the headphones do the same as the Play button.
- **Load a .slx…** works with no recording open, as Import .xsc… does: it
  reads which recording the .slx is of, asks for it, and opens it with what
  the .slx keeps.
- The menu items that cannot be used yet (Load a .slx…, Save, the exports,
  Close the file, while no recording is open) are now shown in grey. Some
  phones, Motorola's among them, drew them like the others, so that Load a
  .slx… seemed to do nothing.
- `tools/release.py` now publishes each release on Zenodo
  (`tools/zenodo.py upload --publish`), instead of leaving a draft;
  `--zenodo-draft` still leaves one. `tools/zenodo.py publish` publishes a
  draft already there (by default the one waiting with the project's title).

## 1.3 — 2026-11-26

What py-slowdown gained in its versions 1.4 to 1.6, where a phone can have it.

- **A five-band equalizer**, that of py-slowdown, in a new tab Sound of the
  panel (also menu > Hear > Equalizer): 60 Hz, 250 Hz, 1 kHz, 4 kHz and
  12 kHz, each from −12 to +12 dB, on knobs, with a curve of what it does
  from 20 Hz to 20 kHz, On (to compare), Flat, and Presets: those of
  py-slowdown for music (Bass up, Hear the bass line, Voice and solos
  forward, Bright, Warm, Cut the hiss) and one's own, saved by name and
  removed again. The same linear-phase filter as on the desktop, applied by
  the engine block after block, with a fade when it changes. Each file keeps
  it in its `.slx`, in the same `<equalizer>` as py-slowdown; an export as
  it is heard applies it, without its 40 ms of delay. The tab Sound has the
  channels and the filter of menu > Hear too, the two always agreeing; it
  says "· EQ" while the equalizer changes the sound.
- **Reset the sound** (menu, or Ctrl+Shift+N): speed 100%, the recording's
  pitch, the formants off, both channels without a filter and the
  equalizer flat, at once; the volume stays.
- **The loops on the waveform**: each saved loop is a band of its own
  colour at the foot of the waveform, with its name; a tap on it selects
  it, repeats it and goes to its start.
- **The whole file above a closer view**: zoomed in, a strip above the
  waveform shows the whole file, the part in view shaded and the position
  in red; a tap or a drag there shows that part, without moving the
  position. A view moved by hand no longer jumps back to the position while
  it is paused.
- **Zoom to the selection** (menu, or Z) and **Select the whole file**
  (menu, or Ctrl+A).
- **A start screen**: without a file, the waveform lists the recordings
  opened last, each with a small picture of its waveform; a tap opens one;
  one that is no longer there is greyed.
- **A clock that switches**: a tap on the time shows the time left, and,
  with a first beat, the bar and the beat (at the count-in's tempo, as many
  beats in a bar as it has clicks); remembered.
- **A menu on every knob**: holding a finger still on a knob offers its
  usual values (the chosen speeds; the intervals of 1, 2, 3, 5, 7 and 12
  semitones; steps of cents, of volume and of decibels), the one now
  ticked, and Back to its usual one.
- **The speed knob stops at the chosen speeds**: dragged, it stays at one
  of the list (50%, 75%, 100%…) while it passes within a few degrees of it.
- **The value just changed, large on the waveform**: a speed changed from
  the keyboard, 1× or the menu of speeds, or a pitch changed from the
  keyboard, is shown in the middle of the waveform for a moment, then fades.
- **Files of Transcribe!** (`.xsc`): menu > Import .xsc takes their
  sections and named measures as bookmarks, their first beat and the tempo
  of their beats, their loops, their selection, their speed and their
  tuning, kept from then on in the `.slx`. The `.xsc` names its recording
  by a path of the computer, so the app takes the recording open, if it has
  that name, or asks for it.
- **Tap** (in the count-in's settings) shows the tempo tapped ("120 BPM"),
  until another file is opened.

- `tools/zenodo.py`: the description of the deposit is now the whole README
  of the tag, in HTML. The draft also gets the contributor (the project
  leader), the languages, the copyright, the repository on GitHub, the
  programming language and the development status, these last through
  Zenodo's records API (its deposit API does not take them). The token can
  be kept in the desktop keyring
  (`secret-tool store --label="Zenodo token" service zenodo`) instead of
  `$ZENODO_TOKEN`; `tools/zenodo.py check-token` says whether there is one.
- `tools/zenodo.py`: the description of the deposit leaves out the line
  that points to the README in other languages and the Screenshots section,
  whose images Zenodo does not show.

## 1.2 — 2026-11-25

- The `.slx` can now leave the phone, and come in: menu > Export the .slx
  (with the name py-slowdown gives it, song.slx), and Load a .slx, which
  takes the bookmarks, loops and settings of a `.slx` made on the computer
  (it asks first if it is of another recording). Menu > Folder of the .slx
  files can keep them in a folder chosen, such as that of the music, so that
  each one is beside its recording, as on the desktop, and travels with it;
  the app's own copy stays as well.
- Plays on with the screen off, or with another app in front: a playback
  service with a media notification (back, play/pause, forward) on the lock
  screen and in the notifications, and the buttons of headphones. The app
  no longer pauses when one leaves it; going back to it shows what is
  playing. It still pauses when the headphones are unplugged, or when
  another app takes the sound (a call).
- The count-in of py-slowdown: clicks before playing (the metronome button;
  hold it for its settings: how many clicks, the tempo, which can follow the
  speed, and the offset of the recording). The tempo can be measured by
  tapping with the beat (Tap, or T); with the first beat of the recording
  marked (Shift+C), the recording comes in on the nearest beat wherever
  playing starts, and Go to the start goes to that beat. The beat that
  sounds is shown large on the waveform. Each file keeps its tempo in its
  `.slx`.
- The ways of hearing of py-slowdown (menu > Hear), to pick out one part of
  a mix: one channel, both in one (mono), without the centre (where the
  voice and the solo usually are), only the bass, or everything but the
  bass. The filters are the same linear-phase ones, at 250 Hz; each file
  keeps its way in its `.slx`.
- Exports the recording, or the selection, as it sounds (menu > Export the
  audio): at the speed and pitch chosen, and, if asked, as it is heard
  (the channels, the filter, the volume). WAV (16 bits) or M4A (AAC, with
  Android's encoder). py-slowdown's FLAC, MP3 and Opus are not here yet:
  Android cannot write a FLAC file, has no MP3 encoder, and its Opus
  encoder takes only 48 kHz.
- The Licences screen in Spanish says all it says in Spanish (two notes
  were in English); new screenshots, with the metronome.

## 1.1 — 2026-11-25

- In Spanish, the row of the speed and the volume no longer runs off the
  screen ("Velocidad" was cut and "Refuerzo" broken in two): the knobs and
  the buttons beside them are a little smaller.
- The language of the app can be chosen apart from the phone's, in
  Android's settings of the app (English or Spanish).
- Screenshots for F-Droid, in English and Spanish.

## 1.0 — 2026-11-25

The first version.

- Plays audio slower or faster (0.25× to 3×) without changing its pitch,
  with the R3 engine of the Rubber Band Library, as py-slowdown; at 1× the
  file plays as it is, sample for sample.
- Moves the pitch in semitones and cents, keeping the formants if asked;
  a volume knob with Boost (×1.2 to ×3, chosen in the menu).
- The window of py-slowdown 1.3, for a phone: the waveform with its
  colours, the player's buttons, the knobs, and the panel of bookmarks and
  loops.
- Repeats a selection, or the whole file, without a gap; bookmarks with
  names, and loops kept with a name.
- Reads MP3, FLAC, WAV and AIFF by itself (a five-minute song in half a
  second), and the rest with Android's codecs.
- Keeps how each file was played in a `.slx` file, the same as
  py-slowdown's.
- Interface in English and in Spanish.
