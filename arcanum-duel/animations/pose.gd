class_name Pose
extends RefCounted
## Poses del esqueleto de los luchadores. Cada movimiento tiene tres fases: preparación
## (con anticipación: el cuerpo se carga hacia atrás antes de atacar), golpe (impulso
## hacia delante con el peso sobre la pierna delantera) y recuperación (vuelta a la
## postura con un pequeño rebote). Todas las poses se suavizan entre sí en el render,
## así que ningún cambio de estado corta la animación de golpe.
##
## Convención de ángulos: dir(a) = (sin a, cos a); 0 = abajo, PI/2 = adelante.
## Claves:
##   dy  desplazamiento vertical de la cadera (negativo = sube)
##   lean inclinación del torso (positivo = hacia delante)
##   hx  desplazamiento horizontal del torso sobre las piernas (transferencia de peso)
##   hd  cabeza: inclinación extra (positivo = mira hacia delante/abajo)
##   af/ef/ab/eb  ángulos de brazo delantero/trasero y codo
##   lf/sf/lb/sb  ángulos de muslo y pantorrilla delanteros/traseros

const STANCE := {"lean": 0.0, "dy": 0.0, "hx": 0.0, "hd": 0.0,
	"af": 0.2, "ef": 0.35, "ab": -0.2, "eb": 0.35,
	"lf": 0.05, "sf": 0.0, "lb": -0.05, "sb": 0.0}

const STATE_POSES := {
	"crouch": {"dy": 22.0, "lean": 0.12, "hx": 2.0, "af": 0.5, "ef": 0.8, "ab": 0.2, "eb": 0.9, "lf": 0.8, "sf": 0.0, "lb": 0.9, "sb": 0.0},
	"jump": {"dy": -10.0, "lean": 0.1, "hx": 0.0, "af": 1.2, "ef": 0.2, "ab": -0.9, "eb": 0.2, "lf": 1.2, "sf": -0.8, "lb": 0.4, "sb": -1.0},
	"block": {"lean": -0.08, "hx": -3.0, "af": 1.0, "ef": 1.9, "ab": 1.1, "eb": 1.8},
	"hit": {"lean": -0.35, "hx": -6.0, "hd": -0.35, "af": 2.2, "ef": 0.5, "ab": -2.0, "eb": 0.4, "lf": -0.2, "lb": 0.3},
	"blockstun": {"lean": -0.15, "hx": -4.0, "hd": -0.15, "af": 1.0, "ef": 1.9, "ab": 1.0, "eb": 1.8},
	"down": {"dy": 45.0, "lean": 0.0, "af": 0.2, "ef": 0.3, "ab": -0.2, "eb": 0.3, "lf": 0.2, "sf": 0.0, "lb": -0.2, "sb": 0.0},
	"getup": {"lean": 0.25, "dy": 12.0, "hx": 3.0, "af": -0.4, "ab": 0.6, "lf": 0.4, "lb": -0.2},
	"win": {"af": 2.9, "ab": -2.9, "lean": -0.05, "hd": 0.25, "ef": 0.1, "eb": 0.1},
	"lose": {"dy": 40.0, "lean": 0.5, "hx": 4.0, "hd": 0.6, "af": 0.7, "ab": 0.3, "lf": 1.3, "sf": -1.4, "lb": -0.8, "sb": 0.4},
}

