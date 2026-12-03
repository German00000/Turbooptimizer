class_name Fx
extends Node2D
## Efectos de impacto: chispas, explosiones mágicas, anillos de onda y números de daño.
## Todo en un solo nodo con listas (sin crear un nodo por partícula) y con límite de
## partículas según la calidad elegida.

var max_particles := 320
var _parts: Array = []     # {p, v, life, max, col, size, g, ring}
var _texts: Array = []     # {p, s, col, life, max, size}
var _font: Font


func _ready() -> void:
	_font = ThemeDB.fallback_font
	max_particles = 120 if Game.low_quality() else 320


func burst(pos: Vector2, col: Color, count: int, speed: float, life: float, size: float, gravity: float = 180.0) -> void:
	var n := mini(count, max_particles - _parts.size())
	var rng := RandomNumberGenerator.new()
	rng.randomize()
	for i in maxi(n, 0):
		var a := rng.randf() * TAU
		var s := speed * rng.randf_range(0.35, 1.0)
		_parts.append({
			"p": pos, "v": Vector2(cos(a), sin(a)) * s, "life": life * rng.randf_range(0.6, 1.0),
			"max": life, "col": col, "size": size * rng.randf_range(0.6, 1.2), "g": gravity, "ring": false,
		})


func spark_dir(pos: Vector2, dir: Vector2, col: Color, count: int, speed: float) -> void:
	var n := mini(count, max_particles - _parts.size())
	for i in maxi(n, 0):
		var spread := Vector2(-dir.y, dir.x) * randf_range(-speed * 0.5, speed * 0.5)
		_parts.append({
			"p": pos, "v": dir * speed * randf_range(0.5, 1.0) + spread, "life": 0.35,
			"max": 0.35, "col": col, "size": 3.0, "g": 0.0, "ring": false,
		})


func ring(pos: Vector2, col: Color, radius: float, life: float) -> void:
	if _parts.size() >= max_particles:
		return
	_parts.append({"p": pos, "v": Vector2.ZERO, "life": life, "max": life, "col": col, "size": radius, "g": 0.0, "ring": true})


func float_text(pos: Vector2, s: String, col: Color, size: int = 28, life: float = 0.9) -> void:
	_texts.append({"p": pos, "s": s, "col": col, "life": life, "max": life, "size": size})
	if _texts.size() > 40:
		_texts.pop_front()


func _process(delta: float) -> void:
	if _parts.is_empty() and _texts.is_empty():
		return
	var next: Array = []
	for pt in _parts:
		pt.life -= delta
		if pt.life > 0.0:
			pt.v.y += pt.g * delta
			pt.v *= pow(0.2, delta)
			pt.p += pt.v * delta
			next.append(pt)
	_parts = next
	var nt: Array = []
	for tx in _texts:
		tx.life -= delta
		tx.p.y -= 60.0 * delta
		if tx.life > 0.0:
			nt.append(tx)
	_texts = nt
	queue_redraw()


func _draw() -> void:
	for pt in _parts:
		var k: float = clampf(float(pt.life) / float(pt.max), 0.0, 1.0)
		var c: Color = pt.col
		c.a = k
		if bool(pt.ring):
			var r: float = float(pt.size) * (1.0 + (1.0 - k) * 1.6)
			draw_arc(pt.p, r, 0.0, TAU, 32, c, 4.0 * k + 1.0, true)
		else:
			var sz: float = float(pt.size) * (0.4 + 0.6 * k)
			draw_circle(pt.p, sz, c)
	if _font != null:
		for tx in _texts:
			var a: float = clampf(float(tx.life) / float(tx.max) * 2.0, 0.0, 1.0)
			var col: Color = tx.col
			col.a = a
			var pos: Vector2 = tx.p
			draw_string_outline(_font, pos, str(tx.s), HORIZONTAL_ALIGNMENT_CENTER, -1, int(tx.size), 6, Color(0, 0, 0, a))
			draw_string(_font, pos, str(tx.s), HORIZONTAL_ALIGNMENT_CENTER, -1, int(tx.size), col)
