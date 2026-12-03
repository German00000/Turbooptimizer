extends SceneTree
## Tira de fotogramas de animación para revisar a ojo (requiere pantalla o Xvfb):
##   xvfb-run -a godot --path . -s res://tests/anim_strip_test.gd -- <carpeta_salida>
## Fija a Ardan (izq.) y Seren (der.) en distintos momentos de cada movimiento y guarda capturas.
const CASES := [
	["light1", [0.10, 0.35, 0.55, 0.80]],
	["heavy", [0.20, 0.50, 0.70]],
	["spell1", [0.25, 0.60, 0.85]],
	["ult", [0.30, 0.55, 0.80]],
]
var _view: BattleView
var _sim: MatchSim
var _queue: Array = []
var _pending := ""
var _out := "/tmp"
var _settle := 0


func _initialize() -> void:
	for a in OS.get_cmdline_user_args():
		_out = a
	_sim = MatchSim.new("ardan", "seren", "plaza_real", 7)
	_view = BattleView.new()
	root.add_child(_view)
	_view.setup(StageDB.get_stage("plaza_real"), false)
	for c in CASES:
		var md: Dictionary = CharacterDB.get_char("ardan").moves.get(str(c[0]), {})
		var dur := int(md.get("dur", 30))
		for fr in c[1]:
			_queue.append({"mv": c[0], "mf": int(dur * float(fr))})


func _process(_d: float) -> bool:
	if _pending != "":
		root.get_texture().get_image().save_png(_out.path_join(_pending + ".png"))
		print("saved ", _pending)
		_pending = ""
	if _queue.is_empty():
		quit(0)
		return true
	var c: Dictionary = _queue.pop_front()
	var f0 := _sim.f(0)
	f0.st = C.ST_MOVE
	f0.mv = c.mv
	f0.mf = c.mf
	f0.x = -200.0
	var f1 := _sim.f(1)
	f1.st = C.ST_IDLE
	f1.x = 200.0
	_view.anim[0] = {}
	_view.anim[1] = {}
	for k in 4:
		_view.set_state(_sim.snapshot())
		_view._process(1.0 / 60.0)
	_view.queue_redraw()
	_pending = "%s_%03d" % [c.mv, int(c.mf)]
	return false