## Claves de cada acción: [preparación, golpe]. `hx` lleva el peso a la pierna delantera
## durante el golpe y lo atrasa en la preparación.
const TAGS := {
	"slash1": [{"af": -2.3, "ef": 0.6, "lean": -0.1, "hx": -4.0, "hd": -0.1}, {"af": 1.45, "ef": 0.1, "lean": 0.3, "lf": 0.25, "lb": -0.3, "hx": 6.0, "hd": 0.15}],
	"slash2": [{"af": 1.9, "ef": -0.5, "lean": -0.2, "hx": -4.0}, {"af": -1.8, "ef": 0.2, "lean": 0.25, "lf": 0.3, "lb": -0.35, "hx": 5.0, "hd": 0.1}],
	"overhead": [{"af": 3.0, "ef": 0.2, "lean": -0.15, "hx": -5.0, "hd": -0.2}, {"af": 1.25, "ef": 0.15, "lean": 0.35, "lf": 0.4, "lb": -0.5, "hx": 8.0, "hd": 0.2}],
	"low": [{"dy": 22.0, "lean": 0.4, "af": 0.5, "hx": -2.0}, {"dy": 22.0, "af": 1.4, "lean": 0.7, "lf": 0.8, "lb": 0.9, "hx": 10.0}],
	"launch": [{"dy": 26.0, "af": 0.2, "lean": 0.2, "hx": -3.0}, {"af": 3.0, "dy": -8.0, "lean": -0.1, "lf": 0.3, "lb": -0.2, "hx": 2.0, "hd": -0.2}],
	"air_light": [{"af": -1.5, "lean": -0.2, "lf": 1.2, "sf": -0.6}, {"af": 1.8, "lean": 0.3, "lf": 0.9, "lb": -0.3, "hx": 3.0}],
	"spike": [{"af": 3.0, "lean": -0.3, "lf": 0.6, "hx": -4.0}, {"af": 0.0, "ef": 0.2, "lean": 0.5, "hx": 5.0, "hd": 0.3}],
	"thrust": [{"af": -0.8, "ef": 0.9, "lean": -0.1, "hx": -4.0}, {"af": 1.5, "ef": 0.0, "lean": 0.2, "hx": 6.0}],
	"rise": [{"af": -0.4, "lean": -0.2, "dy": 6.0, "hx": -3.0}, {"af": 2.9, "ef": 0.2, "ab": 2.7, "lean": -0.15, "dy": -6.0, "hd": -0.3}],
	"summon": [{"af": 2.2, "ab": 2.2, "lean": -0.1, "hx": -2.0}, {"af": 2.9, "ab": -2.9, "lean": 0.0, "hd": -0.2}],
	"big": [{"af": -2.2, "ab": -2.2, "lean": -0.25, "lf": 0.4, "lb": -0.5, "dy": 6.0, "hx": -5.0, "hd": -0.3},
		{"af": 1.6, "ab": 1.6, "lean": 0.45, "lf": 0.6, "lb": -0.6, "dy": 2.0, "hx": 7.0, "hd": 0.3}],
	"channel": [{"af": 2.2, "ab": -2.2, "dy": 4.0, "hd": -0.2}, {"af": 2.9, "ab": -2.9, "lean": -0.05, "hd": -0.25}],
	"grab": [{"af": 0.8, "ab": 0.8, "lean": -0.1, "hx": -3.0}, {"af": 1.5, "ab": 1.4, "lean": 0.45, "lf": 0.45, "lb": -0.4, "hx": 6.0}],
	"dash": [{}, {"lean": 0.55, "af": -0.9, "ab": -1.2, "lf": 0.9, "lb": -0.9, "sf": 0.2, "sb": -0.2, "hx": 5.0}],
	"dash_back": [{}, {"lean": -0.35, "af": 1.2, "ab": 1.0, "lf": 0.5, "lb": 0.2, "hx": -6.0, "hd": -0.3}],
	"guard": [{}, {}],
}

## Qué animación usa cada movimiento.
const MOVE_TAGS := {
	"light1": "slash1", "light2": "slash2", "heavy": "overhead",
	"crouch_light": "low", "crouch_heavy": "launch",
	"air_light": "air_light", "air_heavy": "spike",
	"grab": "grab", "spell1": "thrust", "spell2": "rise", "spell3": "summon",
	"t_spell2": "rise", "super": "big", "ult": "big", "transform": "channel",
	"mobility": "dash", "mobility_back": "dash_back",
}

## Velocidad con que cada pose se acerca a su objetivo (1/s). Un valor alto responde
## más rápido; uno bajo da más inercia al cuerpo.
const BLEND_RATE := 26.0
const BLEND_RATE_ATTACK := 40.0


static func merged(base: Dictionary, over: Dictionary) -> Dictionary:
	var out := base.duplicate()
	for k in over.keys():
		out[k] = over[k]
	return out


