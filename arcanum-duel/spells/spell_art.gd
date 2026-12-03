class_name SpellArt
extends RefCounted
## Dibujo de la magia en el escenario: proyectiles de fuego, lanzas y esquirlas de
## cristal, muros prismáticos y zonas de llamas o cristal.

const INK := Color(0.07, 0.04, 0.10)


static func draw(ci: CanvasItem, e: Dictionary, t: float, low: bool) -> void:
	var k := str(e.k)
	var p := Vector2(float(e.x), float(e.y))
	var w := float(e.w)
	var h := float(e.h)
	var style := str(e.st)
	match k:
		"orb":
			if style == "fire":
				_fire_orb(ci, p, w, float(e.vx), t, low)
			else:
				_crystal_spear(ci, p, w, h, float(e.vx), t)
		"shard":
			_shard(ci, p, w, h, t, float(e.vy))
		"wall":
			_wall(ci, p, w, h, t)
		"zone":
			if style == "fire":
				_flame_pillar(ci, p, w, h, t, low)
			elif w > h * 1.5:
				_crystal_beam(ci, p, w, h, t)
			else:
				_crystal_cluster(ci, p, w, h, t)
		_:
			pass


static func _fire_orb(ci: CanvasItem, p: Vector2, r: float, vx: float, t: float, low: bool) -> void:
	var dir := -signf(vx) if vx != 0.0 else -1.0
	var flick := sin(t * 30.0) * 3.0
	if not low:
		for i in 4:
			var tail := p + Vector2(dir * (r * (0.6 + 0.35 * float(i))), flick * float(i) * 0.4)
			ci.draw_circle(tail, r * (0.55 - 0.1 * float(i)), Color(1.0, 0.5 + 0.1 * float(i), 0.1, 0.35 - 0.06 * float(i)))
	ci.draw_circle(p, r * 1.25, Color(1.0, 0.45, 0.1, 0.18))
	ci.draw_circle(p, r * 0.85, Color(1.0, 0.55, 0.15, 0.55))
	ci.draw_circle(p, r * 0.5, Color(1.0, 0.92, 0.55))
	ci.draw_arc(p, r * 0.85, t * 6.0, t * 6.0 + PI * 1.3, 16, Color(1.0, 0.9, 0.5, 0.8), 2.0, true)


static func _crystal_spear(ci: CanvasItem, p: Vector2, len: float, thick: float, vx: float, t: float) -> void:
	var d := Vector2(signf(vx) if vx != 0.0 else 1.0, 0.0)
	var perp := Vector2(0, 1)
	var tip := p + d * len * 0.5
	var tail := p - d * len * 0.5
	var glow := 0.5 + 0.5 * sin(t * 14.0)
	ci.draw_line(tail, tip, Color(0.5, 0.95, 1.0, 0.25 + 0.15 * glow), thick * 2.2, true)
	var pts := PackedVector2Array([tip, p + perp * thick * 0.5, tail, p - perp * thick * 0.5])
	FighterArt.fill(ci, pts, Color(0.8, 0.98, 1.0))
	ci.draw_polyline(PackedVector2Array([pts[0], pts[1], pts[2], pts[3], pts[0]]), INK, 1.5, true)


static func _shard(ci: CanvasItem, p: Vector2, w: float, h: float, t: float, vy: float) -> void:
	var pts := PackedVector2Array([
		p + Vector2(0, -h * 0.5), p + Vector2(w * 0.5, 0), p + Vector2(0, h * 0.5), p + Vector2(-w * 0.5, 0),
	])
	var shine := 0.5 + 0.5 * sin(t * 5.0 + p.x)
	FighterArt.fill(ci, pts, Color(0.55, 0.9, 1.0, 0.92).lerp(Color(1, 1, 1), shine * 0.3))
	ci.draw_polyline(PackedVector2Array([pts[0], pts[1], pts[2], pts[3], pts[0]]), INK, 1.4, true)
	if absf(vy) > 0.5:
		ci.draw_line(p + Vector2(0, -h), p + Vector2(0, -h * 0.5 - 14.0), Color(0.6, 0.95, 1.0, 0.35), 2.0)


