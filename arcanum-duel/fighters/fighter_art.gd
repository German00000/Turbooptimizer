class_name FighterArt
extends RefCounted
## Dibujo procedural de los luchadores con estética de anime: contorno grueso, sombreado
## plano, pelo y capa animados, y armas con brillo. No usa imágenes.

const INK := Color(0.07, 0.04, 0.10)


## Dibuja un luchador en `ci` (CanvasItem). Devuelve la posición mundial de la mano
## delantera (para colocar el libro mágico).
static func draw(ci: CanvasItem, f: Dictionary, t: float, flash: float) -> Vector2:
	var data := CharacterDB.get_char(str(f.cid))
	var col: Dictionary = data.colors
	var md: Dictionary = {}
	if str(f.mv) != "":
		md = data.moves.get(str(f.mv), {})
	var p := Pose.params(f, md, t)
	var j := Pose.joints(p)
	var face := float(f.f)
	var origin := Vector2(float(f.x), float(f.y))
	var rot := 0.0
	var scl := Vector2(face, 1.0)
	if int(f.st) == C.ST_KNOCK:
		rot = PI * 0.5 * face
		scl = Vector2.ONE
		origin = origin + Vector2(-face * 92.0, -20.0)

	ci.draw_set_transform(origin, rot, scl)

	if bool(f.tr):
		_aura(ci, data, t)

	var armor: Color = _tint(col.armor, flash)
	var pants: Color = _tint(col.armor.darkened(0.25), flash)
	var skin: Color = _tint(col.skin, flash)
	var cape: Color = _tint(col.cape, flash)

	# Capa (detrás del cuerpo)
	_cape(ci, j, cape, t, str(data.id))

	# Brazo trasero
	_limb(ci, j.sh_b, j.el_b, j.ha_b, 9.0, armor.darkened(0.2))
	ci.draw_circle(j.ha_b, 5.0, skin)

	# Pierna trasera
	_limb(ci, j.hip, j.kn_b, j.ft_b, 12.0, pants.darkened(0.15))
	_boot(ci, j.ft_b, data)

	# Torso con sombreado plano
	var d: Vector2 = j.up
	var perp := Vector2(-d.y, d.x)
	var torso := PackedVector2Array([
		j.neck - perp * 12.0 + d * 6.0, j.neck + perp * 12.0 + d * 6.0,
		j.hip + perp * 11.0, j.hip - perp * 11.0,
	])
	_outlined(ci, torso, armor)
	var shade := PackedVector2Array([j.hip - perp * 11.0, j.hip, j.neck, j.neck - perp * 12.0 + d * 6.0])
	fill(ci, shade, armor.darkened(0.18))
	ci.draw_line(j.neck + d * 4.0, j.hip, _tint(col.trim, flash), 3.0, true)
	ci.draw_circle(j.neck + d * 14.0 - perp * 2.0, 3.0, _tint(col.trim, flash))

	# Pierna delantera
	_limb(ci, j.hip, j.kn_f, j.ft_f, 12.0, pants)
	_boot(ci, j.ft_f, data)

	# Cabeza y pelo
	_head(ci, j, data, col, skin, flash, t)

	# Brazo delantero y arma
	_limb(ci, j.sh_f, j.el_f, j.ha_f, 9.0, armor)
	ci.draw_circle(j.ha_f, 5.5, skin)
	var fdir: Vector2 = (j.ha_f - j.el_f).normalized()
	_weapon(ci, data, j.ha_f, fdir, col, t, bool(f.tr))

	ci.draw_set_transform(Vector2.ZERO, 0.0, Vector2.ONE)
	return origin + _to_world(j.ha_f, face, rot)


static func _to_world(local: Vector2, face: float, rot: float) -> Vector2:
	if rot != 0.0:
		return local.rotated(rot)
	return Vector2(local.x * face, local.y)


static func _tint(c: Color, flash: float) -> Color:
	return c.lerp(Color(1, 1, 1), clampf(flash, 0.0, 1.0) * 0.85)


static func _limb(ci: CanvasItem, a: Vector2, b: Vector2, c: Vector2, width: float, color: Color) -> void:
	ci.draw_polyline(PackedVector2Array([a, b, c]), INK, width + 4.0, true)
	ci.draw_polyline(PackedVector2Array([a, b, c]), color, width, true)


