class_name BattleView
extends Node2D
## Dibuja la partida a partir de un diccionario de estado (el mismo que llega por red).
## Gestiona cámara, impactos, física secundaria (pelo y capa), transiciones de pose,
## estelas de arma, preparación de magia y encuadre cinematográfico. Nada de esto
## modifica la simulación: es solo presentación, así que funciona igual en red.

const FOCUS_Y := 230.0
const HALF_VIEW := Vector2(640.0, 360.0)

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

# Animación secundaria por luchador
var anim: Array = [{}, {}]
var hair_x := [0.0, 0.0]
var hair_v := [0.0, 0.0]
var prev_x := [0.0, 0.0]
var prev_st := [-1, -1]
var squash := [0.0, 0.0]
var recoil := [0.0, 0.0]
var knock_t := [0.0, 0.0]
var fall := [1.0, 1.0]
var hands: Array = [Vector2.ZERO, Vector2.ZERO]
var trails: Array = [[], []]

# Impacto de cámara y encuadre
var punch := 0.0
var punch_dir := 1.0
var screen_flash_a := 0.0
var cine_amt := 0.0
var _started := false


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


## Llamado al recibir un golpe de un luchador (destello, retroceso y empuje de cámara).
## `index` es el luchador que recibe el golpe.
func hit_flash(index: int, strength: float) -> void:
	if index < 0 or index >= 2:
		return
	var s := clampf(strength, 0.0, 1.0)
	flash[index] = s
	book_react[index] = 1.0
	recoil[index] = maxf(recoil[index], s)
	punch = maxf(punch, s)
	var fs: Array = state.get("f", [])
	if fs.size() == 2:
		var dx := float((fs[index] as Dictionary).x) - float((fs[1 - index] as Dictionary).x)
		punch_dir = signf(dx) if dx != 0.0 else 1.0


## Destello blanco de pantalla (crítico, KO, parada).
func screen_flash(amount: float) -> void:
	screen_flash_a = maxf(screen_flash_a, clampf(amount, 0.0, 1.0))


func _process(delta: float) -> void:
	time += delta
	for i in 2:
		flash[i] = maxf(0.0, flash[i] - delta * 4.0)
		book_react[i] = maxf(0.0, book_react[i] - delta * 3.0)
		recoil[i] = maxf(0.0, recoil[i] - delta * 7.0)
		squash[i] = maxf(0.0, squash[i] - delta * 7.5)
	punch = maxf(0.0, punch - delta * 5.0)
	screen_flash_a = maxf(0.0, screen_flash_a - delta * 3.0)
	if state.is_empty():
		queue_redraw()
		return
	var fs: Array = state.f
	var cine_who := int(state.get("cine", -1))
	var target_zoom := 1.0
	var focus := clampf((float((fs[0] as Dictionary).x) + float((fs[1] as Dictionary).x)) * 0.125, -150.0, 150.0)
	if cine_who >= 0:
		target_zoom = 1.32
		focus = clampf(float((fs[cine_who] as Dictionary).x) * 0.6, -340.0, 340.0)
	cine_amt = move_toward(cine_amt, 1.0 if cine_who >= 0 else 0.0, delta * 4.0)
	zoom_now = lerpf(zoom_now, target_zoom, minf(1.0, delta * 5.0))
	cam_x = lerpf(cam_x, focus, minf(1.0, delta * 6.0))
	camera.zoom = Vector2(zoom_now, zoom_now) * (1.0 + 0.035 * punch)
	camera.position = Vector2(cam_x, FOCUS_Y + (zoom_now - 1.0) * -40.0)
	var sh := float(state.get("sh", 0.0))
	var shake := Vector2.ZERO
	if not low and sh > 0.1:
		shake = Vector2(randf_range(-sh, sh), randf_range(-sh, sh))
	# Empuje de cámara: un tirón en la dirección del golpe que se recupera.
	var push := Vector2(punch_dir * punch * 12.0, -punch * 5.0) if not low else Vector2.ZERO
	camera.offset = shake + push

	for i in 2:
		var f: Dictionary = fs[i]
		_update_fighter(i, f, delta)
		var casting := _is_casting(f)
		var target_open := 1.0 if casting else 0.0
		book_open[i] = move_toward(float(book_open[i]), target_open, delta * 5.0)
	queue_redraw()


## Física secundaria, transiciones de estado y actualización de la pose de un luchador.
func _update_fighter(i: int, f: Dictionary, dt: float) -> void:
	var x := float(f.x)
	var st := int(f.st)
	var face := float(f.f)
	# Velocidad en píxeles por tick (60 ticks/s) a partir del desplazamiento entre fotogramas.
	var vel := 0.0
	if _started and dt > 0.0:
		vel = (x - float(prev_x[i])) / (dt * 60.0)
	# Pelo y capa: un muelle amortiguado que se queda atrás al moverse y vuelve al parar.
	var target := clampf(-vel * 2.2, -16.0, 16.0)
	hair_v[i] += ((target - hair_x[i]) * 110.0 - hair_v[i] * 8.0) * dt
	hair_x[i] = clampf(hair_x[i] + hair_v[i] * dt, -22.0, 22.0)
	# Aterrizaje: si venía de un salto, aplasta al tocar el suelo.
	if int(prev_st[i]) == C.ST_JUMP and st != C.ST_JUMP:
		squash[i] = 1.0
	# Caída: el avance de la caída va de 0 a 1 al entrar en KNOCK.
	if st == C.ST_KNOCK:
		if int(prev_st[i]) != C.ST_KNOCK:
			knock_t[i] = 0.0
		knock_t[i] += dt
		fall[i] = Pose.ease_out_cubic(knock_t[i] / 0.28)
	else:
		fall[i] = 1.0
	Pose.update_anim(anim[i], f, time, dt)
	var a: Dictionary = anim[i]
	a.squash = squash[i]
	a.recoil = recoil[i]
	a.hair = hair_x[i]
	a.fall = fall[i]
	# Posición de la mano delantera (para estelas y magia)
	var j := Pose.joints(a.pose)
	hands[i] = Vector2(x + float(j.ha_f.x) * face, float(f.y) + float(j.ha_f.y))
	# Estela del arma: solo mientras se ataca cuerpo a cuerpo.
	var trail: Array = trails[i]
	if st == C.ST_MOVE and _is_melee(f):
		trail.append(hands[i])
		if trail.size() > 7:
			trail.pop_front()
	elif not trail.is_empty():
		trail.pop_front()
	prev_x[i] = x
	prev_st[i] = st
	_started = true


