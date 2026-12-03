class_name MatchSim
extends RefCounted
## Simulación completa de una partida (rounds, físicas, golpes, combos, magia).
## Es la única fuente de verdad: en red solo el host la ejecuta y envía snapshots.

const ULT_CINE_TICKS := 42

var fighters: Array = []        # 2 x Fighter
var entities: Array = []        # MagicEntity
var phase := C.PH_INTRO
var phase_t := 0
var round_no := 1
var rounds_won: Array = [0, 0]
var timer := C.ROUND_TICKS
var shake := 0.0
var combo: Array = []           # por atacante: {hits, dmg, kinds, t}
var events: Array = []
var cine := {"who": -1, "t": 0}
var winner := -1                # ganador del match (-1 si aún no o empate)
var round_winner := -1
var tick := 0
var stage_id := ""
var rng := RandomNumberGenerator.new()


func _init(p0: String, p1: String, stage_key: String, seed_value: int) -> void:
	stage_id = stage_key
	rng.seed = seed_value
	fighters = [Fighter.new(), Fighter.new()]
	(fighters[0] as Fighter).setup(0, p0, -260.0)
	(fighters[1] as Fighter).setup(1, p1, 260.0)
	combo = [_new_combo(), _new_combo()]
	_reset_round_state()


func reset_match(new_seed: int) -> void:
	rng.seed = new_seed
	rounds_won = [0, 0]
	round_no = 1
	winner = -1
	tick = 0
	_reset_round_state()


func f(i: int) -> Fighter:
	return fighters[i] as Fighter


## Páginas desbloqueadas de un luchador (solo partidas locales: en red el host decide).
func set_unlocks(i: int, unlocked: Array) -> void:
	f(i).unlocks = unlocked.duplicate()


func emit(ev: Dictionary) -> void:
	events.append(ev)


func begin_cinematic(who: int, ticks: int) -> void:
	cine = {"who": who, "t": ticks}


# ---------------------------------------------------------------- bucle principal

## bits0 / bits1: entradas de cada luchador en este tick (máscaras de InputBits).
func step(bits0: int, bits1: int) -> void:
	tick += 1
	phase_t += 1
	shake = maxf(0.0, shake - 0.9)
	var inp := [bits0, bits1]
	if phase != C.PH_FIGHT:
		inp = [0, 0]

	if cine.who >= 0:
		cine.t -= 1
		if cine.t <= 0:
			cine.who = -1

	for i in 2:
		if cine.who >= 0 and cine.who != i:
			continue  # el rival está congelado durante el cinematográfico
		f(i).step(int(inp[i]), f(1 - i), self)

	_push_fighters()
	_clamp_walls()

	if phase == C.PH_FIGHT:
		_update_entities()
		_resolve_fighter_hits()
		_check_ko_in_fight()
	_tick_combos()
	_phase_logic()
	_prune_entities()


func snapshot() -> Dictionary:
	var fs: Array = []
	for i in 2:
		fs.append(f(i).snap())
	var es: Array = []
	for e in entities:
		es.append((e as MagicEntity).snap())
	var cb: Array = []
	for c in combo:
		cb.append({"hits": c.hits, "dmg": int(c.dmg), "kinds": c.kinds})
	var d := {
		"tk": tick, "ph": phase, "pt": phase_t, "rd": round_no,
		"rw": rounds_won.duplicate(), "tm": timer, "sh": shake,
		"f": fs, "e": es, "ev": events.duplicate(), "cb": cb,
		"cine": cine.who, "win": winner, "rwin": round_winner, "st": stage_id,
	}
	events.clear()
	return d


# ---------------------------------------------------------------- fases

func _reset_round_state() -> void:
	f(0).reset_round(-260.0)
	f(1).reset_round(260.0)
	entities.clear()
	timer = C.ROUND_TICKS
	cine = {"who": -1, "t": 0}
	combo = [_new_combo(), _new_combo()]
	phase = C.PH_INTRO
	phase_t = 0
	round_winner = -1
	shake = 0.0


