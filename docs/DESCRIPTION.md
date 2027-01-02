How Slowdown for Android was made
=================================

Slowdown plays audio slower or faster without changing its pitch, on an
Android phone. It is for practising music and learning it by ear. Nicolas
Vaughan made it in November 2026, as the Android version of py-slowdown,
his program for the desktop (Python and Qt): the engine of py-slowdown was
translated into C++, and the window was written again for a phone;
the current one is 2.4. Here I explain how it was made, in sixteen stages.

Slowdown is free software, under the GNU General Public License, version 3
or later. It carries the Rubber Band Library 4.0.0, by Particular Programs
Ltd. (Breakfast Quay), under the GPL, version 2 or later (used here under
the GPL 3), which does the stretching; minimp3, by lieff (CC0); dr_flac and
dr_wav, by David Reid (Unlicense or MIT No Attribution); libopus, by
Xiph.Org and others (three-clause BSD licence), and FAAD2, by Nero AG and
others (GPL 2 or later), which decode Opus and AAC; the Kotlin
standard library (Apache License 2.0); LLVM's libc++, linked into the
engine (Apache License 2.0 with the LLVM exceptions); and the shapes of
Google's Material Icons (Apache License 2.0). For Open from YouTube it
carries yt-dlp (Unlicense), with the Python (PSF License) and the QuickJS
(MIT) built for Android by youtubedl-android (GPL 3) and the libraries of
that Python, under their own free licences. `docs/THIRD-PARTY.md` lists
them, with the tools that build the app.

Nicolas Vaughan is Associate Professor of Literature at the School of Arts
and Humanities of the Universidad de los Andes, Bogotá, Colombia.


1. A first version
------------------

The first question was whether to keep Python. There are ways to run
Python on Android, but the two things py-slowdown needs most do not go
with it: PortAudio, through which it sends the sound to the sound card,
does not exist on Android, and a thread of Python that must feed the
sound card every few milliseconds is a risk on a phone. The window, made
for a mouse and a keyboard, had to be made again in any case. So the
engine went to C++ and the window to Kotlin.

The engine of py-slowdown (`engine.py`) was translated almost line by
line into `engine.cpp`, because its design was already right and had been
tested: a renderer that makes the output audio in blocks, a copy of the
file sample for sample at 1× and Rubber Band (R3) at any other speed or
pitch, a gapless loop whose end fades into its start, short ramps against
clicks, and a player with a producer thread and a queue of 0.15 seconds,
whose blocks carry the position of the file they come from. Rubber Band is
compiled from the same source file as in py-slowdown (its single-file
build, with its own FFT), now with the compiler of the Android NDK. The
sound goes out through AAudio. When nothing plays for half a second, the
stream is paused, so as not to spend the battery; if the output changes
(headphones, Bluetooth), the stream is opened again.

The decoded audio lives in memory, in chunks of 65,536 frames that never
move once written, so that the decoder can add to the end while the
player and the waveform read what is already there, without a lock. Each
chunk keeps also the minimum and maximum of every 256 frames, for the
waveform.

The window has the waveform at the top (a tap moves the position, a drag
scrolls, a pinch zooms; holding a finger and dragging selects, holding it
still adds a bookmark), the transport buttons, the speed and the pitch
(semitones and cents), the selection with its buttons A and B, repeat and
"save as a loop", and the lists of bookmarks and loops. The keys of
py-slowdown work with a keyboard or a pedal. The texts are in English and
in Spanish, with the words of the Spanish interface of py-slowdown.

What is done with each file is kept in a `.slx`, the same XML as in
py-slowdown and with the same names (song.slx, song.mp3.slx...), so that a
file can go from the phone to the computer and back. On the phone they
live in a folder of the app; instead of a path, `<file path>` has the
address that Android gives the file.

The first build worked, and the tests of the engine, compiled for the
computer, passed after one correction in the tests themselves: they
measured the pitch on a window that reached the end of the stretched
audio.


2. On the phone
---------------

On the phone (a Moto g55, Android 16), I measured first whether R3 keeps up.
It does: at its highest quality it runs between 4.6 and 5.8 times faster
than real time, on one core; the light quality and R2, between 13 and 19
times. The tests of the engine pass on the phone as well.

