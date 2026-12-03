extends SceneTree
## Captura de pantallas reales (requiere pantalla o Xvfb):
##   xvfb-run -a godot --path . -s res://tests/screenshot_test.gd -- <carpeta_salida>
var _main: Node
var _frames := 0
var _out := "/tmp"
var _shots := 0


func _initialize() -> void:
	for a in OS.get_cmdline_user_args():
		_out = a
	var scene: PackedScene = load("res://scenes/main.tscn")
	_main = scene.instantiate()
	root.add_child(_main)


func _process(_d: float) -> bool:
	_frames += 1
	match _frames:
		30:
			_save("01_menu.png")
			_main.goto("charselect", {"mode": "ai"})
		60:
			_save("02_seleccion.png")
			_main.goto("battle", {"mode": "ai", "p1": "ardan", "p2": "seren", "ai_level": 3, "seed": 11})
		90:
			_save("03_intro.png")
		200:
			_save("04_combate.png")
		330:
			var cur: Control = _main.current
			var sim: MatchSim = cur.get("sim")
			# Fuerza un lanzamiento de Ardan para ver libro y hechizo
			sim.f(0).pw = 100.0
			sim.f(0).mp = 100.0
			sim.f(0).buf[InputBits.SPELL2] = 7
			_save("05_pre_hechizo.png")
		360:
			_save("06_hechizo.png")
		420:
			_save("07_fin.png")
			quit(0)
	return false


func _save(name: String) -> void:
	var img := root.get_texture().get_image()
	var path := _out.path_join(name)
	img.save_png(path)
	print("saved ", path, " ", img.get_width(), "x", img.get_height())