static func _outlined(ci: CanvasItem, pts: PackedVector2Array, fill_col: Color) -> void:
	fill(ci, pts, fill_col)
	var closed := pts.duplicate()
	closed.append(pts[0])
	ci.draw_polyline(closed, INK, 2.5, true)


## Relleno seguro: si el polígono se autointersecta (puede pasar con el viento de la
## capa o el pelo) se dibuja solo su contorno en vez de provocar un error de triangulación.
static func fill(ci: CanvasItem, pts: PackedVector2Array, col: Color) -> void:
	if pts.size() < 3:
		return
	if Geometry2D.triangulate_polygon(pts).is_empty():
		var closed := pts.duplicate()
		closed.append(pts[0])
		ci.draw_polyline(closed, col, 2.0, true)
		return
	ci.draw_colored_polygon(pts, col)


static func _boot(ci: CanvasItem, at: Vector2, data: Dictionary) -> void:
	var boot := Color(0.12, 0.10, 0.14) if str(data.id) == "ardan" else Color(0.85, 0.92, 0.98)
	ci.draw_circle(at + Vector2(3, 0), 7.5, INK)
	ci.draw_circle(at + Vector2(3, -1), 6.0, boot)


static func _cape(ci: CanvasItem, j: Dictionary, col: Color, t: float, cid: String) -> void:
	var d: Vector2 = j.up
	var perp := Vector2(-d.y, d.x)
	var wave := sin(t * 4.2) * 5.0
	var sh: Vector2 = j.sh_b
	var hip: Vector2 = j.hip
	if cid == "seren":
		# Capa larga de cristal, con pliegues
		var pts := PackedVector2Array([
			sh + perp * 6.0, sh - perp * 8.0,
			hip - perp * 12.0 + Vector2(-16.0, 14.0), hip + Vector2(-44.0 + wave, 56.0),
			hip + Vector2(-8.0, 58.0 + wave * 0.5), hip + perp * 6.0,
		])
		_outlined(ci, pts, col)
	else:
		# Capa corta ondeante con borde de llama
		var pts2 := PackedVector2Array([
			sh + perp * 8.0, sh - perp * 8.0,
			hip - perp * 10.0 + Vector2(-26.0 + wave, 36.0),
			hip + Vector2(-38.0 - wave, 40.0), hip + perp * 9.0,
		])
		_outlined(ci, pts2, col)


static func _head(ci: CanvasItem, j: Dictionary, data: Dictionary, col: Dictionary, skin: Color, flash: float, t: float) -> void:
	var c: Vector2 = j.head
	var hair: Color = _tint(col.hair, flash)
	var cid := str(data.id)
	if cid == "seren":
		# Pelo largo con cola
		var back := PackedVector2Array([
			c + Vector2(-6, -14), c + Vector2(-22, -8), c + Vector2(-34, 16 + sin(t * 3.0) * 3.0),
			c + Vector2(-22, 24), c + Vector2(-10, 12), c + Vector2(-4, 10),
		])
		_outlined(ci, back, hair)
	# Cabeza
	ci.draw_circle(c, 17.0, INK)
	ci.draw_circle(c, 15.5, skin)
	if cid == "ardan":
		# Pelo en llamas: picos hacia atrás
		_outlined(ci, _star(c, 16.0, 30.0, 13.0, 178.0, 372.0, 7), hair)
		fill(ci, PackedVector2Array([c + Vector2(-2, -12), c + Vector2(12, -8), c + Vector2(6, -4), c + Vector2(-6, -6)]), _tint(col.glow, flash))
	else:
		# Flequillo lateral
		var bangs := PackedVector2Array([
			c + Vector2(-16, -2), c + Vector2(-14, -16), c + Vector2(0, -20), c + Vector2(14, -12),
			c + Vector2(16, -2), c + Vector2(8, -6), c + Vector2(-2, -4), c + Vector2(-10, 2),
		])
		_outlined(ci, bangs, hair)
	# Ojos anime
	var eye_c := c + Vector2(7, 1)
	var eye := PackedVector2Array([
		eye_c + Vector2(-4, -3), eye_c + Vector2(4, -4), eye_c + Vector2(5, 3), eye_c + Vector2(-2, 5),
	])
	fill(ci, eye, INK)
	fill(ci, PackedVector2Array([eye_c + Vector2(-2, -2), eye_c + Vector2(3, -2), eye_c + Vector2(3, 3), eye_c + Vector2(-2, 3)]), _tint(col.accent, flash))
	ci.draw_circle(eye_c + Vector2(-1, -2), 1.1, Color.WHITE)
	ci.draw_line(c + Vector2(4, -8), c + Vector2(11, -10), INK, 1.8, true)
	ci.draw_arc(c, 17.0, 0.0, TAU, 24, INK, 2.0, true)