Three problems appeared. Android 15 and later draw every app under the
status bar, and the top of the waveform was hidden under the title bar;
the title bar went into the layout, and the window takes the size of the
bars as padding.

The second was the decoding. With the codecs of Android, a five-minute MP3
took 23 seconds to read, and a FLAC of 40 seconds took 46 seconds and gave
only half of its sound. Measuring each call showed the cause: every buffer
goes to the codec in another process and back, which here costs about a
millisecond, and the extractor of Android cuts a FLAC into tens of
thousands of small pieces. The FLAC was also read wrongly, because its
codec said it gave samples in floating point and gave them in 16 bits.
MP3, FLAC, WAV and AIFF are now decoded in the app itself, with minimp3,
dr_flac and dr_wav (each one a single header file, chosen at a commit of
some months before): the five-minute MP3 takes half a second, the FLAC a
tenth of a second. The format is recognised by its first bytes, not by the
name, which Android does not always give. The rest (AAC, Opus, Vorbis, the
sound of a video) still goes to the codecs of Android, at about ten times
real time, so its waveform fills in while it already plays. minimp3 also
removes the delay and the padding of the encoder, as FFmpeg does in
py-slowdown, so that a bookmark falls at the same moment on both.

The third: with no service for playing in the background, the app went on
playing after one left it, until Android froze it at some moment. Until
there is such a service, it pauses when it leaves the screen, and the
screen stays on while it plays.


3. The window of the desktop
----------------------------

The first window was made in the way of Android, and it did not look like
py-slowdown; so it was drawn again on the model of the latest version of
py-slowdown (1.3). The colours of the waveform are those of its
`waveform.py`, light or dark as the phone is set: the waveform in blue,
darker where it has played, drawn at the scale of the loudest peak; the
position in red; the bookmarks as dashed orange lines with their names in
small flags under the ruler, and the first beat in green; the selection in
green, with a band also in the ruler. The ruler has minor ticks, as there.

