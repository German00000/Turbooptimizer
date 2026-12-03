extends SceneTree
## Servidor relay mínimo para salas con código y partida rápida.
##
## Ejecutar (sin ventana, en cualquier PC o VPS con Godot 4.4):
##   godot --headless --path . -s res://server/relay_server.gd -- --port=7777
##
## Protocolo (mensajes con clave "_r"):
##   cliente -> {"_r":"create"}                 servidor -> {"_r":"created","code":"ABC234"}
##   cliente -> {"_r":"join","code":"ABC234"}   servidor -> {"_r":"paired","role":"guest"} (y "host" al anfitrión)
##   cliente -> {"_r":"quick"}                  servidor -> {"_r":"queued"} o {"_r":"paired",...}
## Una vez emparejados, todo paquete se reenvía al rival sin tocarlo.

const DEFAULT_PORT := 7777
const CODE_CHARS := "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
const MAX_PEERS := 512

var enet: ENetConnection
var rooms: Dictionary = {}        # código -> peer anfitrión (sala esperando rival)
var code_of: Dictionary = {}      # peer -> código de su sala
var partner: Dictionary = {}      # peer -> rival emparejado
var quick_peer: ENetPacketPeer = null
var rng := RandomNumberGenerator.new()


func _initialize() -> void:
	rng.randomize()
	var port := DEFAULT_PORT
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with("--port="):
			port = int(arg.trim_prefix("--port="))
	enet = ENetConnection.new()
	var err := enet.create_host_bound("*", port, MAX_PEERS, 2)
	if err != OK:
		push_error("No se pudo abrir el puerto %d (error %d)" % [port, err])
		quit(1)
		return
	print("[relay] escuchando en el puerto ", port)


func _process(_delta: float) -> bool:
	for _i in 256:
		var ev: Array = enet.service(0)
		if ev.is_empty() or int(ev[0]) == ENetConnection.EVENT_NONE:
			break
		var kind: int = int(ev[0])
		var p: ENetPacketPeer = ev[1]
		if kind == ENetConnection.EVENT_DISCONNECT:
			_on_leave(p)
		elif kind == ENetConnection.EVENT_RECEIVE and p != null:
			var channel: int = int(ev[2]) if ev.size() > 2 else 0
			while p.get_available_packet_count() > 0:
				_on_packet(p, p.get_packet(), channel)
	enet.flush()
	return false


func _on_packet(p: ENetPacketPeer, bytes: PackedByteArray, channel: int) -> void:
	if partner.has(p):
		var other: ENetPacketPeer = partner[p]
		other.send(channel, bytes, ENetPacketPeer.FLAG_RELIABLE if channel == 1 else 0)
		return
	var msg: Variant = bytes_to_var(bytes)
	if not (msg is Dictionary) or not msg.has("_r"):
		return
	match str(msg._r):
		"create":
			var code := _new_code()
			rooms[code] = p
			code_of[p] = code
			_send(p, {"_r": "created", "code": code})
		"join":
			var code := str(msg.get("code", "")).to_upper()
			if rooms.has(code):
				var host: ENetPacketPeer = rooms[code]
				rooms.erase(code)
				code_of.erase(host)
				_pair(host, p)
			else:
				_send(p, {"_r": "error", "msg": "Sala no encontrada"})
		"quick":
			if quick_peer == null or quick_peer == p:
				quick_peer = p
				_send(p, {"_r": "queued"})
			else:
				var first := quick_peer
				quick_peer = null
				_pair(first, p)
		_:
			pass


func _pair(host: ENetPacketPeer, guest: ENetPacketPeer) -> void:
	partner[host] = guest
	partner[guest] = host
	_send(host, {"_r": "paired", "role": "host"})
	_send(guest, {"_r": "paired", "role": "guest"})
	print("[relay] sala emparejada")


func _on_leave(p: ENetPacketPeer) -> void:
	if code_of.has(p):
		rooms.erase(code_of[p])
		code_of.erase(p)
	if quick_peer == p:
		quick_peer = null
	if partner.has(p):
		var other: ENetPacketPeer = partner[p]
		partner.erase(other)
		partner.erase(p)
		_send(other, {"_r": "partner_left"})


func _send(p: ENetPacketPeer, msg: Dictionary) -> void:
	p.send(1, var_to_bytes(msg), ENetPacketPeer.FLAG_RELIABLE)


func _new_code() -> String:
	var code := ""
	while true:
		code = ""
		for i in 6:
			code += CODE_CHARS[rng.randi_range(0, CODE_CHARS.length() - 1)]
		if not rooms.has(code):
			break
	return code