func _phase_logic() -> void:
	match phase:
		C.PH_INTRO:
			if phase_t == 1:
				emit({"t": "round", "n": round_no})
			if phase_t >= C.INTRO_TICKS:
				_set_phase(C.PH_FIGHT)
				emit({"t": "fight"})
		C.PH_FIGHT:
			timer -= 1
			if timer <= 0:
				timer = 0
				_end_round_by_time()
		C.PH_KO:
			if phase_t >= C.KO_TICKS:
				_finish_round()
		C.PH_ROUND_END:
			if phase_t >= C.ROUND_END_TICKS:
				round_no += 1
				_reset_round_state()
		_:
			pass


func _set_phase(p: int) -> void:
	phase = p
	phase_t = 0


func _check_ko_in_fight() -> void:
	var a := f(0)
	var b := f(1)
	if a.hp <= 0.0 or b.hp <= 0.0:
		if a.hp <= 0.0 and b.hp <= 0.0:
			round_winner = -1
		elif a.hp <= 0.0:
			round_winner = 1
		else:
			round_winner = 0
		_begin_round_end(true)


func _end_round_by_time() -> void:
	if f(0).hp > f(1).hp:
		round_winner = 0
	elif f(1).hp > f(0).hp:
		round_winner = 1
	else:
		round_winner = -1
	_begin_round_end(false)


func _begin_round_end(by_ko: bool) -> void:
	_set_phase(C.PH_KO)
	shake = 18.0
	cine = {"who": -1, "t": 0}
	for i in 2:
		var fi := f(i)
		fi.mv = ""
		fi.mdef = {}
		fi.hit_landed = false
		fi.hitstop = 0
		if round_winner == i:
			fi.st = C.ST_WIN
			fi.vx = 0.0
		elif round_winner == -1:
			fi.st = C.ST_IDLE
		else:
			fi.st = C.ST_LOSE
			if by_ko and fi.hp <= 0.0:
				fi.st = C.ST_KNOCK
				fi.ko = true
				fi.knock_t = -1
				fi.vy = -11.0
	emit({"t": "ko", "x": 0.0, "y": C.FLOOR_Y - 180.0, "w": round_winner})


func _finish_round() -> void:
	if round_winner == -1:
		rounds_won[0] += 1
		rounds_won[1] += 1
	else:
		rounds_won[round_winner] += 1
	var r0: int = rounds_won[0]
	var r1: int = rounds_won[1]
	if maxi(r0, r1) >= C.ROUNDS_TO_WIN:
		winner = 0 if r0 > r1 else (1 if r1 > r0 else -1)
		_set_phase(C.PH_MATCH_END)
		emit({"t": "match_end", "w": winner})
	else:
		_set_phase(C.PH_ROUND_END)
		emit({"t": "round_end", "w": round_winner})


# ---------------------------------------------------------------- empuje y muros

func _push_fighters() -> void:
	var a := f(0)
	var b := f(1)
	if not (a.grounded() and b.grounded()):
		return
	var dx := b.x - a.x
	var need := C.PUSH_HALF * 2.0
	if absf(dx) < need:
		var dir := 1.0 if dx >= 0.0 else -1.0
		var over := (need - absf(dx)) * 0.5
		a.x = clampf(a.x - dir * over, -C.ARENA_X, C.ARENA_X)
		b.x = clampf(b.x + dir * over, -C.ARENA_X, C.ARENA_X)


func _clamp_walls() -> void:
	for e in entities:
		var m := e as MagicEntity
		if m.kind != "wall" or not m.alive:
			continue
		var wr := m.rect()
		for i in 2:
			var fi := f(i)
			var body := fi.hurt_rect()
			if body.intersects(wr) and fi.y >= C.FLOOR_Y - 0.01:
				if fi.x < m.pos.x:
					fi.x = wr.position.x - C.PUSH_HALF
				else:
					fi.x = wr.end.x + C.PUSH_HALF
				fi.x = clampf(fi.x, -C.ARENA_X, C.ARENA_X)