static func _wall(ci: CanvasItem, p: Vector2, w: float, h: float, t: float) -> void:
	var r := Rect2(p - Vector2(w, h) * 0.5, Vector2(w, h))
	ci.draw_rect(r, Color(0.55, 0.9, 1.0, 0.45))
	ci.draw_rect(Rect2(r.position + Vector2(3, 3), r.size - Vector2(6, 6)), Color(0.85, 0.98, 1.0, 0.35))
	var sweep := fmod(t * 120.0, h + 80.0) - 40.0
	ci.draw_line(Vector2(r.position.x, r.position.y + sweep), Vector2(r.end.x, r.position.y + sweep - 30.0), Color(1, 1, 1, 0.7), 3.0)
	for i in 3:
		var yy := r.position.y + h * (0.25 + 0.25 * float(i))
		ci.draw_line(Vector2(r.position.x + 2, yy), Vector2(r.end.x - 2, yy + 8.0), Color(1, 1, 1, 0.35), 1.0)
	ci.draw_rect(r, INK, false, 2.0)


static func _flame_pillar(ci: CanvasItem, p: Vector2, w: float, h: float, t: float, low: bool) -> void:
	var base := p + Vector2(0, h * 0.5)
	ci.draw_rect(Rect2(base - Vector2(w * 0.5, 8.0), Vector2(w, 10.0)), Color(1.0, 0.5, 0.1, 0.5))
	var tongues := 3 if low else 5
	for i in tongues:
		var x := -w * 0.4 + (w * 0.8) * float(i) / float(tongues - 1)
		var height := h * (0.55 + 0.35 * sin(t * 9.0 + float(i) * 1.7))
		var tip := base + Vector2(x + sin(t * 6.0 + float(i)) * 8.0, -height)
		var pts := PackedVector2Array([base + Vector2(x - w * 0.12, 0), tip, base + Vector2(x + w * 0.12, 0)])
		FighterArt.fill(ci, pts, Color(1.0, 0.45 + 0.1 * float(i % 2), 0.1, 0.55))
		var inner := PackedVector2Array([base + Vector2(x - w * 0.06, 0), base + Vector2(x, -height * 0.6), base + Vector2(x + w * 0.06, 0)])
		FighterArt.fill(ci, inner, Color(1.0, 0.92, 0.5, 0.75))
	if not low:
		ci.draw_circle(p, w * 0.7, Color(1.0, 0.4, 0.1, 0.10))


static func _crystal_beam(ci: CanvasItem, p: Vector2, w: float, h: float, t: float) -> void:
	var r := Rect2(p - Vector2(w, h) * 0.5, Vector2(w, h))
	var flick := 0.6 + 0.4 * sin(t * 40.0)
	ci.draw_rect(r, Color(0.5, 0.95, 1.0, 0.35 * flick))
	ci.draw_rect(Rect2(r.position + Vector2(0, h * 0.35), Vector2(w, h * 0.3)), Color(1, 1, 1, 0.8 * flick))
	ci.draw_rect(r, Color(0.8, 1.0, 1.0, 0.7), false, 2.0)


static func _crystal_cluster(ci: CanvasItem, p: Vector2, w: float, h: float, t: float) -> void:
	var seeds := [0.0, 0.31, 0.62, 0.84, 0.47]
	for i in seeds.size():
		var s: float = seeds[i]
		var x := p.x + (s - 0.5) * w * 0.8
		var height := h * (0.5 + 0.5 * s) * (0.92 + 0.08 * sin(t * 4.0 + float(i)))
		var base := Vector2(x, p.y + h * 0.5)
		var pts := PackedVector2Array([base + Vector2(-9, 0), base + Vector2(0, -height), base + Vector2(9, 0)])
		FighterArt.fill(ci, pts, Color(0.6, 0.94, 1.0, 0.85))
		ci.draw_polyline(PackedVector2Array([pts[0], pts[1], pts[2], pts[0]]), INK, 1.4, true)
