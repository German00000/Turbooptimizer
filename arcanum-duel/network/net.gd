extends Node
## Red de la partida. Autoload "Net".
##
## Modos:
##  - Sala con código (relay): ambos se conectan a un servidor relay (server/relay_server.gd)
##    que empareja al host y al invitado por código, o a dos jugadores en cola rápida.
##  - LAN / directo: el host escucha en un puerto; el invitado escribe IP:puerto.
##
## Tras emparejarse, el relay reenvía los paquetes tal cual, así que el juego usa
## el mismo protocolo en ambos modos.

signal status(text: String)
signal paired(role: String)              # "host" o "guest"
signal game_message(msg: Dictionary, reliable: bool)
signal link_lost(reason: String)
signal relay_error(text: String)

const DEFAULT_PORT := 7777
const PROTOCOL := 1

var link: NetLink = null
var role := ""           # "host" | "guest" | ""
var room_code := ""
var is_paired := false
var relay_mode := false
var _pending: Dictionary = {}
var _pending_relay := false


func _process(_delta: float) -> void:
	if link != null:
		link.poll()


func is_online() -> bool:
	return link != null and is_paired


func relay_address() -> Array:
	var host := str(Game.get_setting("relay_host", ""))
	var port := int(Game.get_setting("relay_port", DEFAULT_PORT))
	return [host, port]


func has_relay() -> bool:
	return str(Game.get_setting("relay_host", "")) != ""


# ---------------------------------------------------------------- salas con código

## Crea una sala en el relay. Recibe el código con el signal `status`.
func host_with_relay() -> String:
	leave()
	var addr := relay_address()
	if str(addr[0]) == "":
		return "Configura un servidor relay en Opciones."
	relay_mode = true
	role = "host"
	_pending = {"_r": "create"}
	_open_link(str(addr[0]), int(addr[1]))
	status.emit("Conectando con el servidor…")
	return ""


func join_with_relay(code: String) -> String:
	leave()
	var addr := relay_address()
	if str(addr[0]) == "":
		return "Configura un servidor relay en Opciones."
	relay_mode = true
	role = "guest"
	_pending = {"_r": "join", "code": code.strip_edges().to_upper().replace("-", "")}
	_open_link(str(addr[0]), int(addr[1]))
	status.emit("Buscando la sala…")
	return ""


func quick_match() -> String:
	leave()
	var addr := relay_address()
	if str(addr[0]) == "":
		return "Configura un servidor relay en Opciones."
	relay_mode = true
	role = "guest"       # el orden de llegada lo decide el relay (ver _on_relay)
	_pending = {"_r": "quick"}
	_open_link(str(addr[0]), int(addr[1]))
	status.emit("Buscando rival…")
	return ""


# ---------------------------------------------------------------- directo (LAN)

func host_direct(port: int) -> String:
	leave()
	relay_mode = false
	role = "host"
	var l := NetLink.new()
	_bind_link(l)
	var err := l.listen(port)
	if err != OK:
		link = null
		return "No se pudo abrir el puerto %d." % port
	room_code = "%s:%d" % [Game.local_ip(), port]
	status.emit("Esperando en %s" % room_code)
	return ""


func join_direct(address: String) -> String:
	leave()
	relay_mode = false
	role = "guest"
	var parts := address.strip_edges().split(":")
	var host_ip := parts[0]
	var port := DEFAULT_PORT
	if parts.size() > 1:
		port = int(parts[1])
	if host_ip == "":
		return "Escribe la dirección del anfitrión."
	var l := NetLink.new()
	_bind_link(l)
	var err := l.connect_to(host_ip, port)
	if err != OK:
		link = null
		return "No se pudo conectar."
	status.emit("Conectando con %s:%d…" % [host_ip, port])
	return ""


# ---------------------------------------------------------------- utilidades

func send(msg: Dictionary, reliable: bool) -> void:
	if link != null and is_paired:
		msg["v"] = PROTOCOL
		link.send(msg, reliable)


func leave() -> void:
	if link != null:
		link.close()
	link = null
	role = ""
	room_code = ""
	is_paired = false
	relay_mode = false
	_pending = {}


func rtt_ms() -> int:
	return link.rtt_ms() if link != null else 0


func _open_link(address: String, port: int) -> void:
	var l := NetLink.new()
	_bind_link(l)
	var err := l.connect_to(address, port)
	if err != OK:
		link = null
		relay_error.emit("No se pudo conectar con el servidor relay.")


func _bind_link(l: NetLink) -> void:
	link = l
	l.connected.connect(_on_connected)
	l.disconnected.connect(_on_disconnected)
	l.packet.connect(_on_packet)


func _on_connected() -> void:
	if relay_mode:
		if not _pending.is_empty():
			link.send(_pending, true)
		return
	# Conexión directa: ya están emparejados.
	is_paired = true
	paired.emit(role)


func _on_disconnected(reason: String) -> void:
	var was_paired := is_paired
	is_paired = false
	link = null
	role = ""
	room_code = ""
	if was_paired or reason != "":
		link_lost.emit(reason)


func _on_packet(msg: Dictionary, reliable: bool) -> void:
	if msg.has("_r"):
		_on_relay(msg)
		return
	game_message.emit(msg, reliable)


func _on_relay(msg: Dictionary) -> void:
	match str(msg._r):
		"created":
			room_code = str(msg.get("code", ""))
			status.emit("Sala %s creada. Comparte el código." % room_code)
		"queued":
			status.emit("En cola… esperando a otro jugador.")
		"paired":
			is_paired = true
			role = str(msg.get("role", role))
			status.emit("Rival encontrado.")
			paired.emit(role)
		"error":
			relay_error.emit(str(msg.get("msg", "Error del servidor")))
			leave()
		"partner_left":
			is_paired = false
			link_lost.emit("El rival ha salido de la sala")
		_:
			pass
