class_name Fighter
extends RefCounted
## Un luchador: física, estados, movimientos y recursos. No calcula daño entre
## luchadores (eso lo hace MatchSim), así que es fácil de probar y de sincronizar.

var idx := 0
var cid := ""
var data: Dictionary = {}

var x := 0.0
var y := C.FLOOR_Y
var vx := 0.0
var vy := 0.0
var face := 1

var hp := C.MAX_HP
var mp := C.START_MP
var pw := 0.0

var st := C.ST_IDLE
var mv := ""                 # id del movimiento en curso ("" = ninguno)
var mdef: Dictionary = {}
var mf := 0                  # fotograma actual del movimiento (1..dur)
var hit_done: Dictionary = {}
var hit_landed := false

var hitstop := 0
var stun := 0
var stun_block := false
var knock_t := -1
var inv := 0
var block_f := 0
var counter_t := 0
var tr_t := 0
var cooldown := 0
var jumps := 0
var ko := false

var buf: Dictionary = {}
var prev_bits := 0
var unlocks: Array = []


func setup(i: int, character_id: String, start_x: float) -> void:
	idx = i
	cid = character_id
	data = CharacterDB.get_char(character_id)
	reset_round(start_x)


func reset_round(start_x: float) -> void:
	x = start_x
	y = C.FLOOR_Y
	vx = 0.0
	vy = 0.0
	face = 1 if start_x < 0.0 else -1
	hp = C.MAX_HP
	mp = C.START_MP
	pw = 0.0
	st = C.ST_IDLE
	mv = ""
	mdef = {}
	mf = 0
	hit_done = {}
	hit_landed = false
	hitstop = 0
	stun = 0
	stun_block = false
	knock_t = -1
	inv = 0
	block_f = 0
	counter_t = 0
	tr_t = 0
	cooldown = 0
	jumps = 0
	ko = false
	buf = {}
	prev_bits = 0


# ---------------------------------------------------------------- consultas

func grounded() -> bool:
	return y >= C.FLOOR_Y - 0.01 and vy >= 0.0


func is_airborne() -> bool:
	return y < C.FLOOR_Y - 0.01 or vy < 0.0


func transformed() -> bool:
	return tr_t > 0


func speed_mult() -> float:
	return float(data.transform.speed) if transformed() else 1.0


func dmg_mult() -> float:
	return float(data.transform.damage) if transformed() else 1.0


func taken_mult() -> float:
	return float(data.passive.get("taken", 1.0))


func regen_mult() -> float:
	return float(data.passive.get("regen", 1.0))


func hover() -> bool:
	return transformed() and bool(data.transform.get("hover", false))


func max_jumps() -> int:
	return 2 if hover() else 1


func hurt_rect() -> Rect2:
	var r: Rect2 = C.HURT_STAND
	if st == C.ST_MOVE and mdef.has("hurt"):
		match str(mdef.hurt):
			"crouch": r = C.HURT_CROUCH
			"air": r = C.HURT_AIR
	elif st == C.ST_CROUCH:
		r = C.HURT_CROUCH
	elif is_airborne():
		r = C.HURT_AIR
	return Rect2(x + r.position.x, y + r.position.y, r.size.x, r.size.y)


func snap() -> Dictionary:
	return {
		"ci": idx, "cid": cid, "x": x, "y": y, "f": face, "st": st,
		"mv": mv, "mf": mf, "hp": hp, "mp": mp, "pw": pw,
		"inv": inv > 0, "tr": transformed(), "blk": st == C.ST_BLOCK,
		"cr": counter_t > 0, "ko": ko, "hs": hitstop, "sb": stun_block,
	}


# ---------------------------------------------------------------- paso de simulación

func step(bits: int, opp: Fighter, sim: MatchSim) -> void:
	_update_buffers(bits)
	if cooldown > 0:
		cooldown -= 1
	if counter_t > 0:
		counter_t -= 1
	if inv > 0:
		inv -= 1
	mp = minf(C.MAX_MP, mp + C.MP_REGEN * regen_mult())
	if tr_t > 0:
		tr_t -= 1
		if tr_t == 0:
			sim.emit({"t": "trans_end", "x": x, "y": y - 80.0, "k": data.style})

	if hitstop > 0:
		hitstop -= 1
		return
	if ko:
		_apply_physics(sim, opp)
		return

	match st:
		C.ST_MOVE:
			if _try_actions(bits, opp, sim):
				pass
			if st == C.ST_MOVE:
				_advance_move(sim, opp)
		C.ST_HIT, C.ST_BLOCKSTUN:
			stun -= 1
			vx *= 0.88
			if stun <= 0:
				st = C.ST_JUMP if is_airborne() else C.ST_IDLE
				stun_block = false
		C.ST_KNOCK:
			vx *= 0.94
			if grounded() and knock_t < 0 and not ko:
				knock_t = C.KNOCKDOWN_TICKS
				sim.emit({"t": "knockdown", "x": x, "y": y, "k": data.style})
			if knock_t >= 0 and not ko:
				knock_t -= 1
				if knock_t <= 0:
					st = C.ST_GETUP
					stun = 20
					inv = C.GETUP_INV
					knock_t = -1
		C.ST_GETUP:
			stun -= 1
			if stun <= 0:
				st = C.ST_IDLE
		C.ST_WIN, C.ST_LOSE:
			vx = 0.0
		_:
			_step_free(bits, opp, sim)

	_apply_physics(sim, opp)