static func lerp_params(a: Dictionary, b: Dictionary, w: float) -> Dictionary:
	var out := {}
	var keys := {}
	for k in a.keys():
		keys[k] = true
	for k in b.keys():
		keys[k] = true
	for k in keys.keys():
		var va: float = float(a.get(k, STANCE.get(k, 0.0)))
		var vb: float = float(b.get(k, STANCE.get(k, 0.0)))
		out[k] = lerpf(va, vb, w)
	return out


# ---------------------------------------------------------------- curvas de movimiento

## Sale hacia atrás y luego acelera: la anticipación de un golpe.
static func ease_in_back(x: float) -> float:
	var c1 := 1.70158
	var c3 := c1 + 1.0
	var u := clampf(x, 0.0, 1.0)
	return c3 * u * u * u - c1 * u * u


## Frena con un pequeño rebote al final: la recuperación y el asentamiento.
static func ease_out_back(x: float) -> float:
	var c1 := 1.2
	var c3 := c1 + 1.0
	var u := clampf(x, 0.0, 1.0) - 1.0
	return 1.0 + c3 * u * u * u + c1 * u * u


static func ease_out_cubic(x: float) -> float:
	var u := 1.0 - clampf(x, 0.0, 1.0)
	return 1.0 - u * u * u


static func ease_in_cubic(x: float) -> float:
	var u := clampf(x, 0.0, 1.0)
	return u * u * u


# ---------------------------------------------------------------- parámetros

## Parámetros de postura de un luchador en un instante. `t` = tiempo en segundos.
static func params(f: Dictionary, md: Dictionary, t: float) -> Dictionary:
	var st := int(f.st)
	match st:
		C.ST_MOVE:
			return _move_params(f, md)
		C.ST_WALK:
			# Paso: el peso pasa de una pierna a la otra y el cuerpo sube y baja con cada zancada.
			var ph := t * 11.0
			var step := absf(sin(ph))
			return merged(STANCE, {
				"lf": 0.45 * sin(ph), "lb": -0.45 * sin(ph), "af": -0.35 * sin(ph) + 0.2, "ab": 0.35 * sin(ph) - 0.2,
				"lean": 0.08, "dy": -2.5 * step, "hx": 2.2 * sin(ph), "hd": -0.03,
			})
		C.ST_CROUCH:
			return merged(STANCE, STATE_POSES.crouch)
		C.ST_JUMP:
			return merged(STANCE, STATE_POSES.jump)
		C.ST_BLOCK:
			return merged(STANCE, STATE_POSES.block)
		C.ST_HIT:
			return merged(STANCE, STATE_POSES.hit)
		C.ST_BLOCKSTUN:
			return merged(STANCE, STATE_POSES.blockstun)
		C.ST_KNOCK:
			return merged(STANCE, STATE_POSES.down)
		C.ST_GETUP:
			return merged(STANCE, STATE_POSES.getup)
		C.ST_WIN:
			var bob := sin(t * 6.0) * 3.0
			return merged(STANCE, merged(STATE_POSES.win, {"dy": bob}))
		C.ST_LOSE:
			return merged(STANCE, STATE_POSES.lose)
		_:
			# Reposo: respiración, pequeño balanceo de peso y la cabeza que sigue al torso.
			var breath := sin(t * 2.6)
			return merged(STANCE, {
				"dy": breath * 1.2, "lean": breath * 0.025, "af": 0.2 + breath * 0.05,
				"hx": sin(t * 1.3) * 1.3, "hd": sin(t * 0.9) * 0.025,
			})


static func _move_params(f: Dictionary, md: Dictionary) -> Dictionary:
	var tag := str(MOVE_TAGS.get(str(f.mv), "guard"))
	if md.is_empty():
		return STANCE
	var keys: Array = TAGS.get(tag, [{}, {}])
	var wind := merged(STANCE, keys[0])
	var strike := merged(STANCE, keys[1])
	var dur := float(md.get("dur", 30))
	var mf := float(f.mf)
	var ws := _windup_end(md)
	var we := _strike_end(md, ws)
	if mf < ws:
		# Anticipación: el cuerpo se carga hacia atrás con un ligero retroceso.
		return lerp_params(STANCE, wind, ease_in_back(mf / maxf(1.0, ws)))
	if mf <= we:
		# Golpe: aceleración hacia el impacto (el peso cae hacia delante).
		var x := clampf((mf - ws) / maxf(1.0, we - ws), 0.0, 1.0)
		return lerp_params(wind, strike, ease_in_cubic(x))
	# Recuperación: vuelve a la postura con un pequeño asentamiento.
	return lerp_params(strike, STANCE, ease_out_back((mf - we) / maxf(1.0, dur - we)))


