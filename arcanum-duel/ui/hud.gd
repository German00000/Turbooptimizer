class_name Hud
extends Control
## Marcador de la partida: barras de vida, maná y poder, temporizador, rondas, combos y
## anuncios. Dibuja a partir del diccionario de estado; no crea nodos por barra.

var state: Dictionary = {}
var names: Array = ["", ""]
var local_index := 0
var ping_ms := -1
var trail := [C.MAX_HP, C.MAX_HP]
var banner := ""
var banner_t := 0.0
var banner_col := Color.WHITE
var _banner_key := ""
var _font: Font
var online := false


func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	_font = ThemeDB.fallback_font


func set_state(s: Dictionary) -> void:
	state = s
	_update_banner()
	queue_redraw()


func _process(delta: float) -> void:
	var fs: Array = state.get("f", [])
	for i in 2:
		if fs.size() < 2:
			break
		var hp := float((fs[i] as Dictionary).hp)
		if trail[i] > hp:
			trail[i] = maxf(hp, float(trail[i]) - 280.0 * delta)
		else:
			trail[i] = hp
	banner_t = maxf(0.0, banner_t - delta)
	queue_redraw()


func _update_banner() -> void:
	if state.is_empty():
		return
	var ph := int(state.ph)
	var pt := int(state.pt)
	var key := ""
	var text := ""
	var col := Color.WHITE
	match ph:
		C.PH_INTRO:
			key = "intro%d" % int(state.rd)
			if pt < C.INTRO_TICKS - 30:
				text = "ROUND %d" % int(state.rd)
				col = Color(1.0, 0.85, 0.5)
		C.PH_FIGHT:
			if pt < 45:
				key = "fight%d" % int(state.rd)
				text = "¡PELEA!"
				col = Color(1.0, 0.45, 0.2)
		C.PH_KO:
			if pt < 80:
				key = "ko%d" % int(state.rd)
				text = "K.O."
				col = Color(1.0, 0.3, 0.3)
		C.PH_MATCH_END:
			key = "end"
			var w := int(state.win)
			if w == -1:
				text = "EMPATE"
				col = Color.WHITE
			elif w == local_index:
				text = "¡VICTORIA!"
				col = Color(1.0, 0.85, 0.3)
			else:
				text = "DERROTA"
				col = Color(0.6, 0.7, 1.0)
	if key != "" and key != _banner_key and text != "":
		_banner_key = key
		banner = text
		banner_col = col
		banner_t = 1.2
	elif key == "" and ph != C.PH_MATCH_END:
		_banner_key = ""
	if ph == C.PH_MATCH_END and key != _banner_key:
		_banner_key = key


func _draw() -> void:
	if state.is_empty():
		return
	var fs: Array = state.f
	for i in 2:
		_panel(i, fs[i])
	_timer_and_rounds()
	_combo(0)
	_combo(1)
	_banner_draw()
	if ping_ms >= 0:
		_text(Vector2(640, 712), "Ping %d ms" % ping_ms, 16, Color(1, 1, 1, 0.6), HORIZONTAL_ALIGNMENT_CENTER)


