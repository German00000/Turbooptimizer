class_name BattleView
extends Node2D
## Dibuja la partida a partir de un diccionario de estado (el mismo que llega por red).
## Gestiona cámara, zoom cinematográfico, temblor, destellos y libros mágicos.

const FOCUS_Y := 230.0

var state: Dictionary = {}
var stage: Dictionary = {}
var low := false
var time := 0.0
var camera: Camera2D
var flash := [0.0, 0.0]
var book_open := [0.0, 0.0]
var book_react := [0.0, 0.0]
var zoom_now := 1.0
var cam_x := 0.0


func setup(stage_dict: Dictionary, is_low: bool) -> void:
	stage = stage_dict
	low = is_low
	camera = Camera2D.new()
	camera.position = Vector2(0, FOCUS_Y)
	camera.enabled = true
	camera.position_smoothing_enabled = false
	add_child(camera)


func set_state(s: Dictionary) -> void:
	state = s


## Llamado al recibir un golpe de un luchador (para el destello blanco).
func hit_flash(index: int, strength: float) -> void:
	if index >= 0 and index < 2:
		flash[index] = clampf(strength, 0.0, 1.0)
		book_react[index] = 1.0


func _process(delta: float) -> void:
	time += delta
	for i in 2:
		flash[i] = maxf(0.0, flash[i] - delta * 4.0)
		book_react[i] = maxf(0.0, book_react[i] - delta * 3.0)
	if state.is_empty():
		queue_redraw()
		return
	var fs: Array = state.f
	var target_zoom := 1.0
	var focus := 0.0
	var mid := (float((fs[0] as Dictionary).x) + float((fs[1] as Dictionary).x)) * 0.5
	focus = clampf(mid * 0.25, -150.0, 150.0)
	var cine_who := int(state.get("cine", -1))
	if cine_who >= 0:
		target_zoom = 1.32
		focus = clampf(float((fs[cine_who] as Dictionary).x) * 0.6, -340.0, 340.0)
	zoom_now = lerpf(zoom_now, target_zoom, minf(1.0, delta * 5.0))
	cam_x = lerpf(cam_x, focus, minf(1.0, delta * 6.0))
	camera.zoom = Vector2(zoom_now, zoom_now)
	camera.position = Vector2(cam_x, FOCUS_Y + (zoom_now - 1.0) * -40.0)
	var sh := float(state.get("sh", 0.0))
	if not low and sh > 0.1:
		camera.offset = Vector2(randf_range(-sh, sh), randf_range(-sh, sh))
	else:
		camera.offset = Vector2.ZERO
	for i in 2:
		var f: Dictionary = fs[i]
		var casting := _is_casting(f)
		var target_open := 1.0 if casting else 0.0
		book_open[i] = move_toward(float(book_open[i]), target_open, delta * 5.0)
	queue_redraw()


static func _is_casting(f: Dictionary) -> bool:
	if int(f.st) != C.ST_MOVE:
		return false
	var mv := str(f.mv)
	return mv.begins_with("spell") or mv.begins_with("t_spell") or mv == "super" or mv == "ult" or mv == "transform"


func _draw() -> void:
	if state.is_empty():
		return
	StageArt.draw(self, stage, time, low)
	var es: Array = state.e
	for e in es:
		var d: Dictionary = e
		if str(d.k) == "zone":
			SpellArt.draw(self, d, time, low)
	var fs: Array = state.f
	for i in 2:
		var f: Dictionary = fs[i]
		_shadow(f)
	for i in 2:
		var f: Dictionary = fs[i]
		var aura_col := _aura_color(f)
		if aura_col.a > 0.0 and not low:
			draw_circle(Vector2(float(f.x), float(f.y) - 80.0), 90.0, Color(aura_col, 0.06))
		FighterArt.draw(self, f, time, flash[i])
		if book_open[i] > 0.01:
			var bp := Vector2(float(f.x) + float(f.f) * 72.0, float(f.y) - 118.0)
			var data := CharacterDB.get_char(str(f.cid))
			var book: Dictionary = data.grimoire
			GrimoireArt.draw(self, bp, float(book_open[i]), book.cover, book.page, str(book.rune), time, float(book_react[i]), low)
	for e in es:
		var d: Dictionary = e
		if str(d.k) != "zone":
			SpellArt.draw(self, d, time, low)
	if int(state.get("cine", -1)) >= 0 and not low:
		_speed_lines()


func _shadow(f: Dictionary) -> void:
	var sx := 46.0 - maxf(0.0, (C.FLOOR_Y - float(f.y))) * 0.08
	var pts := PackedVector2Array()
	for k in 18:
		var a := float(k) * TAU / 18.0
		pts.append(Vector2(float(f.x) + cos(a) * sx, C.FLOOR_Y + 4.0 + sin(a) * 8.0))
	draw_colored_polygon(pts, Color(0, 0, 0, 0.35))


func _aura_color(f: Dictionary) -> Color:
	if not bool(f.tr):
		return Color(0, 0, 0, 0)
	var data := CharacterDB.get_char(str(f.cid))
	return data.transform.aura


func _speed_lines() -> void:
	var c := Vector2(cam_x, FOCUS_Y)
	for i in 36:
		var a := float(i) * TAU / 36.0 + sin(float(i)) * 0.03
		var r0 := 380.0 + float((i * 37) % 90)
		var r1 := r0 + 180.0
		draw_line(c + Vector2(cos(a), sin(a)) * r0, c + Vector2(cos(a), sin(a)) * r1, Color(1, 1, 1, 0.12), 3.0)
