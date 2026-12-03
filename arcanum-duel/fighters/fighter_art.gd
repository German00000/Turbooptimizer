class_name FighterArt
extends RefCounted
## Dibujo procedural de los luchadores con estética de anime: contorno grueso, sombreado
## plano, pelo y capa con respuesta a la inercia, expresiones faciales y armas con brillo.
## No usa imágenes. Recibe la animación suavizada desde `anim` (ver Pose.update_anim).

const INK := Color(0.07, 0.04, 0.10)

## Claves de `anim` que se usan aquí:
##   pose    parámetros de postura suavizados (si falta, se calculan al momento)
##   squash  0..1: aplastamiento al aterrizar
##   recoil  0..1: empuje al recibir un golpe
##   hair    desplazamiento del pelo y la capa por inercia (píxeles)
##   fall    0..1: avance de la caída al suelo


## Dibuja un luchador en `ci` (CanvasItem). Devuelve la posición mundial de la mano
## delantera (para colocar el libro mágico).
static func draw(ci: CanvasItem, f: Dictionary, t: float, flash: float, anim: Dictionary = {}) -> Vector2:
	var data := CharacterDB.get_char(str(f.cid))
	var col: Dictionary = data.colors
	var p: Dictionary = anim.get("pose", Pose.params(f, Pose.move_data(f), t))
	var j := Pose.joints(p)
	var face := float(f.f)
	var origin := Vector2(float(f.x), float(f.y))
	var rot := 0.0
	var scl := Vector2(face, 1.0)
	var hair := float(anim.get("hair", 0.0))
	if int(f.st) == C.ST_KNOCK:
		var fall := clampf(float(anim.get("fall", 1.0)), 0.0, 1.0)
		rot = PI * 0.5 * face * fall
		scl = Vector2.ONE
		origin = origin + Vector2(-face * 92.0 * fall, -20.0 * fall)
	# Aplastamiento al aterrizar: se ensancha y se encoge alrededor de los pies.
	var sq := clampf(float(anim.get("squash", 0.0)), 0.0, 1.0)
	if sq > 0.0 and rot == 0.0:
		scl = Vector2(face * (1.0 + 0.12 * sq), 1.0 - 0.16 * sq)
	# Empuje al recibir un golpe: el cuerpo retrocede y vuelve.
	var recoil := clampf(float(anim.get("recoil", 0.0)), 0.0, 1.0)
	if recoil > 0.0 and rot == 0.0:
		origin.x -= face * recoil * 7.0

	ci.draw_set_transform(origin, rot, scl)

	if bool(f.tr):
		_aura(ci, data, t)

	var armor: Color = _tint(col.armor, flash)
	var pants: Color = _tint(col.armor.darkened(0.25), flash)
	var skin: Color = _tint(col.skin, flash)
	var cape: Color = _tint(col.cape, flash)

	# Capa (detrás del cuerpo)
	_cape(ci, j, cape, t, str(data.id), hair)

	# Brazo trasero
	_limb(ci, j.sh_b, j.el_b, j.ha_b, 9.0, armor.darkened(0.2))
	ci.draw_circle(j.ha_b, 5.0, skin)

	# Pierna trasera (raíz en la cadera, no en el torso: así el peso se ve en las piernas)
	_limb(ci, j.root, j.kn_b, j.ft_b, 12.0, pants.darkened(0.15))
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
	# Cinturón: une el torso con la cadera.
	ci.draw_line(j.hip - perp * 10.0, j.hip + perp * 10.0, INK, 4.0, true)

	# Pierna delantera
	_limb(ci, j.root, j.kn_f, j.ft_f, 12.0, pants)
	_boot(ci, j.ft_f, data)

	# Cabeza y pelo
	_head(ci, j, data, col, skin, flash, t, int(f.ci), _expression(f), hair)

	# Brazo delantero y arma
	_limb(ci, j.sh_f, j.el_f, j.ha_f, 9.0, armor)
	ci.draw_circle(j.ha_f, 5.5, skin)
	var fdir: Vector2 = (j.ha_f - j.el_f).normalized()
	_weapon(ci, data, j.ha_f, fdir, col, t, bool(f.tr))

	ci.draw_set_transform(Vector2.ZERO, 0.0, Vector2.ONE)
	return origin + _to_world(j.ha_f, face, rot)