# ---------------------------------------------------------------- golpes de luchador

func _box_rect(fi: Fighter, r: Rect2) -> Rect2:
	if fi.face > 0:
		return Rect2(fi.x + r.position.x, fi.y + r.position.y, r.size.x, r.size.y)
	return Rect2(fi.x - r.position.x - r.size.x, fi.y + r.position.y, r.size.x, r.size.y)


func _resolve_fighter_hits() -> void:
	for a in 2:
		var att := f(a)
		if att.st != C.ST_MOVE:
			continue
		var boxes: Array = att.mdef.get("boxes", [])
		for bi in boxes.size():
			if att.st != C.ST_MOVE:
				break
			if att.hit_done.has(bi):
				continue
			var b: Dictionary = boxes[bi]
			var span: Array = b.f
			if att.mf < int(span[0]) or att.mf > int(span[1]):
				continue
			var de := f(1 - a)
			if de.ko or de.inv > 0:
				continue
			var wr := _box_rect(att, b.r)
			if not wr.intersects(de.hurt_rect()):
				continue
			var res := apply_hit(att, de, _info_from_box(b, att))
			if res != "miss":
				att.hit_done[bi] = true


func _info_from_box(b: Dictionary, att: Fighter) -> Dictionary:
	return {
		"dmg": float(b.get("dmg", 50.0)),
		"hs": int(b.get("hs", 12)),
		"bs": int(b.get("bs", 8)),
		"kb": b.get("kb", Vector2(3, 0)),
		"lift": float(b.get("lift", 0.0)),
		"hitstop": int(b.get("hitstop", 6)),
		"type": str(b.get("type", "phys")),
		"style": str(b.get("style", att.data.style)),
		"kd": bool(b.get("kd", false)),
		"grab": bool(b.get("grab", false)),
	}


func _info_from_entity(e: MagicEntity) -> Dictionary:
	return {
		"dmg": e.dmg, "hs": e.hs, "bs": e.bs, "kb": e.kb, "lift": e.lift,
		"hitstop": e.hitstop, "type": e.hit_type, "style": e.style,
		"kd": e.kd, "grab": false,
	}