Under the waveform come, as on the desktop, the buttons of the player (now
with Stop, and with Repeat, which with no selection repeats the whole file,
as in py-slowdown 1.3, and keeps it in the `.slx` as
`<repeat whole="true"/>`), the time, and the knobs. The knob is a copy of
that of py-slowdown: a short pointer at the edge of its face, the value in
the middle, ticks around it, and an uneven scale around the value straight
up (the speed: 25 to 100% on the left, 100 to 300% on the right). On the
desktop the pointer follows the mouse; under a finger a small knob is
hidden, so here it turns by dragging up or to the right, and a double tap
takes it home. There are knobs for the speed (with 1× and the menu Speeds,
since 1.8 a speedometer), the semitones and the cents (with ø), and the
volume, with Boost, as in py-slowdown: the square of the knob's value, times
the factor of Boost, and the knob in red where the sound passes the
recording's. The factor, as in the desktop's Settings, is chosen in the menu
(Volume boost: ×1.2, 1.5, 1.8, the first one, 2, 2.5 or 3). The bookmarks
and the loops went into a panel like the desktop's dock: two tabs, a table
with Time and Label, and the buttons Add, Remove and Export… (a text file
like py-slowdown's).


4. The release cycle
--------------------

The releases follow those of my other two Android apps, py-words and
Wiktionary Reader. `tools/release.py`, taken from Wiktionary Reader's, makes a
release in one command: it runs the tests, raises the version, writes the
notes for the stores from the changelogs (`tools/store_notes.py`), commits
and signs the tag, builds the signed APK from the tag, writes `SHA256SUMS`,
checks every signature with only the public key, as a user would, and
publishes on GitHub; then it puts the APK in my own F-Droid repository.
The APK is signed with a key of its own for Android (RSA, 4096 bits), kept
out of git, and with the OpenPGP key of py-slowdown. The
F-Droid recipe names the NDK, and the engine is compiled without the paths
of the machine and without a build id, so that F-Droid's build of a tag can
match the published APK.

I took care with the licences. I checked which files of Rubber Band are
really compiled: only its own 62, all with the same notice (GPL 2 or
later); none of the code by others in its `src/ext/`. The Kotlin standard
library goes into the APK, and so does LLVM's libc++, linked statically
into the engine; the shapes of the buttons come from Material Icons. Their
full texts are in `LICENSES/`, taken as their authors publish them (those of
LLVM from the notice of the NDK, the Unlicense and MIT-0 from dr_flac), and
they go into the APK too, where a Licences screen shows them, because the
GPL and the Apache License ask that the licence travel with the program.
`docs/THIRD-PARTY.md`, the READMEs, the About box and the notes of each
release say the same, and a test checks that the list in the app, the texts
and the documents agree.


5. What was missing
-------------------

After the first two releases I took up what the phone still lacked, one
thing at a time.

The `.slx` could not leave the phone, although the READMEs said it
travelled with the recording. Now it can be exported and loaded, and kept
in a folder chosen with Android's folder picker, such as that of the
music, beside each recording, as on the desktop; the app's own copy stays.
The places where the `.slx` lives became an interface of their own
(`SlxFolder`), with the app's folder and the chosen one behind it.

Playing with the screen off needed a service in the foreground, with a
media session and its notification. What plays moved out of the window,
into `Playback`, so that the window can close while it plays and attach to
it when it comes back; audio focus and unplugged headphones went with it.

The count-in of py-slowdown came next, with its rules copied from
`countin.py` (the tempo that follows the speed, tapping the tempo, the
recording coming in on the nearest beat of its first beat); then the ways
of hearing, its `hearing.py` in C++, with the same linear-phase filters,
applied with Rubber Band's FFT; then the export of the audio, rendered
apart in a thread, in WAV, or in M4A with Android's AAC encoder. FLAC, MP3
and Opus, which py-slowdown also writes, are not there: Android cannot
write a FLAC file, has no MP3 encoder, and its Opus encoder takes only
48 kHz.

`tools/check_reproducible.py` builds a release again from its tag, in
another folder and without the key, and compares it with the APK on GitHub,
entry by entry, as F-Droid would. Version 1.1 is reproducible.

One thing failed. An AAC file is read at about ten times real time,
because each buffer goes to Android's codec in another process and back. I
split the file in four parts, each with its own codec, and the decoding
went eight times faster; but the samples, compared with those of one
codec, differed, and two runs of the parallel decoding differed from each
other. Part of it was mine: duplicated file descriptors share their
position, and the extractors moved each other's; with a file opened again
for each part, the first part came out exact. The rest was not: with
several codecs at once Android's service gave samples that changed from
one run to the next, and at times it refused a second codec. So the AAC is
read by one codec, as before.

6. What the desktop gained
--------------------------

While the phone got the things of stage 5, py-slowdown went on, from 1.3
to 1.6, with an equalizer, knobs with menus, the loops on the waveform, a
start screen, the files of Transcribe! and other smaller things. I went
through the list and asked of each one whether a phone can have it.

Most of it could come. The equalizer is `equalizer.py` in C++, as the ways
of hearing had been: the five gains are points of a curve, the curve
becomes a linear-phase filter of 80 ms, and the filter is applied with
Rubber Band's FFT, block after block, with a fade when the gains change.
NumPy's `irfft` and `hanning` had to be written out by hand, and a test
checks that each band lifts its own frequency by what it says and that the
blocks give the same as one convolution. The player takes the gains from
the window under its lock and applies them after the ways of hearing, as
the desktop does; the export makes up the delay of both filters. On the
desktop the equalizer lives in a panel Sound at the side of the window; on
the phone there is no side, so Sound became a third tab of the panel
below, with the channels and the filter of the menu Hear, and the five
knobs under a curve drawn from the same formula as the engine's.

The rest was mostly the window. The loops are drawn at the foot of the
waveform, in the colours of Okabe and Ito; zoomed in, a strip above shows
the whole file. Here I found that a view moved by hand jumped back to the
position at the next frame, even in pause: the view followed the position
on every frame, not only when the position moved. The knobs got a menu (on
the phone, a finger held still, since there is no right button) and the
speed knob its detents; the clock switches with a tap; a value changed from
the keyboard is shown large on the waveform. The start screen keeps a
small summary of each recording's waveform in the preferences, because the
app has no cache of peaks as the desktop has.

The files of Transcribe! needed one change of approach. On the desktop a
`.xsc` names its recording by a full path, and py-slowdown opens it, or the
file of the same name beside the `.xsc`. On a phone neither path means
anything, since files come through Android's picker; so the app takes the
recording already open, if it has that name, and otherwise asks for it.
The reader itself is `transcribe.py` in Kotlin, and its test reads the
same `.xsc` as py-slowdown's test.

Some things did not come. Compact mode is a small window always on top of
the others, which a phone does not have. The arrow of Save and the question
before closing a file make no sense where everything is saved as it is
done. The knobs reached with Tab, and the program's own icons for the
buttons, which on the desktop replaced Qt's icons, had no use here: the
app already draws Material's shapes in the theme's colours.

One more problem came from Android's classes. The names on the start
screen came out tiny: `TextPaint` has a field `density` of its own, and in
Kotlin a block `apply { textSize = 14 * density }` took that one, which is
1, instead of the screen's.

7. After 1.3
------------

The day 1.3 came out I tried it on my phone, and Load a .slx… seemed to do
nothing. It was disabled: with no recording open the app turns off the
items of the menu that need one, but the system theme of the Motorola phone
draws a disabled item exactly like the others. The app now greys those
items itself, by colouring their titles. It also seemed better that loading
a `.slx` should not need an open recording at all, so it now works as the
import of a `.xsc` does: it reads the name of the recording in the `.slx`,
asks for that recording, and opens it with what the `.slx` keeps.

Meanwhile py-slowdown had reached 1.7. Its new option, Play from the last
pause, only makes sense with an older habit of the desktop that the phone
never had: since py-slowdown 1.3 a pause takes the position back to where
playing started, so that Play repeats the same passage, and a dotted line
marks where it was paused. The phone simply paused, as any player does.
Both came now. They live in `Playback.kt`, not in the window, so the
notification and the headphones do what the button does. Continue from the
pause, which on the desktop is Shift+Space, is also a long press on the
Play button, because a phone seldom has a keyboard. The other changes of
1.6.1 and 1.7 have no place here: a `.slx` whose recording is both beside
it and at the path it names cannot happen when every file comes through
Android's picker.

The F-Droid repository had a problem of its own: the apps showed no icon
there. fdroidserver links each icon under a name with its hash and puts
that name in the index; but when it runs again it deletes the link made
the time before, and the index then names a file that is not there. The
update script of the repository now removes those links before each run
and checks that every file the index names exists. And from this version
on, each release is published on Zenodo by the release script itself,
instead of being left there as a draft.

8. Without the files of Transcribe!
-----------------------------------

The import of the files of Transcribe! (`.xsc`), which had come in stage 6,
went out again. I decided to take Import .xsc off the menu of both programs.
On the desktop the files of Transcribe! are still opened as before, with
File > Open, the command line or a drop on the window, so only the menu item
went. On the phone that item was the only way in, since the picker of Open
shows only audio and video, so the import went with it: rather than leave a
reader that nothing calls, I took out `Transcribe.kt`, its four tests and
its texts. Loading a `.slx` with no recording open, which had been modelled
on that import, keeps working as stage 7 left it.

9. The notes of a passage
-------------------------

py-slowdown 1.9 and 2.0 brought the notes of a passage: Find the note of a
selection, a reference tone that sounds with the recording, and the pitch
of a part followed note by note and drawn over the waveform. The pitch
detector of 2.0 is that of py-tuner, my tuner, copied into py-slowdown
with its tests. I translated `notes.py` and `pitch.py` into C++
(`notes.cpp`, `pitch.cpp`), and their tests with them, with the same
synthetic strings and melodies, so that the phone is held to the same
precision: every frame of an open string within a tenth of a cent, a note
found within a hundredth of a cent of where it was put. The FFTs are those
of Rubber Band, which the equalizer already used; it only has sizes that
are powers of two, so the one spectrum of py-tuner taken at an odd length
(the median that tells the noise from the harmonics) is now taken with
zeros after it. The tests passed with that.

Two things had to change for the phone. Tracking a part is slow: on this
computer, a quarter of a second for each second of music in one core, and
the phone is slower. So the part is cut into pieces of about two seconds,
which as many threads as there are cores take one after another; each
piece starts without knowing the note before it, which is the only
difference from the desktop. The other was memory. Find the note measures
its note again on up to 24 frames spread over the selection, after a
high-pass filter applied, in py-slowdown, to the whole selection at once.
For a selection of two minutes that is one FFT of sixteen million points,
too much for a phone, and it took more than two seconds even here. The
filter is now applied to each frame that is measured, with a quarter of a
second on each side, and the tests still pass to the same hundredths of a
cent.

The rest is the window. The panel has a fourth tab, Notes, with the note
found, its spectrum (`SpectrumView.kt`), the tone on three knobs and its
lists, and the tuning; the menu has the same items as the desktop's menu
Notes, and K, P, R, [ and ] do what they do there. The tone sounds in the
engine's output also while paused, so the output, which sleeps after half
a second of silence, is woken by the tone and kept awake while it sounds.
At first it stopped when the app left the screen, since with the screen
off nobody could see it or turn it off; but practising with the phone
locked against a held note is what one wants, so the playback service now
comes to the front for the tone too, playing or paused, and its
notification names the tone and has a fourth button that stops it, on the
lock screen as well. Unplugging the headphones stops it, as it pauses the
recording. The curve is kept in the `.slx` in the same
`<pitch>` as py-slowdown's, and a test checks that what the phone writes is
exactly what py-slowdown 2.0 writes. Dragging to select, the other change
of 1.9, did not come: on the phone a drag moves the view, and selecting is
already a long press and a drag.


10. Larger controls
-------------------

On the phone, with an instrument in the other hand, the knobs of 56 dp and
the buttons of 40 to 48 dp were small for a finger.  I did not change the
layout: the window sizes its controls once it is made, from what the
layout gave each of them (kept in the view itself, so that a smaller size
goes back to it), by the setting menu > Size of the controls: Normal, as
before, Large, 1.15 times, which is now the default, and Larger, 1.3
times.  A knob is measured and drawn larger, with its numbers; an icon
button grows, and its icon of 24 dp with it; a text button gets a taller
frame and a larger text; the lists of the panels get taller.  The rows
were made for a phone about 400 dp wide, and the transport row (eight
buttons) and the rows of the knobs would no longer fit at the larger
sizes: after the layout, each row is measured at its natural width, and
when it is wider than the screen its knobs and icon buttons are narrowed
together until it fits, the text buttons left as they are.  Turning the
phone sizes them again for the new width.


11. GitHub only
---------------

I stopped using Codeberg for my programs. From version 1.9 the source and
the releases of Slowdown are on GitHub alone, and the copy on Codeberg is no
longer kept up to date. The release script lost its Codeberg steps, which
made a second release there with `tea`, and the READMEs, the documents and
the credits name GitHub only. My F-Droid repository did not move: it was
still served from Codeberg's pages, and each release went on putting its APK
there. At the end of December 2026 it moved to GitHub Pages as well, to
`https://nicolasvaughan.org/fdroid/repo`, with the same key; whoever had the
old address has to add the new one.


12. Open from YouTube
---------------------

After its version 2.1.2, py-slowdown learnt to open the audio of a YouTube
video from its link: it runs yt-dlp, a program the user installs, and opens
what it downloads. A phone has no yt-dlp, and I weighed three ways to have
one. The extractor of NewPipe, a Java library, would have added about 3 MB,
but it is another program than the desktop's, with its own failures. Handing
the link to an app such as Seal, which carries yt-dlp, keeps Slowdown small,
but then the file must be looked for and opened by hand. I chose to carry
yt-dlp in the app, so that it behaves as on the desktop, though the APK
grows from about 2 MB to 21 MB.

yt-dlp needs Python, and since late 2025 YouTube also asks it to solve a
challenge in JavaScript. youtubedl-android, the library on which Seal is
made, has both built for Android: Python 3.12, compiled by Termux with its
libraries and OpenSSL, and QuickJS. Its own code would have brought
AndroidX, Jackson and Apache Commons, which Slowdown does not use, so the
build takes from its AAR only the three binaries, as native libraries of
the APK. Android lets an app run programs only from the folder where it
installs those libraries, so they are not compressed into the APK as the
engine's library was. `YtDlp.kt` does what the library did: the first time
it unpacks Python's zip into the app's folder, and the symbolic links of
its libraries (`libz.so` is a link to `libz.so.1.3.1`) are read from the
central directory of the zip, because Java's `ZipFile` does not tell them
apart; then it runs the interpreter with the yt-dlp zipapp, giving it the
place of its libraries, of its certificates and of QuickJS. yt-dlp itself
is not the old one in the AAR: the build downloads its release 2026.12.06
and refuses it if its SHA-256 is not the one written in the build, so that
every build has the same bytes. Since YouTube changes often, the menu has
Update yt-dlp, which lets yt-dlp replace itself with its newest release; a
newer APK replaces it only with a newer one.

The rest is py-slowdown's `youtube.py`, translated into `Youtube.kt`: the
video in the link (also in the links of YouTube Music, of a list or with
what YouTube adds after the video), the arguments, and the lines that
yt-dlp prints for the app (the title, the audio, the progress and the
file). The audio is downloaded into the cache and then kept through
Android's media store in `Music/Slowdown`, where the phone's other players
see it, and from where a video already downloaded is opened at once. On a
phone a link is not dropped on a window but shared, so Slowdown is among
the apps of Share for text, and takes the YouTube link out of what is
shared. The account of py-slowdown, read from a browser's cookies, has no
counterpart on the phone, and was left out. This is the first thing for
which Slowdown goes online, and the app now asks for the permission.

On Android's emulator the whole path ran up to yt-dlp: the share, the
unpacking with its links, and the dialog of a failure. There Python itself
failed, because the emulator runs ARM programs through a translator, which
reads the library path that Python needs and tries to load those ARM
libraries itself. A phone has no translator, so the download had to be
tried on the phone. There it ran, but first it failed: with the screen
locked, Android had taken the network away from the app, which was no
longer in view, and yt-dlp could not find YouTube's address. The same
happens when one goes back to the YouTube app during a download, so the
download now runs with a foreground service of its own, whose notification
shows how far it has gone. The first video I tried came as AAC; the first
ones tried afterwards came as Opus, in WebM, and failed after the download,
because Android's media store refuses the type `audio/webm` and knows WebM
only as video. So a WebM is kept in the same folder through the media
store's collection of all files, as `video/webm`, with its name unchanged
(as `audio/x-matroska` the store renamed it `.webm.mka`), and as a last
resort in `Download/Slowdown`. The dialog of that failure had offered to
update yt-dlp, which could not help; now it offers it only when yt-dlp
failed for a reason a newer version may fix, not for the network, a
private or removed video, or the saving.


13. The waveform at once
------------------------

After 2.0, a song downloaded from YouTube needed half a minute before its
waveform was whole. The reason was the one found in stage 2 for MP3 and
FLAC: Android's codecs live in another process, each buffer costs about a
millisecond to go there and back, and so AAC and Opus were decoded at only
seven to eleven times real time. YouTube sends exactly these two formats,
Opus in a WebM file most of the time, and otherwise AAC in a fragmented
MP4, as DASH makes it.

So the app decodes them itself now. For Opus I took libopus 1.6.1, the
reference decoder of Xiph.Org; for AAC, FAAD2 2.11.4, which is under the
GPL 2 or later (the other free decoder, Fraunhofer's FDK AAC, has a licence
that the GPL does not admit). Of libopus I kept only what decodes, without
its neural networks, which take 23 MB and are off in its default build
too, and I compile it from its own lists of sources. Around the two
libraries I wrote readers of the three containers: EBML for WebM and
Matroska, with its three kinds of lacing; the pages of Ogg; and the boxes
of MP4, with its table of samples or, in a fragmented file, the samples
that each `moof` brings. A file that these readers do not understand still
goes to Android's codecs.

The delicate part was the beginning and the end. An encoder puts some
samples in front (the pre-skip of Opus, the priming of AAC) and some
padding at the end, and the container says how many to leave out: the
header of Opus, or in MP4 the edit list (`elst`) or the tag `iTunSMPB` of
iTunes. FAAD2, besides, does not give the first frame that it decodes,
although it has it in its buffer. A file without an edit list then started
1,024 samples too late, compared with FFmpeg; I take that frame from the
buffer, and now the times are those of FFmpeg, which py-slowdown uses, so
that the bookmarks of a `.slx` fall in the same place on both. I compared
every sample with the output of FFmpeg. The Opus is the same, except where
libopus gives values above 1 that FFmpeg, in 16 bits, cuts. The AAC has the
same length and the same alignment, with differences of about −54 dB, the
usual ones between two decoders. Since these readers take files from the
internet, I also compiled them with AddressSanitizer and gave them 1,800
files cut or damaged at random: there was no error of memory and no hang.
A damaged packet is skipped, and the log says so once, not once for each.

On the Moto g55, a recording of ten minutes and a half, as YouTube sends
it, took between 61 and 108 seconds in Opus and 105 seconds in AAC with
Android's codecs; the app's own decoders take 2.1 and
1.4 seconds, about 300 and 470 times real time. A song of five minutes is
whole in about a second. Android's codec, I saw then, gave 737 samples
more of the Opus: it left out neither the pre-skip nor the padding.


14. A faster download
---------------------

With the waveform at once, the slow part became the download itself: 20 to
30 seconds for a song, while the bar stood still until the last second. I
ran on the phone the same yt-dlp, with the same Python and QuickJS, and
timed every line it printed. The file itself, 3.4 MB, came in one second.
Before that, Python needed four to seven seconds to start, because yt-dlp
runs from a zip and Python compiles every module of it again on each run;
YouTube's page and its player took three; QuickJS needed 11 to 13 seconds
to solve the JavaScript challenge, parsing a player script of 2.5 MB each
time, even when the solution was in the cache; and a list of HLS formats,
of no use for audio, took one and a half.

Of YouTube's clients, only visionos, asked alone, gives the same audio
(format 251, Opus, the same bytes) without a challenge; android_vr and ios
now ask for a token that the app does not have. So the first try asks
visionos alone and skips the HLS list, and if it fails for a reason other
than the network or the video itself, yt-dlp tries again with its own
clients, as before. yt-dlp now runs from an unpacked copy of its zip,
made again whenever the zip changes, where Python keeps the 107 modules
that it compiles on the first run; an update still goes through the zip,
which is what yt-dlp knows how to replace. On the phone a song now takes
about four seconds, and the recording of ten minutes about ten.

The bar shows the whole of it. yt-dlp's lines tell the phase (starting,
reading the video's page, solving the challenge, downloading); the phases
that print nothing while they last move the bar by time, ever more slowly
toward their end, and the download moves it by bytes over what is left,
with the megabytes written under the title. The bar never goes back, not
even when the download is tried again.


15. Recent recordings in the menu
---------------------------------

The start screen listed the last eight recordings, but only while no file
was open, and Close the file, the way back to it, was near the end of a
long menu. py-slowdown has File > Open recent, with ten. So the menu got
Open a recent recording, right under Open, with the same list as the start
screen: filled each time the menu opens, the newest first, and greyed when
a recording is gone or its permission was lost. Close the file moved up
beside it. How many are kept is now a setting, from 5 to 30, with
py-slowdown's ten by default; a smaller number forgets the oldest at once.
The same dialog clears the list, and so does the last item of the
submenu, both after asking; the files and their `.slx` are left alone.

16. Renaming a preset
---------------------

py-slowdown got a way to rename the presets of the equalizer, and Slowdown
got the same at once. The menu of presets has now *Rename a preset* beside
*Remove a preset*, with only my own presets; those of py-slowdown are
texts of the app, in two languages, and keep their names. The old name is
proposed in the dialog, and the preset keeps its gains under the new one.
If another of my presets has that name, the app asks before replacing it.
The renaming itself is a function of `Equalizer.kt`, apart from the
window, so a test on the JVM checks it: the gains go with the new name,
the list stays in order, a name taken replaces the other preset, and an
unknown preset or an empty name change nothing.


Testing
-------

There are 91 tests. Nine are programs in C++ that test the engine compiled
for the computer, run by CTest: the audio in memory (its chunks, reading
across them, the peaks of the waveform), the renderer (the copy bit for bit
at 1×; the length and the pitch of the stretched sound at three speeds and
in the three qualities; a semitone up; the loop without a gap; a seek with
its ramp; the waiting while it decodes; the count-in), the player with an
output of test (pause, seek, the end, a slower speed, the loop, the
count-in, the sleeping of the output) and the decoders (one second of A 440
in MP3, FLAC and WAV, in Opus in WebM and Ogg, and in AAC in an MP4 with its
edit list and in the fragmented MP4 of DASH, its length, to the sample as
FFmpeg gives it, and its pitch; a file cut in half; and a 5.1 WAV mixed down
to stereo), the ways of hearing (the kernels of the filters, the channels,
the bass with and without, and that block after block gives the same as the
whole filter at once), and the export (a valid WAV, the same samples at 1×,
twice as long at 0.5×, a selection, and the filter's delay made up, also
with the equalizer), the equalizer (its curve, each band's gain, flat
untouched, the blocks a convolution, a change without a click), and the
notes, with the signals of py-slowdown's and py-tuner's tests (open strings,
a weak or missing fundamental, the inharmonicity, noise and silence without
pitch, the notes of a melody tracked with one thread and with four, a note
to a hundredth of a cent, a chord, the tone without clicks, and the tone
sounding while the player is paused). Fifty-four tests in Kotlin, run on the
JVM, check the `.slx` (that one written by py-slowdown is read, that what is
written is read back, the numbers written as Python writes them, the names
of the files and how the right one is found, the whole file repeated), the
bookmarks exported as text, the format of the times and of the boost
factors, that the licences in the app, in `LICENSES/` and in the documents
agree, how their texts are fitted to the screen, the `.slx` in any folder,
the rules of the count-in and its bars and beats, the equalizer's curve, its
presets (renamed too) and its place in the `.slx`, the recent recordings (as
many as chosen), where a pause goes back to, the names and cents of the
notes, the `<pitch>` of the `.slx`, compared with one written by py-slowdown
2.0, and Open from YouTube with the cases of py-slowdown's tests (the links
of a video, of YouTube Music, of a list and with what YouTube adds, the
arguments of yt-dlp, its lines of progress and of audio, the names of what
it downloads, its versions, when updating it may help, the fast first try,
the phases read from its lines and a bar that never goes back) and the
symbolic links of a zip. Twenty-eight tests in Python check the tools of the
release (`tools/zenodo.py`, its publishing too). `tools/test.sh` runs the
three kinds at once, each test in a process of its own.

