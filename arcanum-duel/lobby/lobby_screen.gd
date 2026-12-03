extends Control
## Lobby de partida en red: crear sala con código, unirse con código, partida rápida o
## LAN directa. Ambos eligen luchador y se marcan como listos; el anfitrión inicia.

var action := ""
var _join_code := ""
var _panel: VBoxContainer
var _status: Label
var _code_big: Label
var _opp_label: Label
var _my_label: Label
var _start_btn: Button
var _ready_btn: Button
var _code_edit: LineEdit
var _ip_edit: LineEdit
var _ready := false
var _my_pick := "ardan"
var _opp_pick := ""
var _opp_ready := false
var _paired := false
var _role := ""
var _busy := false


func setup(args: Dictionary) -> void:
	theme = UIKit.theme()
	action = str(args.get("action", "host_relay"))
	_join_code = str(args.get("code", ""))
	_connect_signals()

	var bg := ColorRect.new()
	bg.color = Color(0.05, 0.03, 0.10)
	bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(bg)
	var title := Label.new()
	title.text = "Partida en red"
	title.add_theme_font_size_override("font_size", 40)
	title.add_theme_color_override("font_color", UIKit.GOLD)
	title.position = Vector2(60, 30)
	add_child(title)
	_status = Label.new()
	_status.position = Vector2(64, 96)
	_status.add_theme_font_size_override("font_size", 22)
	add_child(_status)
	_panel = VBoxContainer.new()
	_panel.position = Vector2(64, 150)
	_panel.add_theme_constant_override("separation", 16)
	add_child(_panel)

	_code_big = Label.new()
	_code_big.add_theme_font_size_override("font_size", 64)
	_code_big.add_theme_color_override("font_color", Color(1, 0.9, 0.5))
	_code_big.visible = false
	add_child(_code_big)
	_code_big.position = Vector2(760, 140)

	_opp_label = Label.new()
	_opp_label.position = Vector2(760, 300)
	_opp_label.add_theme_font_size_override("font_size", 22)
	add_child(_opp_label)
	_my_label = Label.new()
	_my_label.position = Vector2(760, 340)
	_my_label.add_theme_font_size_override("font_size", 22)
	add_child(_my_label)

	var pick_row := HBoxContainer.new()
	pick_row.position = Vector2(760, 400)
	pick_row.add_theme_constant_override("separation", 12)
	add_child(pick_row)
	for cid in CharacterDB.ids():
		var d := CharacterDB.get_char(str(cid))
		var b := UIKit.button(str(d.name), _pick.bind(str(cid)), Vector2(220, 52))
		pick_row.add_child(b)

	_ready_btn = UIKit.button("Estoy listo", _toggle_ready, Vector2(260, 52))
	_ready_btn.position = Vector2(760, 480)
	add_child(_ready_btn)
	_start_btn = UIKit.button("Empezar combate", _host_start, Vector2(260, 52))
	_start_btn.position = Vector2(760, 548)
	add_child(_start_btn)
	add_child(UIKit.button("Volver", _leave, Vector2(200, 52)))
	get_child(get_child_count() - 1).position = Vector2(64, 640)

	_refresh_labels()
	_begin(action)


func _exit_tree() -> void:
	_disconnect_signals()


func _connect_signals() -> void:
	Net.paired.connect(_on_paired)
	Net.game_message.connect(_on_msg)
	Net.link_lost.connect(_on_lost)
	Net.relay_error.connect(_on_error)
	Net.status.connect(_on_status)


func _disconnect_signals() -> void:
	if Net.paired.is_connected(_on_paired):
		Net.paired.disconnect(_on_paired)
	if Net.game_message.is_connected(_on_msg):
		Net.game_message.disconnect(_on_msg)
	if Net.link_lost.is_connected(_on_lost):
		Net.link_lost.disconnect(_on_lost)
	if Net.relay_error.is_connected(_on_error):
		Net.relay_error.disconnect(_on_error)
	if Net.status.is_connected(_on_status):
		Net.status.disconnect(_on_status)


func _begin(act: String) -> void:
	_clear_panel()
	var err := ""
	match act:
		"host_relay":
			err = Net.host_with_relay()
		"quick":
			err = Net.quick_match()
		"join_relay":
			_show_join_relay()
			return
		"lan":
			_show_lan()
			return
		_:
			err = "Acción desconocida."
	if err != "":
		_fail(err)
	elif act == "join_relay" and _join_code != "":
		_do_join_relay(_join_code)


func _show_join_relay() -> void:
	_status.text = "Escribe el código de la sala que te ha pasado tu rival."
	_code_edit = LineEdit.new()
	_code_edit.placeholder_text = "Código, ej. ABC234"
	_code_edit.custom_minimum_size = Vector2(360, 52)
	_code_edit.text = _join_code
	_panel.add_child(_code_edit)
	_panel.add_child(UIKit.button("Conectar", _on_join_pressed, Vector2(360, 52)))


