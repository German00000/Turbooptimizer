extends Control
## Pantalla de combate. Une la simulación, la vista, el HUD, los efectos, los controles y la red.
##
## Modos (args.mode):
##   "ai"       1 jugador contra la IA (args.ai_level)
##   "local"    2 jugadores en el mismo dispositivo (teclado)
##   "training" entrenamiento: el rival es un muñeco configurable
##   "story" / "arcade"  campañas encadenadas contra la IA (args.campaign)
##   "online"   partida en red: args.role = "host" (simula) o "guest" (recibe snapshots)

const DUMMY_MODES := ["quieto", "bloquea", "ia"]

var mode := "ai"
var sim: MatchSim = null
var state: Dictionary = {}
var view: BattleView
var hud: Hud
var fx: Fx
var touch: TouchControls
var ai: AIBrain = null
var local_index := 0
var names: Array = ["", ""]
var campaign: Dictionary = {}
var seed_value := 1
var p1_id := "ardan"
var p2_id := "seren"
var stage_id := "plaza_real"

var is_online := false
var is_host := false
var remote_held := 0
var remote_edges := 0
var rematch_local := false
var rematch_remote := false
var prev_local := 0
var paused := false
var result_shown := false
var link_error := ""
var dummy_mode := 0
var ping_t := 0.0
var _overlay: Control = null
var _pause_btn: Button = null
var _last_snap_tk := -1


func setup(args: Dictionary) -> void:
	mode = str(args.get("mode", "ai"))
	p1_id = str(args.get("p1", "ardan"))
	p2_id = str(args.get("p2", "seren"))
	stage_id = str(args.get("stage", "plaza_real"))
	seed_value = int(args.get("seed", int(Time.get_unix_time_from_system()) % 100000))
	campaign = args.get("campaign", {})
	is_online = mode == "online"
	is_host = str(args.get("role", "host")) == "host"
	local_index = 0 if (not is_online or is_host) else 1
	Sfx.play_music(bool(Game.get_setting("music", true)))
	DisplayServer.screen_set_keep_on(true)

	var st := StageDB.get_stage(stage_id)
	view = BattleView.new()
	add_child(view)
	view.setup(st, Game.low_quality())
	fx = Fx.new()
	view.add_child(fx)

	if is_online and not is_host:
		sim = null
	else:
		sim = MatchSim.new(p1_id, p2_id, stage_id, seed_value)
	if mode == "ai" or mode == "story" or mode == "arcade" or mode == "training":
		ai = AIBrain.new(int(args.get("ai_level", 2)), seed_value + 7)
	names = [CharacterDB.get_char(p1_id).name, CharacterDB.get_char(p2_id).name]

	hud = Hud.new()
	hud.set_anchors_preset(Control.PRESET_FULL_RECT)
	hud.local_index = local_index
	hud.online = is_online
	add_child(hud)
	hud.names = names

	if is_online:
		Net.game_message.connect(_on_net_message)
		Net.link_lost.connect(_on_link_lost)

	var touch_default: bool = OS.has_feature("android") or OS.has_feature("mobile")
	if bool(Game.get_setting("touch", touch_default)):
		touch = TouchControls.new()
		touch.set_anchors_preset(Control.PRESET_FULL_RECT)
		add_child(touch)

	_pause_btn = Button.new()
	_pause_btn.text = "Menú"
	_pause_btn.position = Vector2(1160, 10)
	_pause_btn.size = Vector2(104, 38)
	_pause_btn.pressed.connect(_toggle_pause)
	add_child(_pause_btn)

	if sim != null:
		if not is_online:
			sim.set_unlocks(0, Game.progress.get("unlocked", []))
		_apply(sim.snapshot())


func _exit_tree() -> void:
	DisplayServer.screen_set_keep_on(false)
	if is_online:
		if Net.game_message.is_connected(_on_net_message):
			Net.game_message.disconnect(_on_net_message)
		if Net.link_lost.is_connected(_on_link_lost):
			Net.link_lost.disconnect(_on_link_lost)


func _unhandled_input(event: InputEvent) -> void:
	if event.is_action_pressed("ui_pause") and not result_shown:
		_toggle_pause()


# ---------------------------------------------------------------- bucle

func _physics_process(_delta: float) -> void:
	if is_online and not is_host:
		if not paused:
			_guest_tick()
		return
	if sim == null or paused or result_shown or _overlay_blocking():
		return

	var local_bits := _local_bits()
	var other := 0
	match mode:
		"local":
			other = Game.keyboard_bits(2)
		"training":
			other = _dummy_bits()
		"online":
			other = remote_held | remote_edges
			remote_edges = 0
		_:
			other = ai.think(sim.f(1), sim.f(0)) if ai != null else 0
	if mode == "training":
		sim.f(0).mp = C.MAX_MP
		sim.f(0).pw = 0.0
	sim.step(local_bits, other)
	state = sim.snapshot()
	if is_online:
		Net.send({"k": "snap", "s": state}, false)
	_apply(state)