## Expresión según lo que hace el luchador.
static func _expression(f: Dictionary) -> String:
	var st := int(f.st)
	if bool(f.ko) or st == C.ST_KNOCK:
		return "down"
	match st:
		C.ST_WIN:
			return "win"
		C.ST_LOSE:
			return "lose"
		C.ST_HIT, C.ST_BLOCKSTUN:
			return "pain"
		C.ST_BLOCK:
			return "focus"
		C.ST_MOVE:
			var mv := str(f.mv)
			if mv.begins_with("spell") or mv.begins_with("t_spell") or mv == "super" or mv == "ult" or mv == "transform":
				return "cast"
			return "focus"
	return "calm"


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


static func _cape(ci: CanvasItem, j: Dictionary, col: Color, t: float, cid: String, hair: float) -> void:
	var d: Vector2 = j.up
	var perp := Vector2(-d.y, d.x)
	# Ondulación natural + arrastre por inercia (`hair`): la capa queda atrás al moverse.
	var wave := sin(t * 4.2) * 5.0 + hair * 0.9
	var sh: Vector2 = j.sh_b
	var hip: Vector2 = j.hip
	if cid == "seren":
		# Capa larga de cristal, con pliegues
		var pts := PackedVector2Array([
			sh + perp * 6.0, sh - perp * 8.0,
			hip - perp * 12.0 + Vector2(-16.0, 14.0), hip + Vector2(-44.0 + wave, 56.0),
			hip + Vector2(-8.0 + hair * 0.4, 58.0 + wave * 0.5), hip + perp * 6.0,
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


static func _head(ci: CanvasItem, j: Dictionary, data: Dictionary, col: Dictionary, skin: Color, flash: float, t: float, idx: int, expr: String, hair: float) -> void:
	var c: Vector2 = j.head
	var hair_col: Color = _tint(col.hair, flash)
	var cid := str(data.id)
	if cid == "seren":
		# Pelo largo con cola: la punta se queda atrás por inercia y oscila sola.
		var back := PackedVector2Array([
			c + Vector2(-6, -14), c + Vector2(-22, -8),
			c + Vector2(-34 + hair * 0.8, 16 + sin(t * 3.0) * 3.0),
			c + Vector2(-22 + hair * 0.5, 24), c + Vector2(-10, 12), c + Vector2(-4, 10),
		])
		_outlined(ci, back, hair_col)
	# Cabeza
	ci.draw_circle(c, 17.0, INK)
	ci.draw_circle(c, 15.5, skin)
	if cid == "ardan":
		# Pelo en llamas: picos hacia atrás que se agitan con la inercia
		var star := _star(c, 16.0, 30.0, 13.0, 178.0, 372.0, 7)
		for i in star.size():
			star[i] += Vector2(-hair * 0.5 * (1.0 + 0.04 * float(i)), sin(t * 9.0 + float(i)) * 0.6)
		_outlined(ci, star, hair_col)
		fill(ci, PackedVector2Array([c + Vector2(-2, -12), c + Vector2(12, -8), c + Vector2(6, -4), c + Vector2(-6, -6)]), _tint(col.glow, flash))
	else:
		# Flequillo lateral
		var bangs := PackedVector2Array([
			c + Vector2(-16, -2), c + Vector2(-14, -16), c + Vector2(0, -20), c + Vector2(14, -12),
			c + Vector2(16, -2), c + Vector2(8, -6), c + Vector2(-2, -4), c + Vector2(-10, 2),
		])
		_outlined(ci, bangs, hair_col)
	_face(ci, c, col, flash, expr, t, idx)
	ci.draw_arc(c, 17.0, 0.0, TAU, 24, INK, 2.0, true)


## Ojos, cejas y boca según la expresión. Parpadeo periódico con desfase por luchador.
static func _face(ci: CanvasItem, c: Vector2, col: Dictionary, flash: float, expr: String, t: float, idx: int) -> void:
	var eye_c := c + Vector2(7, 1)
	var accent := _tint(col.accent, flash)
	var blinking := expr != "down" and expr != "win" and expr != "lose" and fmod(t + float(idx) * 1.37, 3.4) < 0.11
	if expr == "down":
		# Ojos en X: golpeado o fuera de combate
		for s in [-1.0, 1.0]:
			ci.draw_line(eye_c + Vector2(-3, -3 * s), eye_c + Vector2(3, 3 * s), INK, 1.8, true)
		ci.draw_line(eye_c + Vector2(-3, 3), eye_c + Vector2(3, -3), INK, 1.8, true)
	elif expr == "win":
		# Ojos cerrados y sonrientes (∧)
		ci.draw_arc(eye_c, 4.0, PI, TAU, 8, INK, 2.0, true)
	elif expr == "lose":
		ci.draw_line(eye_c + Vector2(-4, 1), eye_c + Vector2(4, 2), INK, 2.0, true)
	elif blinking:
		ci.draw_line(eye_c + Vector2(-4, 1), eye_c + Vector2(4, 1), INK, 2.0, true)
	else:
		var sy := 1.0
		var pupil := accent
		match expr:
			"pain":
				sy = 0.35
			"focus":
				sy = 0.6
			"cast":
				sy = 1.15
				pupil = Color(1, 1, 1).lerp(accent, 0.35)
		var eye := PackedVector2Array([
			eye_c + Vector2(-4, -3 * sy), eye_c + Vector2(4, -4 * sy), eye_c + Vector2(5, 3 * sy), eye_c + Vector2(-2, 5 * sy),
		])
		fill(ci, eye, INK)
		var iris := PackedVector2Array([
			eye_c + Vector2(-2, -2 * sy), eye_c + Vector2(3, -2 * sy), eye_c + Vector2(3, 3 * sy), eye_c + Vector2(-2, 3 * sy),
		])
		fill(ci, iris, pupil)
		ci.draw_circle(eye_c + Vector2(-1, -2 * sy), 1.1, Color.WHITE)
	# Cejas: su inclinación cambia con la emoción
	var b_in := Vector2(4, -8)
	var b_out := Vector2(11, -10)
	match expr:
		"focus":
			b_in.y = -6.0
			b_out.y = -12.0
		"pain", "lose":
			b_in.y = -11.0
			b_out.y = -9.0
		"cast":
			b_in.y = -11.0
			b_out.y = -14.0
	ci.draw_line(c + b_in, c + b_out, INK, 1.8, true)
	# Boca
	var m := c + Vector2(9, 8)
	match expr:
		"focus":
			ci.draw_line(m + Vector2(-3, 0), m + Vector2(3, -1), INK, 2.2, true)
		"pain":
			ci.draw_circle(m + Vector2(1, 1), 2.4, INK)
		"cast":
			ci.draw_circle(m + Vector2(1, 0), 2.8, INK)
			ci.draw_circle(m + Vector2(1, 0), 1.4, accent)
		"win":
			ci.draw_arc(m + Vector2(0, -2), 4.0, 0.2, PI - 0.2, 8, INK, 1.6, true)
		"lose":
			ci.draw_polyline(PackedVector2Array([m + Vector2(-3, 1), m + Vector2(-1, -1), m + Vector2(1, 1), m + Vector2(3, 0)]), INK, 1.4, true)
		"down":
			ci.draw_circle(m + Vector2(0, 1), 1.6, INK)
		_:
			ci.draw_line(m + Vector2(-2, 0), m + Vector2(3, 0), INK, 1.6, true)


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