static func _windup_end(md: Dictionary) -> float:
	var first := 1.0e9
	for b in md.get("boxes", []):
		first = minf(first, float(b.f[0]))
	for s in md.get("spawns", []):
		first = minf(first, float(s.f))
	if first > 1.0e8:
		first = float(md.get("dur", 30)) * 0.35
	return maxf(1.0, first - 3.0)


static func _strike_end(md: Dictionary, ws: float) -> float:
	var last := ws + 4.0
	for b in md.get("boxes", []):
		last = maxf(last, float(b.f[1]))
	for s in md.get("spawns", []):
		last = maxf(last, float(s.f))
	return last + 1.0


## Datos del movimiento que el luchador está ejecutando (vacío si no ejecuta ninguno).
static func move_data(f: Dictionary) -> Dictionary:
	if str(f.mv) == "":
		return {}
	return CharacterDB.get_char(str(f.cid)).moves.get(str(f.mv), {})


## Actualiza la pose suavizada de un luchador. `anim` guarda el estado entre fotogramas:
## la pose actual se acerca a la objetivo en lugar de saltar, así las transiciones son suaves.
static func update_anim(anim: Dictionary, f: Dictionary, t: float, dt: float) -> void:
	var target := params(f, move_data(f), t)
	if not anim.has("pose"):
		anim.pose = target.duplicate()
		return
	var rate := BLEND_RATE_ATTACK if int(f.st) == C.ST_MOVE else BLEND_RATE
	var k := 1.0 - exp(-rate * maxf(dt, 0.0))
	anim.pose = lerp_params(anim.pose, target, k)


# ---------------------------------------------------------------- esqueleto

## Posiciones de las articulaciones (en coordenadas locales: pies en 0,0, arriba = -y).
## `root` es la cadera (origen de las piernas); `hip` es la base del torso, que puede
## desplazarse sobre las piernas para transferir el peso.
static func joints(p: Dictionary) -> Dictionary:
	var dy := float(p.dy)
	var root := Vector2(0.0, -72.0 + dy)
	var hip := root + Vector2(float(p.get("hx", 0.0)), 0.0)
	var lean := float(p.lean)
	var up := Vector2(sin(lean), -cos(lean))
	var neck := hip + up * 44.0
	var head_dir := Vector2(sin(lean + float(p.get("hd", 0.0))), -cos(lean + float(p.get("hd", 0.0))))
	var head := neck + head_dir * 22.0
	var sh := neck - up * 4.0 + Vector2(0.0, 2.0)
	var sh_f := sh + Vector2(0.0, 2.0)
	var el_f := sh_f + _dir(float(p.af)) * 26.0
	var ha_f := el_f + _dir(float(p.af) + float(p.ef)) * 24.0
	var sh_b := sh - Vector2(0.0, 1.0)
	var el_b := sh_b + _dir(float(p.ab)) * 26.0
	var ha_b := el_b + _dir(float(p.ab) + float(p.eb)) * 24.0
	var kn_f := root + _dir(float(p.lf)) * 36.0
	var ft_f := kn_f + _dir(float(p.lf) + float(p.sf)) * 36.0
	var kn_b := root + _dir(float(p.lb)) * 36.0
	var ft_b := kn_b + _dir(float(p.lb) + float(p.sb)) * 36.0
	return {
		"root": root, "hip": hip, "neck": neck, "head": head, "up": up,
		"sh_f": sh_f, "el_f": el_f, "ha_f": ha_f,
		"sh_b": sh_b, "el_b": el_b, "ha_b": ha_b,
		"kn_f": kn_f, "ft_f": ft_f, "kn_b": kn_b, "ft_b": ft_b,
	}


static func _dir(a: float) -> Vector2:
	return Vector2(sin(a), cos(a))