func _process(delta: float) -> void:
	if is_online:
		ping_t -= delta
		if ping_t <= 0.0:
			ping_t = 0.5
			hud.ping_ms = Net.rtt_ms() if Net.is_online() else -1


func _overlay_blocking() -> bool:
	return _overlay != null and _overlay.visible


func _local_bits() -> int:
	var b := Game.keyboard_bits(1)
	if touch != null and touch.visible:
		b |= touch.bits()
	return b


func _dummy_bits() -> int:
	match DUMMY_MODES[dummy_mode]:
		"bloquea":
			return InputBits.BLOCK
		"ia":
			return ai.think(sim.f(1), sim.f(0)) if ai != null else 0
		_:
			return 0


func _guest_tick() -> void:
	var held := _local_bits()
	var edges := held & ~prev_local
	prev_local = held
	if Net.is_online():
		Net.send({"k": "in", "b": held}, false)
		if edges != 0:
			Net.send({"k": "pr", "b": edges}, true)


# ---------------------------------------------------------------- red

func _on_net_message(msg: Dictionary, _reliable: bool) -> void:
	match str(msg.get("k", "")):
		"in":
			if is_host:
				remote_held = int(msg.b)
		"pr":
			if is_host:
				remote_edges |= int(msg.b)
		"snap":
			if not is_host:
				var s: Dictionary = msg.s
				if int(s.get("tk", 0)) > _last_snap_tk:
					_last_snap_tk = int(s.tk)
					state = s
					_apply(s)
		"rematch":
			rematch_remote = true
			if is_host:
				_try_online_rematch()
		"start":
			if not is_host:
				_restart_match(int(msg.get("seed", 1)))
		"menu":
			_on_link_lost("El rival ha vuelto al menú")
		_:
			pass


func _try_online_rematch() -> void:
	if rematch_local and rematch_remote:
		rematch_local = false
		rematch_remote = false
		var new_seed := int(Time.get_unix_time_from_system()) % 1000000
		Net.send({"k": "start", "seed": new_seed}, true)
		_restart_match(new_seed)


func _restart_match(new_seed: int) -> void:
	_close_overlay()
	result_shown = false
	_last_snap_tk = -1
	if sim == null:
		sim = MatchSim.new(p1_id, p2_id, stage_id, new_seed)
	else:
		sim.reset_match(new_seed)
	state = {}
	rematch_local = false
	rematch_remote = false


func _on_link_lost(reason: String) -> void:
	link_error = reason
	_show_overlay("Conexión perdida", reason, [["Volver al menú", "menu"]])


# ---------------------------------------------------------------- estado -> presentación

func _apply(s: Dictionary) -> void:
	state = s
	view.set_state(s)
	hud.set_state(s)
	for ev in s.get("ev", []):
		_handle_event(ev)
	if int(s.ph) == C.PH_MATCH_END and not result_shown:
		_on_match_over(int(s.win))