func _update_buffers(bits: int) -> void:
	var edges := bits & ~prev_bits
	prev_bits = bits
	for k in buf.keys():
		buf[k] -= 1
		if buf[k] <= 0:
			buf.erase(k)
	for flag in InputBits.BUFFERED:
		if (edges & flag) != 0:
			buf[flag] = C.BUFFER_TICKS


func _has(bit: int) -> bool:
	return buf.has(bit)


func _consume(bit: int) -> bool:
	if buf.has(bit):
		buf.erase(bit)
		return true
	return false


func _step_free(bits: int, opp: Fighter, sim: MatchSim) -> void:
	var on_ground := grounded()
	if on_ground and st != C.ST_BLOCK:
		face = 1 if opp.x >= x else -1

	if _try_actions(bits, opp, sim):
		return

	var dir := 0
	if InputBits.has(bits, InputBits.LEFT):
		dir -= 1
	if InputBits.has(bits, InputBits.RIGHT):
		dir += 1

	if not on_ground:
		st = C.ST_JUMP
		vx = float(dir) * C.AIR_CONTROL * speed_mult() if dir != 0 else vx * 0.97
		if _has(InputBits.JUMP) and jumps < max_jumps():
			_consume(InputBits.JUMP)
			_jump(true)
		return

	if InputBits.has(bits, InputBits.BLOCK):
		st = C.ST_BLOCK
		block_f += 1
		vx = 0.0
		return
	block_f = 0

	if _consume(InputBits.JUMP):
		_jump(false)
		return
	if InputBits.has(bits, InputBits.DOWN):
		st = C.ST_CROUCH
		vx = 0.0
		return
	if dir != 0:
		st = C.ST_WALK
		vx = float(dir) * C.WALK_SPEED * speed_mult()
		return
	st = C.ST_IDLE
	vx = 0.0


func _jump(air: bool) -> void:
	vy = C.JUMP_VY * (0.88 if air else 1.0)
	jumps += 1
	st = C.ST_JUMP


## Decide si el botón bufferado inicia un movimiento. Devuelve true si empezó uno.
func _try_actions(bits: int, opp: Fighter, sim: MatchSim) -> bool:
	var cancel_ok := false
	if st == C.ST_MOVE:
		var chain: Dictionary = mdef.get("chain", {})
		if not chain.is_empty() and mf >= int(mdef.get("chain_from", 0)):
			for key in chain.keys():
				var bit: int = InputBits.NAME_TO_BIT[key]
				if _consume_if(bit):
					return _start_move(str(chain[key]), sim, opp)
		cancel_ok = hit_landed and mf >= int(mdef.get("cancel_from", 9999))
		if not cancel_ok:
			return false
	else:
		if not (st == C.ST_IDLE or st == C.ST_WALK or st == C.ST_CROUCH or st == C.ST_JUMP or st == C.ST_BLOCK):
			return false

	var on_ground := grounded()
	var down := InputBits.has(bits, InputBits.DOWN)

	if _has(InputBits.ULT) and on_ground and pw >= C.ULT_COST:
		_consume(InputBits.ULT)
		if _start_move("ult", sim, opp):
			return true
	if _has(InputBits.SUPER) and on_ground and pw >= C.SUPER_COST:
		_consume(InputBits.SUPER)
		if _start_move("super", sim, opp):
			return true
	if _has(InputBits.TRANS) and not transformed() and mp >= C.TRANS_MP_COST and on_ground:
		_consume(InputBits.TRANS)
		if _start_move("transform", sim, opp):
			return true
	if _has(InputBits.SPELL1) and _try_spell("spell1", sim, opp):
		return true
	if _has(InputBits.SPELL2) and _try_spell("spell2", sim, opp):
		return true
	if _has(InputBits.SPELL3) and _try_spell("spell3", sim, opp):
		return true
	if _has(InputBits.GRAB) and on_ground and cooldown == 0 and absf(opp.x - x) < 110.0:
		_consume(InputBits.GRAB)
		if _start_move("grab", sim, opp):
			return true
	if _has(InputBits.DASH) and cooldown == 0 and on_ground:
		_consume(InputBits.DASH)
		var dir := 0
		if InputBits.has(bits, InputBits.LEFT):
			dir = -1
		elif InputBits.has(bits, InputBits.RIGHT):
			dir = 1
		var mob := "mobility_back" if dir == -face and dir != 0 else "mobility"
		if _start_move(mob, sim, opp):
			return true
	if _has(InputBits.HEAVY):
		_consume(InputBits.HEAVY)
		var hid := "air_heavy" if not on_ground else ("crouch_heavy" if down else "heavy")
		if _start_move(hid, sim, opp):
			return true
	if _has(InputBits.LIGHT):
		_consume(InputBits.LIGHT)
		var lid := "air_light" if not on_ground else ("crouch_light" if down else "light1")
		if _start_move(lid, sim, opp):
			return true
	return false


