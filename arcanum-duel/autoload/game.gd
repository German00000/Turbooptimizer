extends Node
## Estado global: ajustes, progreso guardado y mapa de teclado.
## Se registra como autoload "Game" (ver project.godot).

const SETTINGS_PATH := "user://settings.cfg"
const PROGRESS_PATH := "user://progress.json"

var settings := ConfigFile.new()
var progress: Dictionary = {}
var main_node: Node = null
var bits_by_action: Dictionary = {}


func _ready() -> void:
	process_mode = Node.PROCESS_MODE_ALWAYS
	bits_by_action = {
		"left": InputBits.LEFT, "right": InputBits.RIGHT, "down": InputBits.DOWN,
		"jump": InputBits.JUMP, "light": InputBits.LIGHT, "heavy": InputBits.HEAVY,
		"block": InputBits.BLOCK, "dash": InputBits.DASH, "grab": InputBits.GRAB,
		"spell1": InputBits.SPELL1, "spell2": InputBits.SPELL2, "spell3": InputBits.SPELL3,
		"super": InputBits.SUPER, "ult": InputBits.ULT, "trans": InputBits.TRANS,
	}
	_setup_actions()
	settings.load(SETTINGS_PATH)
	_load_progress()
	apply_fps_cap()


# ---------------------------------------------------------------- ajustes

func get_setting(key: String, default_value: Variant) -> Variant:
	return settings.get_value("game", key, default_value)


func set_setting(key: String, value: Variant) -> void:
	settings.set_value("game", key, value)
	settings.save(SETTINGS_PATH)


func apply_fps_cap() -> void:
	Engine.max_fps = int(get_setting("fps_cap", 60))


func low_quality() -> bool:
	return int(get_setting("quality", 1)) == 0


# ---------------------------------------------------------------- progreso

func _load_progress() -> void:
	progress = {"wins_ai": 0, "losses": 0, "arcade_best": 0, "story_clear": false, "pages": 0, "unlocked": []}
	if FileAccess.file_exists(PROGRESS_PATH):
		var f := FileAccess.open(PROGRESS_PATH, FileAccess.READ)
		if f:
			var parsed: Variant = JSON.parse_string(f.get_as_text())
			if parsed is Dictionary:
				for k in parsed.keys():
					progress[k] = parsed[k]


func save_progress() -> void:
	var f := FileAccess.open(PROGRESS_PATH, FileAccess.WRITE)
	if f:
		f.store_string(JSON.stringify(progress))


func register_result(player_won: bool, mode: String) -> void:
	if player_won:
		progress.wins_ai = int(progress.wins_ai) + 1
		progress.pages = int(progress.pages) + 1
		if int(progress.pages) >= 3 and not progress.unlocked.has("page_secret_1"):
			progress.unlocked.append("page_secret_1")
	else:
		progress.losses = int(progress.losses) + 1
	save_progress()


# ---------------------------------------------------------------- entrada de teclado

func _setup_actions() -> void:
	# Jugador 1: A D W S + J K L + E F + U I O + Y H T
	var p1 := {
		"left": [KEY_A], "right": [KEY_D], "jump": [KEY_W], "down": [KEY_S],
		"light": [KEY_J], "heavy": [KEY_K], "block": [KEY_L], "dash": [KEY_E], "grab": [KEY_F],
		"spell1": [KEY_U], "spell2": [KEY_I], "spell3": [KEY_O], "super": [KEY_Y], "ult": [KEY_H], "trans": [KEY_T],
	}
	# Jugador 2: flechas + teclado numérico
	var p2 := {
		"left": [KEY_LEFT], "right": [KEY_RIGHT], "jump": [KEY_UP], "down": [KEY_DOWN],
		"light": [KEY_KP_1], "heavy": [KEY_KP_2], "block": [KEY_KP_3], "dash": [KEY_KP_4], "grab": [KEY_KP_5],
		"spell1": [KEY_KP_7], "spell2": [KEY_KP_8], "spell3": [KEY_KP_9], "super": [KEY_KP_0],
		"ult": [KEY_KP_PERIOD], "trans": [KEY_KP_ADD],
	}
	for player in [[1, p1], [2, p2]]:
		var pre := "p%d_" % int(player[0])
		var table: Dictionary = player[1]
		for action in table.keys():
			var name := pre + str(action)
			if not InputMap.has_action(name):
				InputMap.add_action(name)
			for code in table[action]:
				var ev := InputEventKey.new()
				ev.physical_keycode = code
				InputMap.action_add_event(name, ev)
	if not InputMap.has_action("ui_pause"):
		InputMap.add_action("ui_pause")
	var esc := InputEventKey.new()
	esc.physical_keycode = KEY_ESCAPE
	InputMap.action_add_event("ui_pause", esc)


## Bits de teclado del jugador 1 (1) o 2 (2).
func keyboard_bits(player: int) -> int:
	var pre := "p%d_" % player
	var bits := 0
	for action in bits_by_action.keys():
		if Input.is_action_pressed(pre + str(action)):
			bits |= int(bits_by_action[action])
	return bits


# ---------------------------------------------------------------- navegación

func goto(screen: String, args: Dictionary = {}) -> void:
	if main_node != null:
		main_node.goto(screen, args)


func local_ip() -> String:
	for addr in IP.get_local_addresses():
		if addr.contains(":"):
			continue
		if addr.begins_with("127.") or addr.begins_with("169.254."):
			continue
		return addr
	return "127.0.0.1"