## Aplica un golpe de `att` a `de`. Devuelve "hit", "block", "parry" o "miss".
func apply_hit(att: Fighter, de: Fighter, info: Dictionary) -> String:
	if de.inv > 0 or de.ko:
		return "miss"
	var typ: String = info.type
	var grab: bool = info.grab
	var mid := Vector2((att.x + de.x) * 0.5, (att.y + de.y) * 0.5 - 90.0)
	var away := signf(de.x - att.x)
	if away == 0.0:
		away = float(att.face)
	var kb: Vector2 = info.kb
	var hitstop: int = info.hitstop

	var blocking := de.st == C.ST_BLOCK and de.grounded() and not grab
	if blocking:
		if de.block_f <= C.PARRY_WINDOW:
			# Parada perfecta: el atacante queda aturdido y el defensor gana una contra.
			de.counter_t = C.COUNTER_TICKS
			de.pw = minf(C.MAX_POWER, de.pw + 8.0 * float(de.data.passive.get("block_pw", 1.0)))
			_set_stun(att, C.ST_HIT, 28, false)
			att.vx = -away * 4.0
			att.hitstop = 9
			de.hitstop = 5
			shake = 6.0
			emit({"t": "parry", "x": mid.x, "y": mid.y, "k": de.data.style, "ci": de.idx})
			return "parry"
		var chip := maxf(1.0, float(info.dmg) * (0.1 if typ == "magic" else 0.06))
		de.hp = maxf(0.0, de.hp - chip)
		de.pw = minf(C.MAX_POWER, de.pw + 3.0)
		_set_stun(de, C.ST_BLOCKSTUN, int(info.bs), true)
		de.vx = away * kb.x * 0.6
		de.hitstop = hitstop / 2
		att.hitstop = hitstop / 2
		att.hit_landed = true
		shake = maxf(shake, 3.0)
		emit({"t": "block", "x": mid.x, "y": mid.y, "k": info.style, "ty": typ, "ci": de.idx})
		return "block"

	# Golpe limpio
	var c: Dictionary = combo[att.idx]
	var prorate := maxf(0.5, 1.0 - 0.06 * float(c.hits))
	var mult := att.dmg_mult() * de.taken_mult() * prorate
	if int(c.kinds) == 3:
		mult *= 1.1
	var crit := (not grab) and rng.randf() < C.CRIT_CHANCE
	if crit:
		mult *= 1.5
	var countered := att.counter_t > 0
	if countered:
		mult *= 1.5
		att.counter_t = 0
	var dmg := float(info.dmg) * mult
	de.hp = maxf(0.0, de.hp - dmg)
	c.hits = int(c.hits) + 1
	c.dmg = float(c.dmg) + dmg
	c.t = C.COMBO_TIMEOUT
	c.kinds = int(c.kinds) | (C.KIND_MAGIC if typ == "magic" else C.KIND_PHYS)
	att.pw = minf(C.MAX_POWER, att.pw + dmg * 0.05)
	de.pw = minf(C.MAX_POWER, de.pw + dmg * 0.07)
	att.hit_landed = true

	if grab:
		de.mv = ""
		de.mdef = {}
		de.st = C.ST_KNOCK
		de.x = att.x + float(att.face) * 80.0
		de.vx = 0.0
		de.vy = -9.0
		de.knock_t = -1
		de.hitstop = hitstop
	elif bool(info.kd) or float(info.lift) > 0.0:
		_set_stun(de, C.ST_KNOCK, 0, false)
		de.vy = float(info.lift) if float(info.lift) > 0.0 else -8.0
		de.vx = away * kb.x
		de.knock_t = -1
	elif float(info.lift) < 0.0:
		_set_stun(de, C.ST_HIT, int(info.hs), false)
		de.vy = float(info.lift)
		de.vx = away * kb.x * 0.6
	else:
		_set_stun(de, C.ST_HIT, int(info.hs), false)
		de.vx = away * kb.x
	de.hitstop = hitstop
	att.hitstop = hitstop

	var strength := clampf(dmg / 120.0, 0.4, 2.2)
	shake = maxf(shake, minf(14.0, 3.0 + dmg * 0.05))
	emit({
		"t": "hit", "x": mid.x, "y": mid.y, "s": strength, "k": info.style,
		"ty": typ, "c": crit, "cb": countered, "d": int(dmg), "n": int(c.hits), "ci": de.idx,
	})
	return "hit"


func _set_stun(fi: Fighter, state: int, frames: int, is_block: bool) -> void:
	fi.st = state
	fi.stun = frames
	fi.stun_block = is_block
	fi.mv = ""
	fi.mdef = {}
	fi.mf = 0
	fi.hit_landed = false
	fi.hit_done = {}


# ---------------------------------------------------------------- magia