The tests of the engine were also compiled for the phone and run there,
and two small programs measured on it the speed of Rubber Band and of the
decoders. The app itself was tried on the phone: opening a file with the
picker of Android, playing it, changing the speed and the pitch while it
plays (the sound system counted no underrun), selecting a passage and
repeating it, and its `.slx`, written when leaving the app. Later, on the
same phone: the `.slx` written beside the recording in the Music folder and
read from there first; playing on with the screen off and in another app,
and the media keys; the count-in, its beat on the waveform and its dialog;
the ways of hearing at 0.6× with the pitch raised (no underrun); and an
export to WAV and to M4A, checked with ffprobe and decoded by FFmpeg.
The things of stage 6 were tried on Android's emulator (an x86_64 image of
Android 16, which runs the ARM engine by translation), since the phone had
a build signed with another key: the tab Sound and a preset while playing,
the `.slx` with its `<equalizer>`, a loop on the waveform, zooming to the
selection with the strip of the whole file, the value shown large, the
clock, a knob's menu, the start screen, and a `.xsc` imported through the
picker. The things of stage 7 were tried on the Moto g55 again: the grey
items of the menu, a `.slx` loaded with nothing open, and the pause.
The notes of stage 9 were checked by their tests and by the `.slx` of
py-slowdown; on the phone they are still to be tried. The three sizes of
stage 10 were looked at on the emulator, with the width of the phone (411
dp): every row fits, and at Larger the knobs of the row of the speed are
narrowed a little. Open from YouTube was tried on the Moto g55: a link
shared to the app was downloaded and opened, with the screen locked, which
showed that Android had cut the app's network while it was not in view
until the download got a service of its own; the same video shared again,
with a list, opened at once from `Music/Slowdown`.

Without the libraries in `third_party/`, the texts of `LICENSES/` and the
documentation, Slowdown has 121 files of its own (code, layouts, texts,
build files, the store texts, tests and tools) with about 17,900 lines:
5,220 of C++ in the engine, 5,960 of Kotlin in the window, 2,720 in the
tests and 1,690 in the tools.
