extends SceneTree
## Prueba de red de extremo a extremo (invitado). Recibe el código por argumento --code=.
var Game: Node
var Net: Node
var _t := 0.0
var _started := false
var _got_ping := false
var _code := ""


func _process(delta: float) -> bool:
	_t += delta
	if not _started:
		_started = true
		for a in OS.get_cmdline_user_args():
			if a.begins_with("--code="):
				_code = a.trim_prefix("--code=")
		Game = root.get_node("/root/Game")
		Net = root.get_node("/root/Net")
		Game.set_setting("relay_host", "127.0.0.1")
		Game.set_setting("relay_port", 7790)
		Net.paired.connect(func(role: String) -> void: print("[GUEST] paired role=", role))
		Net.game_message.connect(_on_msg)
		var err: String = Net.join_with_relay(_code)
		if err != "":
			print("[GUEST] FAIL ", err)
			quit(1)
			return true
		return false
	if _got_ping:
		print("[GUEST] OK intercambio completado")
		quit(0)
		return true
	if _t > 25.0:
		print("[GUEST] FAIL timeout")
		quit(1)
		return true
	return false


func _on_msg(msg: Dictionary, _rel: bool) -> void:
	print("[GUEST] recibido ", msg)
	if str(msg.get("k", "")) == "ping":
		_got_ping = true
		Net.send({"k": "pong", "n": int(msg.get("n", 0))}, true)