func _handle_event(ev: Dictionary) -> void:
	var p := Vector2(float(ev.get("x", 0.0)), float(ev.get("y", 0.0)))
	var style := str(ev.get("k", "fire"))
	var main_col := Color(1.0, 0.55, 0.2) if style == "fire" else Color(0.55, 0.92, 1.0)
	match str(ev.t):
		"hit":
			var strength := float(ev.get("s", 1.0))
			var crit := bool(ev.get("c", false))
			var phys := str(ev.get("ty", "phys")) == "phys"
			fx.burst(p, Color(1, 1, 1) if phys else main_col, int(10 + 10.0 * strength), 280.0 * strength, 0.32, 4.0)
			if not Game.low_quality():
				fx.ring(p, main_col, 14.0 * strength, 0.22)
			if crit:
				fx.float_text(p + Vector2(0, -30), "¡CRÍTICO! -%d" % int(ev.d), Color(1, 0.9, 0.3), 34, 0.9)
				view.screen_flash(0.3)
				Sfx.play("crit", 1.0, 2.0)
			else:
				fx.float_text(p + Vector2(0, -30), "-%d" % int(ev.d), Color(1, 1, 1), 26 + int(4 * strength), 0.8)
				Sfx.play("hit", randf_range(0.94, 1.06))
			if bool(ev.get("cb", false)):
				fx.float_text(p + Vector2(0, -64), "¡CONTRA!", Color(0.6, 1.0, 1.0), 30, 0.9)
				Sfx.play("counter")
			if int(ev.get("n", 0)) >= 3:
				fx.float_text(p + Vector2(0, -90), "%d GOLPES" % int(ev.n), Color(1.0, 0.85, 0.4), 22, 0.8)
			view.hit_flash(int(ev.get("ci", -1)), strength * 0.9)
		"block":
			fx.burst(p, Color(0.9, 0.95, 1.0), 8, 170.0, 0.2, 3.0)
			Sfx.play("block", randf_range(0.95, 1.05))
		"parry":
			fx.ring(p, Color(1, 0.9, 0.4), 30.0, 0.35)
			fx.burst(p, Color(1, 0.95, 0.6), 22, 360.0, 0.35, 4.0)
			fx.float_text(p + Vector2(0, -40), "¡PARADA!", Color(1, 0.95, 0.5), 36, 1.0)
			view.screen_flash(0.2)
			Sfx.play("parry")
		"spawn":
			fx.burst(p, main_col, 6, 120.0, 0.25, 3.0, 0.0)
		"sfx":
			Sfx.play(str(ev.n), randf_range(0.97, 1.03))
		"announce":
			fx.float_text(p, str(ev.n), Color(1, 0.9, 0.5), 34, 1.6)
			fx.ring(p, main_col, 60.0, 0.5)
		"trans":
			var aura: Color = CharacterDB.get_char(str(state.f[int(ev.get("ci", 0))].cid)).transform.aura
			fx.ring(p, aura, 50.0, 0.6)
			fx.burst(p, aura, 30, 320.0, 0.6, 5.0, -60.0)
			fx.float_text(p + Vector2(0, -60), "¡TRANSFORMACIÓN!", aura.lightened(0.4), 26, 1.2)
			Sfx.play("trans")
		"trans_end":
			fx.burst(p, Color(1, 1, 1, 0.8), 10, 120.0, 0.3, 3.0)
		"land":
			fx.burst(Vector2(p.x, C.FLOOR_Y), Color(0.7, 0.6, 0.5), 5, 90.0, 0.25, 3.0, 300.0)
			Sfx.play("land", 1.1, -8.0)
		"knockdown":
			fx.burst(Vector2(p.x, C.FLOOR_Y), Color(0.8, 0.7, 0.6), 16, 220.0, 0.45, 4.0, 300.0)
			Sfx.play("land", 0.8)
		"shard_land":
			fx.burst(p, Color(0.7, 0.95, 1.0), 8, 140.0, 0.3, 3.0, 200.0)
		"ko":
			fx.burst(Vector2(0, C.FLOOR_Y - 120.0), Color(1, 0.8, 0.4), 60, 520.0, 0.9, 6.0, 120.0)
			view.screen_flash(0.7)
			Sfx.play("ko")
		"round":
			Sfx.play("round")
		"fight":
			Sfx.play("fight")
		"round_end", "match_end":
			Sfx.play("ui", 0.8)
		_:
			pass


func _on_match_over(winner: int) -> void:
	result_shown = true
	var won := winner == local_index
	var rw: Array = state.rw
	var score := "%d - %d" % [int(rw[local_index]), int(rw[1 - local_index])]
	if winner == -1:
		_show_overlay("Empate", "Marcador " + score, [["Revancha", "restart"], ["Menú", "menu"]])
		return
	if mode == "story" or mode == "arcade":
		_campaign_result(won, score)
		return
	if mode == "ai":
		Game.register_result(won, mode)
	var title := "¡Victoria!" if won else "Derrota"
	if is_online:
		_show_overlay(title, "Marcador " + score, [["Revancha", "rematch"], ["Salir", "menu"]])
	elif mode == "training":
		_show_overlay(title, "Marcador " + score, [["Reiniciar", "restart"], ["Salir", "menu"]])
	else:
		_show_overlay(title, "Marcador " + score, [["Revancha", "restart"], ["Menú", "menu"]])


func _campaign_result(won: bool, score: String) -> void:
	var step := int(campaign.get("step", 0))
	if won:
		Game.register_result(true, mode)
		if mode == "arcade":
			Game.progress["arcade_best"] = maxi(int(Game.progress.arcade_best), step + 1)
			Game.save_progress()
			_show_overlay("¡Victoria!", "Marcador %s · Racha %d" % [score, step + 1], [["Siguiente rival", "next"], ["Menú", "menu"]])
			return
		var total := int((campaign.get("opponents", []) as Array).size())
		if step + 1 >= total:
			Game.progress["story_clear"] = true
			Game.save_progress()
			_show_overlay("¡Historia completada!", "Has vencido a todos los rivales del reino.", [["Menú", "menu"]])
		else:
			var next_line := str((campaign.opponents[step + 1] as Dictionary).get("line", ""))
			_show_overlay("¡Victoria!", "Marcador %s\n%s" % [score, next_line], [["Siguiente combate", "next"], ["Menú", "menu"]])
	else:
		Game.register_result(false, mode)
		if mode == "arcade":
			_show_overlay("Fin de la racha", "Llegaste a %d rivales seguidos." % step, [["Nueva racha", "arcade"], ["Menú", "menu"]])
		else:
			_show_overlay("Derrota", "Marcador " + score, [["Reintentar", "retry"], ["Menú", "menu"]])


