extends SceneTree
## Prueba de humo de interfaz: recorre todas las pantallas y simula combate con dibujo
## real. Cualquier error de ejecución aparece en la salida como SCRIPT ERROR.
##
##   godot --headless --path . -s res://tests/ui_smoke_test.gd

var _main: Node
var _step := 0
var _frames := 0
var _errors_expected := 0


func _initialize() -> void:
	var scene: PackedScene = load("res://scenes/main.tscn")
	_main = scene.instantiate()
	root.add_child(_main)


func _process(_delta: float) -> bool:
	_frames += 1
	if _frames < 5:
		return false
	match _step:
		0:
			_go("menu", {}, "menú")
		1:
			_go("charselect", {"mode": "ai"}, "selección IA")
		2:
			_go("battle", {"mode": "ai", "p1": "ardan", "p2": "seren", "ai_level": 3, "seed": 5}, "combate IA")
		3:
			_go("battle", {"mode": "local", "p1": "seren", "p2": "ardan", "seed": 9}, "combate local")
		4:
			_go("battle", {"mode": "training", "p1": "ardan", "p2": "seren", "seed": 3}, "entrenamiento")
		5:
			_go("charselect", {"mode": "story", "campaign": {"kind": "story", "step": 0, "opponents": [{"c": "seren", "lvl": 2, "line": "x"}]}}, "selección historia")
		6:
			_go("online", {"action": "lan"}, "lobby LAN")
		7:
			_go("options", {}, "opciones")
		8:
			_go("grimoire", {}, "libro mágico")
		9:
			print("== smoke test OK: todas las pantallas se han creado y dibujado ==")
			quit(0)
			return true
	_step += 1
	_frames = 0
	return false


func _go(screen: String, args: Dictionary, label: String) -> void:
	print("-> ", label)
	_main.goto(screen, args)
	if screen == "battle":
		var cur: Control = _main.current
		# Avanza la partida unos segundos de simulación real (física + dibujo).
		for i in 240:
			cur.call("_physics_process", 1.0 / 60.0)
			cur.call("_process", 1.0 / 60.0)
		print("   ticks: ", (cur.get("sim") as MatchSim).tick if cur.get("sim") != null else -1)