func _panel(i: int, f: Dictionary) -> void:
	var left := i == 0
	var x0 := 28.0 if left else 1252.0 - 520.0
	var align := HORIZONTAL_ALIGNMENT_LEFT if left else HORIZONTAL_ALIGNMENT_RIGHT
	var data := CharacterDB.get_char(str(f.cid))
	var accent: Color = data.colors.accent
	var name_pos := Vector2(x0 if left else 1252.0, 34.0)
	_text(name_pos, str(names[i]), 22, Color.WHITE, align)

	# Vida
	var bar_w := 520.0
	var bar_x := x0
	var hp := float(f.hp) / C.MAX_HP
	var tr := float(trail[i]) / C.MAX_HP
	draw_rect(Rect2(bar_x - 4, 42, bar_w + 8, 30), Color(0, 0, 0, 0.6))
	draw_rect(Rect2(bar_x, 46, bar_w * tr, 22), Color(1, 1, 1, 0.85))
	var hp_col := Color(0.35, 0.95, 0.45) if hp > 0.35 else Color(1.0, 0.3, 0.25)
	draw_rect(Rect2(bar_x, 46, bar_w * hp, 22), hp_col)
	draw_rect(Rect2(bar_x, 46, bar_w * hp, 6), Color(1, 1, 1, 0.35))
	# Maná
	var mp := float(f.mp) / C.MAX_MP
	draw_rect(Rect2(bar_x - 4, 78, bar_w * 0.72 + 8, 16), Color(0, 0, 0, 0.6))
	draw_rect(Rect2(bar_x, 82, bar_w * 0.72 * mp, 8), Color(0.35, 0.7, 1.0))
	# Poder
	var pw := float(f.pw) / C.MAX_POWER
	draw_rect(Rect2(bar_x - 4, 98, bar_w * 0.5 + 8, 14), Color(0, 0, 0, 0.6))
	var full := pw >= 1.0
	var pw_col := Color(1.0, 0.82, 0.25) if not full else Color(1.0, 0.95, 0.6, 0.6 + 0.4 * sin(Time.get_ticks_msec() * 0.012))
	draw_rect(Rect2(bar_x, 102, bar_w * 0.5 * pw, 6), pw_col)
	if full:
		_text(Vector2(bar_x + bar_w * 0.5 + 12, 110), "ULTIMATE LISTO", 14, Color(1, 0.9, 0.5), align)
	# Transformación
	if bool(f.tr):
		var rem := float(data.transform.get("duration", 600))
		var left_t := float(f.get("trt", 0)) / rem
		draw_rect(Rect2(bar_x, 118, bar_w * 0.5 * left_t, 5), accent)
		_text(Vector2(x0 if left else 1252.0, 136), str(data.transform.name), 14, accent, align)


func _timer_and_rounds() -> void:
	var secs := int(ceil(float(state.tm) / float(C.TICK_HZ)))
	var tm_col := Color.WHITE if secs > 10 else Color(1.0, 0.4, 0.3)
	draw_rect(Rect2(586, 26, 108, 52), Color(0, 0, 0, 0.55))
	_text(Vector2(640, 64), str(secs), 40, tm_col, HORIZONTAL_ALIGNMENT_CENTER)
	var rw: Array = state.rw
	for i in 2:
		for k in C.ROUNDS_TO_WIN:
			var cx := (606.0 - 18.0 * float(k)) if i == 0 else (674.0 + 18.0 * float(k))
			var won := int(rw[i]) > k
			draw_circle(Vector2(cx, 92), 7.0, Color(1.0, 0.85, 0.3) if won else Color(0.2, 0.15, 0.25, 0.8))
			draw_arc(Vector2(cx, 92), 7.0, 0.0, TAU, 14, Color(0, 0, 0, 0.8), 1.5, true)


func _combo(i: int) -> void:
	var cb: Array = state.get("cb", [])
	if cb.size() < 2:
		return
	var c: Dictionary = cb[i]
	var hits := int(c.hits)
	if hits < 2:
		return
	var x := 40.0 if i == 0 else 1240.0
	var align := HORIZONTAL_ALIGNMENT_LEFT if i == 0 else HORIZONTAL_ALIGNMENT_RIGHT
	var col := Color(1.0, 0.85, 0.3) if int(c.kinds) != 3 else Color(0.8, 0.6, 1.0)
	_text(Vector2(x, 200), "%d GOLPES" % hits, 40, col, align)
	_text(Vector2(x, 234), "%d daño" % int(c.dmg), 20, Color(1, 1, 1, 0.9), align)
	if int(c.kinds) == 3:
		_text(Vector2(x, 260), "COMBO MIXTO +10%", 16, Color(0.85, 0.7, 1.0), align)


func _banner_draw() -> void:
	if banner_t <= 0.0 or banner == "":
		return
	var k := clampf(banner_t / 1.2, 0.0, 1.0)
	var s := 1.0 + (1.0 - k) * 0.25
	var pos := Vector2(640, 330)
	var size := int(84.0 * s)
	_text(pos, banner, size, Color(banner_col, minf(1.0, k * 2.0)), HORIZONTAL_ALIGNMENT_CENTER)


func _text(pos: Vector2, s: String, size: int, col: Color, align: HorizontalAlignment) -> void:
	if _font == null or s == "":
		return
	draw_string_outline(_font, pos, s, align, -1, size, maxi(2, size / 10), Color(0, 0, 0, 0.75 * col.a))
	draw_string(_font, pos, s, align, -1, size, col)