func _show_lan() -> void:
	_status.text = "Red local: crea la sala o escribe la IP:puerto del anfitrión."
	_panel.add_child(UIKit.button("Crear sala LAN (puerto %d)" % Net.DEFAULT_PORT, _on_host_lan, Vector2(360, 52)))
	_ip_edit = LineEdit.new()
	_ip_edit.placeholder_text = "192.168.1.20:7777"
	_ip_edit.custom_minimum_size = Vector2(360, 52)
	_panel.add_child(_ip_edit)
	_panel.add_child(UIKit.button("Conectar a la IP", _on_join_lan, Vector2(360, 52)))


func _clear_panel() -> void:
	for c in _panel.get_children():
		c.queue_free()


func _on_join_pressed() -> void:
	_do_join_relay(_code_edit.text)


func _do_join_relay(code: String) -> void:
	_clear_panel()
	var err := Net.join_with_relay(code)
	if err != "":
		_fail(err)


func _on_host_lan() -> void:
	_clear_panel()
	var err := Net.host_direct(Net.DEFAULT_PORT)
	if err != "":
		_fail(err)


func _on_join_lan() -> void:
	_clear_panel()
	var err := Net.join_direct(_ip_edit.text)
	if err != "":
		_fail(err)


func _fail(text: String) -> void:
	_status.text = text
	_status.add_theme_color_override("font_color", Color(1, 0.5, 0.45))
	_panel.add_child(UIKit.button("Volver al menú", _leave, Vector2(360, 52)))


func _on_status(text: String) -> void:
	_status.text = text
	if Net.room_code != "" and not _paired:
		_code_big.text = Net.room_code
		_code_big.visible = true


func _on_paired(role: String) -> void:
	_paired = true
	_role = role
	_clear_panel()
	_status.text = "Rival conectado. Elige luchador y marca «Estoy listo»."
	_code_big.visible = false
	_send_pick()
	_refresh_labels()


func _on_msg(msg: Dictionary, _reliable: bool) -> void:
	match str(msg.get("k", "")):
		"pick":
			_opp_pick = str(msg.get("c", ""))
		"ready":
			_opp_ready = bool(msg.get("r", false))
		"start":
			_go_battle(msg)
		_:
			pass
	_refresh_labels()


func _on_lost(reason: String) -> void:
	_status.text = "Conexión perdida: " + reason
	_clear_panel()
	_panel.add_child(UIKit.button("Volver al menú", _leave, Vector2(360, 52)))


func _on_error(text: String) -> void:
	_fail(text)


func _pick(cid: String) -> void:
	_my_pick = cid
	_ready = false
	_send_pick()
	_refresh_labels()


func _send_pick() -> void:
	Net.send({"k": "pick", "c": _my_pick}, true)
	Net.send({"k": "ready", "r": _ready}, true)


func _toggle_ready() -> void:
	if not _paired:
		return
	_ready = not _ready
	Net.send({"k": "ready", "r": _ready}, true)
	_refresh_labels()


func _host_start() -> void:
	if _role != "host" or not _paired or not _ready or not _opp_ready or _opp_pick == "" or _busy:
		return
	_busy = true
	var seed_value := int(Time.get_unix_time_from_system()) % 1000000
	var msg := {"k": "start", "seed": seed_value, "p1": _my_pick, "p2": _opp_pick, "stage": "plaza_real"}
	Net.send(msg, true)
	_go_battle(msg)


func _go_battle(msg: Dictionary) -> void:
	if _busy and _role != "host":
		return
	_busy = true
	var p1 := str(msg.get("p1", "ardan"))
	var p2 := str(msg.get("p2", "seren"))
	var r := "host" if _role == "host" else "guest"
	Game.goto("battle", {"mode": "online", "role": r, "p1": p1, "p2": p2, "stage": "plaza_real", "seed": int(msg.get("seed", 1))})


func _refresh_labels() -> void:
	var my_role := "Anfitrión" if _role == "host" else ("Invitado" if _role == "guest" else "")
	var p_name: String = CharacterDB.get_char(_my_pick).name
	_my_label.text = "Tú%s: %s · %s" % [("" if my_role == "" else " (" + my_role + ")"), p_name, "LISTO" if _ready else "sin listo"]
	if _opp_pick != "":
		_opp_label.text = "Rival: %s · %s" % [CharacterDB.get_char(_opp_pick).name, "LISTO" if _opp_ready else "esperando"]
	else:
		_opp_label.text = "Rival: esperando…" if _paired else ""
	_ready_btn.visible = _paired
	_start_btn.visible = _paired and _role == "host"
	_start_btn.disabled = not (_ready and _opp_ready and _opp_pick != "")


func _leave() -> void:
	Net.leave()
	Game.goto("menu")
