extends SceneTree
## Prueba headless: juega partidas IA contra IA con distintas semillas y comprueba
## que la simulación termina, no produce valores imposibles y es determinista.
##
##   godot --headless --path . -s res://tests/sim_test.gd

var failures := 0


func _initialize() -> void:
	_run()
	quit(1 if failures > 0 else 0)


func _check(cond: bool, msg: String) -> void:
	if cond:
		print("  OK   ", msg)
	else:
		failures += 1
		print("  FAIL ", msg)


func _run_match(seed_value: int, p0: String, p1: String, max_ticks: int) -> Dictionary:
	var sim := MatchSim.new(p0, p1, "plaza_real", seed_value)
	var ai0 := AIBrain.new(3, seed_value)
	var ai1 := AIBrain.new(3, seed_value + 99)
	var hits := 0
	var blocks := 0
	var parries := 0
	var spawns := 0
	var ticks := 0
	var max_hp_bad := false
	var ever_ult := false
	var ever_trans := false
	while ticks < max_ticks and sim.phase != C.PH_MATCH_END:
		var b0 := ai0.think(sim.f(0), sim.f(1))
		var b1 := ai1.think(sim.f(1), sim.f(0))
		sim.step(b0, b1)
		ticks += 1
		var snap := sim.snapshot()
		for ev in snap.ev:
			match str(ev.t):
				"hit": hits += 1
				"block": blocks += 1
				"parry": parries += 1
				"spawn": spawns += 1
		for fs in snap.f:
			if float(fs.hp) < 0.0 or float(fs.hp) > C.MAX_HP + 0.01:
				max_hp_bad = true
			if float(fs.mp) < 0.0 or float(fs.mp) > C.MAX_MP + 0.01:
				max_hp_bad = true
			if str(fs.mv) == "ult":
				ever_ult = true
			if bool(fs.tr):
				ever_trans = true
	return {
		"ticks": ticks, "hits": hits, "blocks": blocks, "parries": parries,
		"spawns": spawns, "finished": sim.phase == C.PH_MATCH_END,
		"winner": sim.winner, "rounds": sim.rounds_won.duplicate(),
		"bad_values": max_hp_bad, "ult": ever_ult, "trans": ever_trans,
		"hash": str(sim.snapshot().hash()),
	}


func _run() -> void:
	print("== Arcanum Duel: pruebas de simulación ==")
	var totals := {"hits": 0, "blocks": 0, "parries": 0, "spawns": 0, "finished": 0}
	for s in range(1, 7):
		var r := _run_match(s * 17, "ardan", "seren", 60 * 60 * 6)
		totals.hits += r.hits
		totals.blocks += r.blocks
		totals.parries += r.parries
		totals.spawns += r.spawns
		if r.finished:
			totals.finished += 1
		_check(not r.bad_values, "seed %d: vida y maná siempre dentro de rango" % (s * 17))
		print("       seed=%d ticks=%d hits=%d blocks=%d parries=%d magia=%d rondas=%s ganador=%d" % [
			s * 17, r.ticks, r.hits, r.blocks, r.parries, r.spawns, str(r.rounds), r.winner])

	_check(int(totals.hits) > 0, "hay golpes conectados entre IA (%d)" % totals.hits)
	_check(int(totals.spawns) > 0, "los hechizos crean entidades mágicas (%d)" % totals.spawns)
	_check(int(totals.finished) >= 4, "la mayoría de partidas terminan (%d/6)" % totals.finished)

	# Determinismo: la misma semilla produce exactamente el mismo estado final.
	var a := _run_match(4242, "seren", "ardan", 4000)
	var b := _run_match(4242, "seren", "ardan", 4000)
	_check(a.hash == b.hash and a.hits == b.hits, "la simulación es determinista con la misma semilla")

	# Personajes: cada uno debe tener todos los movimientos requeridos.
	var required := ["light1", "light2", "heavy", "crouch_light", "crouch_heavy", "air_light", "air_heavy",
		"grab", "spell1", "spell2", "spell3", "super", "ult", "transform", "t_spell2", "mobility", "mobility_back"]
	for cid in CharacterDB.ids():
		var d := CharacterDB.get_char(cid)
		var missing: Array = []
		for mid in required:
			if not d.moves.has(mid):
				missing.append(mid)
		_check(missing.is_empty(), "personaje %s tiene todos sus movimientos (faltan: %s)" % [cid, str(missing)])
		for mv_id in d.moves.keys():
			var md: Dictionary = d.moves[mv_id]
			for box in md.get("boxes", []):
				var span: Array = box.f
				_check(int(span[1]) <= int(md.dur), "%s/%s: hitbox dentro de la duración" % [cid, mv_id])
			for sp in md.get("spawns", []):
				_check(int(sp.f) <= int(md.dur), "%s/%s: spawn dentro de la duración" % [cid, mv_id])

	# Cambios de estado básicos: saltar desde el suelo debe despegar.
	var sim := MatchSim.new("ardan", "seren", "plaza_real", 1)
	sim.phase = C.PH_FIGHT
	sim.step(0, 0)
	sim.step(InputBits.JUMP, 0)
	sim.step(0, 0)
	_check(sim.f(0).is_airborne(), "el salto despega del suelo")
	for i in 120:
		sim.step(0, 0)
	_check(not sim.f(0).is_airborne(), "el luchador vuelve al suelo tras el salto")

	print("== Resultado: %s (%d fallos) ==" % ["OK" if failures == 0 else "FALLÓ", failures])