## Estrella de picos con ángulos crecientes: siempre es un polígono simple.
static func _star(center: Vector2, r_in: float, r_out: float, base_r: float, a0_deg: float, a1_deg: float, spikes: int) -> PackedVector2Array:
	var pts := PackedVector2Array()
	var steps := spikes * 2
	for i in steps + 1:
		var a := deg_to_rad(lerpf(a0_deg, a1_deg, float(i) / float(steps)))
		var r := r_out if i % 2 == 0 else r_in
		pts.append(center + Vector2(cos(a), sin(a)) * r * (base_r / 13.0))
	return pts


static func _weapon(ci: CanvasItem, data: Dictionary, hand: Vector2, dir: Vector2, col: Dictionary, t: float, transformed: bool) -> void:
	var pulse := 0.5 + 0.5 * sin(t * 9.0)
	if str(data.style) == "fire":
		var tip := hand + dir * 62.0
		var perp := Vector2(-dir.y, dir.x)
		ci.draw_line(hand, tip, Color(col.accent, 0.25 + 0.15 * pulse), 14.0, true)
		var blade := PackedVector2Array([hand + perp * 4.5, hand + dir * 40.0 + perp * 5.0, tip, hand + dir * 40.0 - perp * 5.0, hand - perp * 4.5])
		_outlined(ci, blade, col.glow if not transformed else Color(1, 0.9, 0.5))
		ci.draw_line(hand - dir * 6.0 - perp * 9.0, hand - dir * 6.0 + perp * 9.0, INK, 4.0, true)
		ci.draw_line(hand - dir * 6.0 - perp * 9.0, hand - dir * 6.0 + perp * 9.0, col.trim, 2.0, true)
	else:
		var top := hand + dir * 58.0
		var base := hand - dir * 14.0
		ci.draw_line(base, top, INK, 6.0, true)
		ci.draw_line(base, top, Color(0.85, 0.80, 0.70), 3.0, true)
		var perp := Vector2(-dir.y, dir.x)
		var gem_c := top + dir * 10.0
		var gem := PackedVector2Array([gem_c + dir * 13.0, gem_c + perp * 8.0, gem_c - dir * 6.0, gem_c - perp * 8.0])
		ci.draw_circle(gem_c, 18.0 + 4.0 * pulse, Color(col.glow, 0.18 + 0.12 * pulse))
		_outlined(ci, gem, Color(col.accent, 0.9))
		fill(ci, PackedVector2Array([gem_c + dir * 6.0, gem_c + perp * 3.0, gem_c - perp * 2.0]), Color(1, 1, 1, 0.6))


static func _aura(ci: CanvasItem, data: Dictionary, t: float) -> void:
	var aura: Color = data.transform.aura
	for i in 3:
		var r := 46.0 + float(i) * 10.0 + sin(t * 7.0 + float(i)) * 4.0
		ci.draw_arc(Vector2(0, -78), r, 0.0, TAU, 28, Color(aura, 0.35 - float(i) * 0.09), 3.0, true)
	for i in 6:
		var a := t * 3.0 + float(i) * TAU / 6.0
		var p := Vector2(cos(a), sin(a) * 0.5) * 60.0 + Vector2(0, -78)
		ci.draw_line(p, p + Vector2(0, -22 - 6.0 * sin(t * 12.0 + float(i))), Color(aura, 0.7), 2.0, true)
