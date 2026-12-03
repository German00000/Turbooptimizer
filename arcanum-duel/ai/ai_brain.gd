class_name AIBrain
extends RefCounted
## IA de combate. Produce entradas (InputBits) igual que un jugador humano.
## La dificultad controla tiempo de reacción, agresividad y probabilidad de bloqueo.

var level := 2                  # 1 (fácil) .. 5 (difícil)
var rng := RandomNumberGenerator.new()
var decide_t := 0
var hold_bits := 0
var hold_t := 0
var pulse := 0
var react_block := 0            # cuenta atrás hasta empezar a bloquear
var hold_block := 0             # ticks que se mantiene el bloqueo


func _init(difficulty: int = 2, seed_value: int = 1) -> void:
	level = clampi(difficulty, 1, 5)
	rng.seed = seed_value


func _block_chance() -> float:
	return [0.0, 0.25, 0.45, 0.65, 0.82, 0.95][level]


func _decide_interval() -> int:
	return [0, 40, 30, 22, 16, 12][level]


func think(me: Fighter, opp: Fighter) -> int:
	var out := 0
	var dist := absf(opp.x - me.x)
	var toward := 1 if opp.x > me.x else -1

	# Defensa: si el rival está atacando y está cerca, intentar bloquear.
	var threat := opp.st == C.ST_MOVE and opp.mf >= 1 and opp.mf <= 14 and dist < 170.0
	if threat and react_block == 0 and hold_block == 0 and rng.randf() < _block_chance():
		# Tiempo de reacción: cuanto más difícil, antes empieza a bloquear.
		react_block = rng.randi_range(4, 11) - level
	if react_block > 0:
		react_block -= 1
		if react_block == 0:
			hold_block = 10 + level
	if hold_block > 0:
		hold_block -= 1
		out |= InputBits.BLOCK
		return out

	decide_t -= 1
	if decide_t <= 0:
		decide_t = _decide_interval() + rng.randi_range(0, 8)
		hold_bits = 0
		hold_t = 0
		var roll := rng.randf()
		if dist > 260.0:
			hold_bits = InputBits.RIGHT if toward > 0 else InputBits.LEFT
			hold_t = 20
		elif dist > 150.0:
			if roll < 0.45:
				pulse = _pick_spell(me)
			else:
				hold_bits = InputBits.RIGHT if toward > 0 else InputBits.LEFT
				hold_t = 14
		else:
			if roll < 0.30 + 0.05 * level:
				pulse = InputBits.LIGHT
			elif roll < 0.45 + 0.05 * level:
				pulse = InputBits.HEAVY
			elif roll < 0.55 and me.pw >= C.ULT_COST and level >= 3:
				pulse = InputBits.ULT
			elif roll < 0.62 and me.pw >= C.SUPER_COST and level >= 2:
				pulse = InputBits.SUPER
			elif roll < 0.70 and level >= 4 and not me.transformed() and me.mp >= C.TRANS_MP_COST:
				pulse = InputBits.TRANS
			elif roll < 0.76 and level >= 3:
				pulse = InputBits.GRAB
			elif roll < 0.82:
				pulse = InputBits.JUMP
			elif roll < 0.88:
				hold_bits = InputBits.LEFT if toward > 0 else InputBits.RIGHT  # retroceder
				hold_t = 10
			else:
				pulse = _pick_spell(me)
	if hold_t > 0:
		hold_t -= 1
		out |= hold_bits
	if pulse != 0:
		out |= pulse
		pulse = 0
	return out


func _pick_spell(me: Fighter) -> int:
	var options: Array = []
	if me.mp >= 12.0:
		options.append(InputBits.SPELL1)
	if me.mp >= 20.0 and level >= 2:
		options.append(InputBits.SPELL2)
	if me.mp >= 26.0 and level >= 2:
		options.append(InputBits.SPELL3)
	if options.is_empty():
		return InputBits.DASH
	return int(options[rng.randi_range(0, options.size() - 1)])
