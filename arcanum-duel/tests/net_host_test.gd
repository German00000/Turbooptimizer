extends SceneTree
## Prueba de red de extremo a extremo (anfitrión). Ver tests/run_net_test.sh.
## Crea sala en el relay, imprime el código, espera al invitado y verifica un intercambio.
var Game: Node
var Net: Node
var _t := 0.0
var _started := false
var _code_sent := false
var _got_pong := false
var _paired := false


func _process(delta: float) -> bool:
	_t += delta
	if not _started:
		_started = true
		Game = root.get_node("/root/Game")
		Net = root.get_node("/root/Net")
		Game.set_setting("relay_host", "127.0.0.1")
		Game.set_setting("relay_port", 7790)
		Net.paired.connect(_on_paired)
		Net.game_message.connect(_on_msg)
		Net.link_lost.connect(func(r: String) -> void: print("[HOST] link_lost ", r))
		var err: String = Net.host_with_relay()
		if err != "":
			print("[HOST] FAIL ", err)
			quit(1)
			return true
		return false
	if not _code_sent and str(Net.room_code) != "":
		_code_sent = true
		print("[NET] CODE ", Net.room_code)
	if _got_pong:
		print("[HOST] OK intercambio completado")
		quit(0)
		return true
	if _t > 25.0:
		print("[HOST] FAIL timeout (paired=%s pong=%s)" % [_paired, _got_pong])
		quit(1)
		return true
	return false


func _on_paired(role: String) -> void:
	print("[HOST] paired role=", role)
	_paired = true
	Net.send({"k": "ping", "n": 1}, true)


func _on_msg(msg: Dictionary, _rel: bool) -> void:
	print("[HOST] recibido ", msg)
	if str(msg.get("k", "")) == "pong":
		_got_pong = true