# ---------------------------------------------------------------- menús superpuestos

func _toggle_pause() -> void:
	if is_online:
		return
	if _overlay != null and _overlay.visible and paused:
		_close_overlay()
		paused = false
		return
	paused = true
	var extra: Array = []
	if mode == "training":
		extra.append(["Muñeco: " + DUMMY_MODES[dummy_mode], "dummy"])
	extra.append(["Continuar", "resume"])
	extra.append(["Reiniciar", "restart"])
	extra.append(["Salir al menú", "menu"])
	_show_overlay("Pausa", "", extra)


func _show_overlay(title: String, sub: String, buttons: Array) -> void:
	_close_overlay()
	var root := Control.new()
	root.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.mouse_filter = Control.MOUSE_FILTER_STOP
	var dim := ColorRect.new()
	dim.color = Color(0, 0, 0, 0.62)
	dim.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.add_child(dim)
	var panel := PanelContainer.new()
	panel.position = Vector2(440, 170)
	panel.size = Vector2(400, 380)
	root.add_child(panel)
	var box := VBoxContainer.new()
	box.add_theme_constant_override("separation", 14)
	panel.add_child(box)
	var t := Label.new()
	t.text = title
	t.add_theme_font_size_override("font_size", 44)
	t.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	box.add_child(t)
	if sub != "":
		var s := Label.new()
		s.text = sub
		s.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		s.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
		box.add_child(s)
	for b in buttons:
		var btn := Button.new()
		btn.text = str(b[0])
		btn.custom_minimum_size = Vector2(0, 56)
		btn.pressed.connect(_on_overlay_action.bind(str(b[1])))
		box.add_child(btn)
	add_child(root)
	_overlay = root
	if _pause_btn != null:
		_pause_btn.visible = not is_online


func _close_overlay() -> void:
	if _overlay != null:
		_overlay.queue_free()
	_overlay = null


func _on_overlay_action(action: String) -> void:
	match action:
		"resume":
			_close_overlay()
			paused = false
		"dummy":
			dummy_mode = (dummy_mode + 1) % DUMMY_MODES.size()
			_show_overlay("Pausa", "", [["Muñeco: " + DUMMY_MODES[dummy_mode], "dummy"], ["Continuar", "resume"], ["Reiniciar", "restart"], ["Salir al menú", "menu"]])
		"restart":
			_close_overlay()
			paused = false
			_restart_local()
		"rematch":
			_request_rematch()
		"retry":
			Game.goto("battle", _battle_args_retry())
		"next":
			_next_campaign()
		"arcade":
			Game.goto("battle", {"mode": "arcade", "p1": p1_id, "p2": _random_char(), "stage": stage_id, "ai_level": 1, "campaign": {"kind": "arcade", "step": 0}})
		"menu":
			_leave()
		_:
			pass


func _request_rematch() -> void:
	rematch_local = true
	Net.send({"k": "rematch"}, true)
	_close_overlay()
	if rematch_local:
		_show_overlay("Revancha", "Esperando al rival…", [["Salir", "menu"]])
	_try_online_rematch()


func _restart_local() -> void:
	seed_value += 1
	if sim != null:
		sim.reset_match(seed_value)
	result_shown = false
	state = sim.snapshot()
	_apply(state)
	if ai != null:
		ai = AIBrain.new(ai.level, seed_value + 7)


func _battle_args_retry() -> Dictionary:
	var args := {"mode": mode, "p1": p1_id, "p2": p2_id, "stage": stage_id, "campaign": campaign}
	args["ai_level"] = ai.level if ai != null else 2
	args["seed"] = seed_value + 1
	return args


func _next_campaign() -> void:
	var step := int(campaign.get("step", 0)) + 1
	var args := {"mode": mode, "p1": p1_id, "stage": stage_id, "seed": seed_value + 13}
	if mode == "arcade":
		var lvl := clampi(1 + step / 2, 1, 5)
		args["p2"] = _random_char()
		args["ai_level"] = lvl
		args["campaign"] = {"kind": "arcade", "step": step}
	else:
		var opps: Array = campaign.get("opponents", [])
		var o: Dictionary = opps[step]
		args["p2"] = str(o.get("c", "seren"))
		args["ai_level"] = int(o.get("lvl", 2))
		args["campaign"] = {"kind": "story", "step": step, "opponents": opps}
	Game.goto("battle", args)


func _random_char() -> String:
	var ids := CharacterDB.ids()
	return str(ids[randi() % ids.size()])


func _leave() -> void:
	if is_online:
		Net.send({"k": "menu"}, true)
		Net.leave()
	Game.goto("menu")