func _consume_if(bit: int) -> bool:
	return _consume(bit)


func _try_spell(id: String, sim: MatchSim, opp: Fighter) -> bool:
	var bit := InputBits.SPELL1
	match id:
		"spell2": bit = InputBits.SPELL2
		"spell3": bit = InputBits.SPELL3
	_consume(bit)
	return _start_move(id, sim, opp)


## Inicia un movimiento si se puede pagar. Resuelve las sustituciones de transformación.
func _start_move(move_id: String, sim: MatchSim, opp: Fighter) -> bool:
	var real_id := move_id
	if transformed():
		var rep: Dictionary = data.transform.get("replace", {})
		if rep.has(move_id):
			real_id = str(rep[move_id])
	for key in data.get("unlock", {}).keys():
		if unlocks.has(key) and data.unlock[key].has(move_id):
			real_id = str(data.unlock[key][move_id])
	var md: Dictionary = data.moves.get(real_id, {})
	if md.is_empty():
		return false
	if mp < float(md.get("cost_mp", 0.0)) or pw < float(md.get("cost_pw", 0.0)):
		return false
	if md.get("ground", false) and not grounded():
		return false
	mp -= float(md.get("cost_mp", 0.0))
	pw -= float(md.get("cost_pw", 0.0))
	mv = real_id
	mdef = md
	mf = 0
	st = C.ST_MOVE
	hit_landed = false
	hit_done = {}
	if md.has("cooldown"):
		cooldown = int(md.cooldown)
	if md.has("sound"):
		sim.emit({"t": "sfx", "n": str(md.sound), "x": x, "y": y, "k": data.style})
	if int(md.get("cine", 0)) > 0:
		sim.begin_cinematic(idx, int(md.cine))
	if md.get("announce", false):
		sim.emit({"t": "announce", "n": str(md.get("name", "")), "x": x, "y": y - 200.0, "k": data.style, "ci": idx})
	return true


func _advance_move(sim: MatchSim, opp: Fighter) -> void:
	mf += 1
	# Invulnerabilidad durante la ventana indicada
	if mdef.has("inv"):
		var iv: Array = mdef.inv
		if mf >= int(iv[0]) and mf <= int(iv[1]):
			inv = 2
	_apply_vel_windows()
	for sp in mdef.get("spawns", []):
		if int(sp.f) == mf:
			sim.spawn_entity(self, opp, sp)
	if mf >= int(mdef.get("dur", 30)):
		_end_move(sim)


func _apply_vel_windows() -> void:
	var found := false
	for w in mdef.get("vel", []):
		if mf >= int(w[0]) and mf <= int(w[1]):
			vx = float(face) * float(w[2]) * speed_mult()
			if w.size() > 3:
				vy = float(w[3])
			found = true
	if not found and grounded():
		vx *= 0.7


func _end_move(sim: MatchSim) -> void:
	if mv == "transform":
		tr_t = int(data.transform.get("duration", C.TRANS_TICKS))
		sim.emit({"t": "trans", "x": x, "y": y - 90.0, "k": data.style, "ci": idx})
	var was_air := bool(mdef.get("air", false))
	mv = ""
	mdef = {}
	mf = 0
	hit_landed = false
	hit_done = {}
	if was_air and grounded():
		st = C.ST_IDLE
	else:
		st = C.ST_JUMP if is_airborne() else C.ST_IDLE


# ---------------------------------------------------------------- física

func _apply_physics(sim: MatchSim, _opp: Fighter) -> void:
	var was_air := is_airborne()
	if is_airborne():
		var g := C.GRAVITY * (0.42 if hover() and (st == C.ST_JUMP or st == C.ST_MOVE) else 1.0)
		vy = minf(vy + g, C.FALL_MAX)
		y += vy
	if y >= C.FLOOR_Y:
		y = C.FLOOR_Y
		if vy > 0.0:
			vy = 0.0
			if was_air:
				_on_land(sim)
	x = clampf(x + vx, -C.ARENA_X, C.ARENA_X)


func _on_land(sim: MatchSim) -> void:
	jumps = 0
	if st == C.ST_JUMP:
		st = C.ST_IDLE
	if st == C.ST_MOVE and bool(mdef.get("air", false)):
		_end_move(sim)
	if st == C.ST_HIT and stun <= 0:
		st = C.ST_IDLE
	sim.emit({"t": "land", "x": x, "y": y, "k": data.style})
