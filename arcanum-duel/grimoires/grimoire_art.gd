class_name GrimoireArt
extends RefCounted
## Libro mágico de cada luchador: se abre al lanzar magia, sus páginas reaccionan a los
## golpes y aparecen símbolos que giran a su alrededor.

const INK := Color(0.07, 0.04, 0.10)


## open_amt: 0..1 (cerrado..abierto). react: 0..1 (intensidad de reacción a un golpe).
static func draw(ci: CanvasItem, center: Vector2, open_amt: float, cover: Color, page: Color,
		rune: String, t: float, react: float, low: bool) -> void:
	var o := clampf(open_amt, 0.0, 1.0)
	if o <= 0.01:
		return
	var shake := sin(t * 40.0) * 2.0 * react
	var c := center + Vector2(shake, 0.0)
	if not low:
		ci.draw_circle(c, 56.0 * o, Color(cover.lightened(0.5), 0.10 * o))

	# Símbolos que giran alrededor del libro
	var sym_col := Color(1.0, 0.85, 0.45) if rune == "fire" else Color(0.6, 0.95, 1.0)
	for i in 6:
		var a := t * 1.6 + float(i) * TAU / 6.0
		var r := 46.0 + 6.0 * sin(t * 3.0 + float(i))
		var sp := c + Vector2(cos(a) * r, sin(a) * r * 0.55)
		_rune(ci, sp, 6.0 + 2.0 * o, sym_col * Color(1, 1, 1, 0.5 + 0.5 * o), rune, t + float(i))

	# Páginas abiertas
	var half := lerpf(6.0, 52.0, o)
	var lift := sin(t * 9.0) * 2.5 * react
	var left := PackedVector2Array([c + Vector2(-2, -4), c + Vector2(-half, -12 + lift), c + Vector2(-half - 3, 10 + lift), c + Vector2(-2, 6)])
	var right := PackedVector2Array([c + Vector2(2, -4), c + Vector2(half, -12 - lift), c + Vector2(half + 3, 10 - lift), c + Vector2(2, 6)])
	var cover_c := cover.lerp(Color(1, 0.8, 0.4), react * 0.4)
	# Tapa trasera
	var back := PackedVector2Array([c + Vector2(-half - 6, -15 + lift), c + Vector2(half + 6, -15 - lift), c + Vector2(half + 8, 13 - lift), c + Vector2(-half - 6, 13 + lift)])
	FighterArt.fill(ci, back, cover_c)
	ci.draw_polyline(_closed(back), INK, 2.0, true)
	FighterArt.fill(ci, left, page)
	FighterArt.fill(ci, right, page)
	ci.draw_polyline(_closed(left), INK, 1.6, true)
	ci.draw_polyline(_closed(right), INK, 1.6, true)
	# Líneas de texto
	for k in 4:
		var yy := -6.0 + float(k) * 6.0
		ci.draw_line(c + Vector2(-half * 0.75, yy), c + Vector2(-half * 0.2, yy + 0.5), Color(0.3, 0.2, 0.25, 0.5 * o), 1.2)
		ci.draw_line(c + Vector2(half * 0.2, yy + 0.5), c + Vector2(half * 0.75, yy), Color(0.3, 0.2, 0.25, 0.5 * o), 1.2)
	# Símbolo central que brilla al abrirse
	var pulse := 0.5 + 0.5 * sin(t * 6.0)
	_rune(ci, c + Vector2(0, -2), 9.0 * o + 3.0 * pulse * react, sym_col, rune, t)


static func _closed(pts: PackedVector2Array) -> PackedVector2Array:
	var out := pts.duplicate()
	out.append(pts[0])
	return out


static func _rune(ci: CanvasItem, p: Vector2, r: float, col: Color, kind: String, t: float) -> void:
	if kind == "fire":
		var tri := PackedVector2Array([p + Vector2(0, -r), p + Vector2(r * 0.87, r * 0.5), p + Vector2(-r * 0.87, r * 0.5)])
		ci.draw_polyline(PackedVector2Array([tri[0], tri[1], tri[2], tri[0]]), col, 1.8, true)
		ci.draw_circle(p, r * 0.22, col)
	else:
		var hex := PackedVector2Array()
		for k in 6:
			var a := t * 0.7 + float(k) * TAU / 6.0
			hex.append(p + Vector2(cos(a), sin(a)) * r)
		ci.draw_polyline(_closed(hex), col, 1.6, true)
		ci.draw_line(p - Vector2(r * 0.5, 0), p + Vector2(r * 0.5, 0), col, 1.0, true)