## Crea una entidad mágica a partir de la definición de un movimiento.
func spawn_entity(own: Fighter, opp: Fighter, sp: Dictionary) -> void:
	var e := MagicEntity.new()
	var at_opp := bool(sp.get("at_opp", false))
	e.kind = str(sp.get("kind", "orb"))
	e.owner = own.idx
	e.style = str(sp.get("style", own.data.style))
	e.hit_type = str(sp.get("type", "magic"))
	var base_x := opp.x if at_opp else own.x
	var mirror := 1.0 if at_opp else float(own.face)
	e.pos = Vector2(base_x + float(sp.get("x", 0.0)) * mirror, own.y + float(sp.get("y", 0.0)))
	e.vel = Vector2(float(sp.get("vx", 0.0)) * float(own.face), float(sp.get("vy", 0.0)))
	e.size = Vector2(float(sp.get("w", 40.0)), float(sp.get("h", 40.0)))
	e.dmg = float(sp.get("dmg", 40.0)) * own.dmg_mult()
	e.hs = int(sp.get("hs", 12))
	e.bs = int(sp.get("bs", 8))
	e.kb = sp.get("kb", Vector2(3, 0))
	e.lift = float(sp.get("lift", 0.0))
	e.hitstop = int(sp.get("hitstop", 4))
	e.kd = bool(sp.get("kd", false))
	e.life = int(sp.get("life", 90))
	e.once = bool(sp.get("once", true))
	e.interval = int(sp.get("interval", 20))
	e.tick_t = 0
	e.visual_only = bool(sp.get("visual", false))
	e.gravity = float(sp.get("g", 0.0))
	entities.append(e)
	emit({"t": "spawn", "x": e.pos.x, "y": e.pos.y, "k": e.style, "n": e.kind})


func _update_entities() -> void:
	for e in entities:
		var m := e as MagicEntity
		if not m.alive:
			continue
		m.age += 1
		m.life -= 1
		if m.life <= 0:
			m.alive = false
			continue
		var owner := f(m.owner)
		var opp := f(1 - m.owner)
		match m.kind:
			"orb":
				m.pos += m.vel
				if absf(m.pos.x) > C.ARENA_X + 160.0:
					m.alive = false
					continue
				if _absorbed_by_wall(m):
					m.alive = false
					emit({"t": "block", "x": m.pos.x, "y": m.pos.y, "k": m.style, "ty": "magic"})
					continue
				if _entity_hits(m, owner, opp):
					m.alive = false
			"shard":
				m.vel.y += C.GRAVITY * 0.9 if m.gravity == 0.0 else m.gravity
				m.pos += m.vel
				var floor_top := C.FLOOR_Y - m.size.y * 0.5
				if m.pos.y >= floor_top:
					m.pos.y = floor_top
					if m.vel.y > 0.0:
						m.vel = Vector2.ZERO
						emit({"t": "shard_land", "x": m.pos.x, "y": C.FLOOR_Y, "k": m.style})
				if not m.hit_done and not m.visual_only:
					if _entity_hits(m, owner, opp):
						m.hit_done = true
			"zone":
				if m.tick_t > 0:
					m.tick_t -= 1
				var overlap := m.rect().intersects(opp.hurt_rect())
				if overlap and not m.visual_only and (not m.once or not m.hit_done) and m.tick_t <= 0:
					if _entity_hits(m, owner, opp):
						m.hit_done = true
					m.tick_t = m.interval
			_:
				pass


func _absorbed_by_wall(m: MagicEntity) -> bool:
	for w in entities:
		var wall := w as MagicEntity
		if wall.kind == "wall" and wall.alive and wall.owner != m.owner and wall.rect().intersects(m.rect()):
			return true
	return false


func _entity_hits(m: MagicEntity, owner: Fighter, opp: Fighter) -> bool:
	if m.visual_only or opp.ko or opp.inv > 0:
		return false
	if not m.rect().intersects(opp.hurt_rect()):
		return false
	var res := apply_hit(owner, opp, _info_from_entity(m))
	return res != "miss"


func _prune_entities() -> void:
	var keep: Array = []
	for e in entities:
		if (e as MagicEntity).alive:
			keep.append(e)
	entities = keep


# ---------------------------------------------------------------- combos

func _new_combo() -> Dictionary:
	return {"hits": 0, "dmg": 0.0, "kinds": 0, "t": 0}


func _tick_combos() -> void:
	for c in combo:
		if int(c.hits) > 0:
			c.t = int(c.t) - 1
			if int(c.t) <= 0:
				c.hits = 0
				c.dmg = 0.0
				c.kinds = 0
				c.t = 0
