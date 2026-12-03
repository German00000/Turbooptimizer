class_name NetLink
extends RefCounted
## Envoltorio sobre ENetConnection. Canal 0: datos frecuentes sin garantía
## (inputs continuos, snapshots). Canal 1: mensajes fiables (botones, lobby, revancha).

signal connected
signal disconnected(reason: String)
signal packet(msg: Dictionary, reliable: bool)

const CH_UNRELIABLE := 0
const CH_RELIABLE := 1
const TIMEOUT_MS := 8000

var enet: ENetConnection = null
var peer: ENetPacketPeer = null
var is_up := false
var last_rx := 0


## Escucha conexiones entrantes (modo LAN / directo). Acepta un único rival.
func listen(port: int) -> int:
	close()
	enet = ENetConnection.new()
	var err := enet.create_host_bound("*", port, 1, 2)
	if err != OK:
		enet = null
	last_rx = Time.get_ticks_msec()
	return err


## Conecta como cliente a una dirección (IP, dominio o servidor relay).
func connect_to(address: String, port: int) -> int:
	close()
	enet = ENetConnection.new()
	var err := enet.create_host(1, 2)
	if err != OK:
		enet = null
		return err
	peer = enet.connect_to_host(address, port, 2)
	last_rx = Time.get_ticks_msec()
	return OK


func poll() -> void:
	if enet == null:
		return
	for _i in 64:
		var ev: Array = enet.service(0)
		if ev.is_empty():
			break
		var kind: int = int(ev[0])
		if kind == ENetConnection.EVENT_NONE:
			break
		if kind == ENetConnection.EVENT_ERROR:
			_drop("Error de red")
			break
		var p: ENetPacketPeer = ev[1]
		if kind == ENetConnection.EVENT_CONNECT:
			peer = p
			is_up = true
			last_rx = Time.get_ticks_msec()
			connected.emit()
		elif kind == ENetConnection.EVENT_DISCONNECT:
			_drop("El rival se ha desconectado")
			break
		elif kind == ENetConnection.EVENT_RECEIVE:
			last_rx = Time.get_ticks_msec()
			var channel: int = int(ev[2]) if ev.size() > 2 else CH_UNRELIABLE
			if p == null:
				continue
			while p.get_available_packet_count() > 0:
				var msg: Variant = bytes_to_var(p.get_packet())
				if msg is Dictionary:
					packet.emit(msg, channel == CH_RELIABLE)
	if is_up and Time.get_ticks_msec() - last_rx > TIMEOUT_MS:
		_drop("Tiempo de espera agotado")
	if enet != null:
		enet.flush()


func send(msg: Dictionary, reliable: bool) -> void:
	if peer == null or not is_up:
		return
	var flags := ENetPacketPeer.FLAG_RELIABLE if reliable else 0
	peer.send(CH_RELIABLE if reliable else CH_UNRELIABLE, var_to_bytes(msg), flags)


func rtt_ms() -> int:
	if peer == null:
		return 0
	return int(peer.get_statistic(ENetPacketPeer.PEER_ROUND_TRIP_TIME))


func _drop(reason: String) -> void:
	var was_up := is_up
	is_up = false
	peer = null
	if enet != null:
		enet.destroy()
		enet = null
	if was_up or reason != "":
		disconnected.emit(reason)


func close() -> void:
	if peer != null and is_up:
		peer.peer_disconnect()
	if enet != null:
		enet.flush()
		enet.destroy()
	enet = null
	peer = null
	is_up = false