static func _is_melee(f: Dictionary) -> bool:
	var mv := str(f.mv)
	return mv.begins_with("light") or mv.begins_with("heavy") or mv.begins_with("air_") or mv.begins_with("crouch_") or mv == "grab" or mv == "super"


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
		_shadow(f, squash[i])
	for i in 2:
		var f: Dictionary = fs[i]
		var aura_col := _aura_color(f)
		if aura_col.a > 0.0 and not low:
			draw_circle(Vector2(float(f.x), float(f.y) - 80.0), 90.0, Color(aura_col, 0.06))
		_draw_trail(i, f)
		FighterArt.draw(self, f, time, flash[i], anim[i])
		_draw_gather(i, f)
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
	_draw_frame()


func _shadow(f: Dictionary, sq: float) -> void:
	var sx := 46.0 - maxf(0.0, (C.FLOOR_Y - float(f.y))) * 0.08
	sx *= 1.0 + 0.12 * sq
	var sy := 8.0 * (1.0 - 0.16 * sq)
	var pts := PackedVector2Array()
	for k in 18:
		var a := float(k) * TAU / 18.0
		pts.append(Vector2(float(f.x) + cos(a) * sx, C.FLOOR_Y + 4.0 + sin(a) * sy))
	draw_colored_polygon(pts, Color(0, 0, 0, 0.35))


func _aura_color(f: Dictionary) -> Color:
	if not bool(f.tr):
		return Color(0, 0, 0, 0)
	var data := CharacterDB.get_char(str(f.cid))
	return data.transform.aura


## Estela de la hoja o la lanza: más visible cuanto más rápido se mueve.
func _draw_trail(i: int, f: Dictionary) -> void:
	var trail: Array = trails[i]
	if trail.size() < 2 or low:
		return
	var col := CharacterDB.get_char(str(f.cid)).colors.glow as Color
	for k in range(1, trail.size()):
		var a := float(k) / float(trail.size())
		draw_line(trail[k - 1], trail[k], Color(col, 0.45 * a), 2.0 + 6.0 * a, true)


## Preparación de magia: las chispas se concentran en la mano durante la carga.
func _draw_gather(i: int, f: Dictionary) -> void:
	if int(f.st) != C.ST_MOVE or not _is_casting(f) or low:
		return
	var md := Pose.move_data(f)
	var dur := float(md.get("dur", 30))
	if dur <= 0.0:
		return
	var k := clampf(float(f.mf) / dur, 0.0, 1.0)
	var col := CharacterDB.get_char(str(f.cid)).colors.glow as Color
	var hand: Vector2 = hands[i]
	draw_circle(hand, 3.0 + 10.0 * k, Color(col, 0.25 * k))
	for n in 8:
		var a := time * 5.0 + float(n) * TAU / 8.0
		var r := lerpf(70.0, 8.0, k)
		var p := hand + Vector2(cos(a), sin(a)) * r
		draw_circle(p, 2.0 + 1.5 * k, Color(col, 0.4 + 0.5 * k))


## Encuadre cinematográfico (franjas negras) y destello de pantalla, en coordenadas de cámara.
func _draw_frame() -> void:
	var cc := camera.get_screen_center_position()
	var hw := HALF_VIEW.x / zoom_now
	var hh := HALF_VIEW.y / zoom_now
	if cine_amt > 0.01:
		var bar := 90.0 * cine_amt / zoom_now
		draw_rect(Rect2(cc.x - hw, cc.y - hh, 2.0 * hw, bar), Color(0, 0, 0, 0.92))
		draw_rect(Rect2(cc.x - hw, cc.y + hh - bar, 2.0 * hw, bar), Color(0, 0, 0, 0.92))
	if screen_flash_a > 0.01:
		draw_rect(Rect2(cc.x - hw, cc.y - hh, 2.0 * hw, 2.0 * hh), Color(1.0, 0.97, 0.9, screen_flash_a))


func _speed_lines() -> void:
	var c := Vector2(cam_x, FOCUS_Y)
	for i in 36:
		var a := float(i) * TAU / 36.0 + sin(float(i)) * 0.03
		var r0 := 380.0 + float((i * 37) % 90)
		var r1 := r0 + 180.0
		draw_line(c + Vector2(cos(a), sin(a)) * r0, c + Vector2(cos(a), sin(a)) * r1, Color(1, 1, 1, 0.12), 3.0)
