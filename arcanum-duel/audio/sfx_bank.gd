extends Node
## Banco de sonido 100% procedural (sin ficheros de audio): los efectos y la música
## se sintetizan al arrancar. Autoload "Sfx".

const RATE := 22050
const POOL_SIZE := 6

var _sounds: Dictionary = {}
var _players: Array[AudioStreamPlayer] = []
var _music: AudioStreamPlayer
var _next := 0


func _ready() -> void:
	for i in POOL_SIZE:
		var p := AudioStreamPlayer.new()
		p.bus = "Master"
		add_child(p)
		_players.append(p)
	_build()
	_music = AudioStreamPlayer.new()
	_music.volume_db = -20.0
	add_child(_music)
	_music.stream = _make_music()


func _build() -> void:
	_sounds = {
		"slash": _tone(0.12, 900.0, 260.0, 0.35, 16.0),
		"heavy": _tone(0.22, 420.0, 90.0, 0.55, 9.0),
		"grab": _tone(0.20, 260.0, 120.0, 0.45, 10.0),
		"hit": _tone(0.16, 300.0, 80.0, 0.6, 14.0),
		"crit": _tone(0.26, 1400.0, 300.0, 0.5, 9.0),
		"block": _tone(0.10, 1800.0, 900.0, 0.5, 22.0),
		"parry": _tone(0.22, 2400.0, 1200.0, 0.1, 10.0),
		"cast_fire": _tone(0.30, 180.0, 620.0, 0.7, 6.0),
		"cast_crystal": _tone(0.28, 1200.0, 2200.0, 0.1, 7.0),
		"wall": _tone(0.35, 500.0, 900.0, 0.2, 5.0),
		"super": _tone(0.55, 140.0, 760.0, 0.4, 3.5),
		"ult": _tone(1.1, 90.0, 520.0, 0.5, 2.0),
		"trans": _tone(0.6, 300.0, 1100.0, 0.25, 3.0),
		"whoosh": _tone(0.18, 700.0, 180.0, 0.9, 8.0),
		"land": _tone(0.10, 150.0, 70.0, 0.6, 18.0),
		"ko": _tone(0.8, 260.0, 40.0, 0.5, 2.5),
		"round": _tone(0.35, 520.0, 780.0, 0.0, 4.0),
		"fight": _tone(0.40, 880.0, 1320.0, 0.0, 3.0),
		"ui": _tone(0.05, 1100.0, 1100.0, 0.0, 30.0),
		"shard": _tone(0.14, 2600.0, 1600.0, 0.4, 12.0),
		"counter": _tone(0.20, 800.0, 1600.0, 0.3, 9.0),
	}


## Reproduce un efecto. Si no existe, no hace nada.
func play(sound_name: String, pitch: float = 1.0, volume_db: float = 0.0) -> void:
	if not _sounds.has(sound_name):
		return
	if float(Game.get_setting("sfx_volume", 0.8)) <= 0.01:
		return
	var p := _players[_next]
	_next = (_next + 1) % POOL_SIZE
	p.stream = _sounds[sound_name]
	p.pitch_scale = pitch
	p.volume_db = volume_db + linear_to_db(float(Game.get_setting("sfx_volume", 0.8)))
	p.play()


func play_music(on: bool) -> void:
	if on and not _music.playing:
		_music.play()
	elif not on:
		_music.stop()


func set_music_volume(linear: float) -> void:
	_music.volume_db = linear_to_db(maxf(linear, 0.0001)) - 6.0


# ---------------------------------------------------------------- síntesis

func _tone(dur: float, f0: float, f1: float, noise: float, decay: float) -> AudioStreamWAV:
	var n := int(RATE * dur)
	var bytes := PackedByteArray()
	bytes.resize(n * 2)
	var phase := 0.0
	var rng := RandomNumberGenerator.new()
	rng.seed = int(f0 * 7.0 + f1)
	for i in n:
		var t := float(i) / float(n)
		var f := lerpf(f0, f1, t)
		phase += TAU * f / float(RATE)
		var env := exp(-decay * t) * (1.0 - t * 0.2)
		var v := (sin(phase) * (1.0 - noise) + rng.randf_range(-1.0, 1.0) * noise) * env
		var iv := int(clampf(v, -1.0, 1.0) * 30000.0)
		bytes[i * 2] = iv & 0xFF
		bytes[i * 2 + 1] = (iv >> 8) & 0xFF
	return _wav(bytes, false, 0)


func _wav(bytes: PackedByteArray, loop: bool, loop_end: int) -> AudioStreamWAV:
	var w := AudioStreamWAV.new()
	w.format = AudioStreamWAV.FORMAT_16_BITS
	w.mix_rate = RATE
	w.stereo = false
	w.data = bytes
	if loop:
		w.loop_mode = AudioStreamWAV.LOOP_FORWARD
		w.loop_begin = 0
		w.loop_end = loop_end
	return w


## Bucle musical corto (8 s) con acordes de pad y pulso de graves.
func _make_music() -> AudioStreamWAV:
	var rate := 11025
	var seconds := 8.0
	var n := int(rate * seconds)
	var bytes := PackedByteArray()
	bytes.resize(n * 2)
	# Progresión: Am - F - C - G (frecuencias de las notas del acorde)
	var chords := [
		[220.0, 261.6, 329.6], [174.6, 220.0, 261.6],
		[261.6, 329.6, 392.0], [196.0, 246.9, 293.7],
	]
	var bass := [110.0, 87.3, 130.8, 98.0]
	for i in n:
		var t := float(i) / float(rate)
		var bar := int(t / 2.0) % 4
		var local := fmod(t, 2.0)
		var v := 0.0
		for freq in chords[bar]:
			v += sin(TAU * freq * t) * 0.10
		var pulse := fmod(local, 0.5)
		var benv := exp(-pulse * 7.0)
		v += sin(TAU * bass[bar] * t) * 0.22 * benv
		var sparkle_t := fmod(local, 0.25)
		v += sin(TAU * float(chords[bar][2]) * 2.0 * t) * 0.05 * exp(-sparkle_t * 18.0)
		var iv := int(clampf(v, -1.0, 1.0) * 22000.0)
		bytes[i * 2] = iv & 0xFF
		bytes[i * 2 + 1] = (iv >> 8) & 0xFF
	return _wav(bytes, true, n)
