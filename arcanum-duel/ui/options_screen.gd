extends Control
## Opciones: audio, rendimiento, controles táctiles, servidor relay y editor de botones.

var _editor: TouchControls = null
var _relay_host: LineEdit
var _relay_port: LineEdit


func setup(_args: Dictionary) -> void:
	theme = UIKit.theme()
	var bg := ColorRect.new()
	bg.color = Color(0.05, 0.03, 0.10)
	bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(bg)

	var title := Label.new()
	title.text = "Opciones"
	title.add_theme_font_size_override("font_size", 40)
	title.add_theme_color_override("font_color", UIKit.GOLD)
	title.position = Vector2(60, 28)
	add_child(title)

	var grid := GridContainer.new()
	grid.columns = 2
	grid.position = Vector2(60, 100)
	grid.add_theme_constant_override("h_separation", 24)
	grid.add_theme_constant_override("v_separation", 14)
	add_child(grid)

	var music := CheckBox.new()
	music.text = "Música"
	music.button_pressed = bool(Game.get_setting("music", true))
	music.toggled.connect(func(on: bool):
		Game.set_setting("music", on)
		Sfx.play_music(on))
	_row(grid, "Música de fondo", music)

	var vol := HSlider.new()
	vol.min_value = 0.0
	vol.max_value = 1.0
	vol.step = 0.05
	vol.value = float(Game.get_setting("sfx_volume", 0.8))
	vol.custom_minimum_size = Vector2(320, 30)
	vol.value_changed.connect(func(v: float): Game.set_setting("sfx_volume", v))
	_row(grid, "Volumen de efectos", vol)

	var fps := OptionButton.new()
	fps.add_item("30 FPS (ahorro de batería)")
	fps.add_item("60 FPS")
	fps.select(0 if int(Game.get_setting("fps_cap", 60)) == 30 else 1)
	fps.item_selected.connect(func(i: int):
		Game.set_setting("fps_cap", 30 if i == 0 else 60)
		Game.apply_fps_cap())
	_row(grid, "Límite de imágenes", fps)

	var quality := OptionButton.new()
	quality.add_item("Baja (gama baja)")
	quality.add_item("Alta")
	quality.select(int(Game.get_setting("quality", 1)))
	quality.item_selected.connect(func(i: int): Game.set_setting("quality", i))
	_row(grid, "Calidad de efectos", quality)

	var touch := CheckBox.new()
	touch.text = "Controles táctiles en combate"
	touch.button_pressed = bool(Game.get_setting("touch", OS.has_feature("android") or OS.has_feature("mobile")))
	touch.toggled.connect(func(on: bool): Game.set_setting("touch", on))
	_row(grid, "Pantalla táctil", touch)

	var edit := UIKit.button("Editar posición y tamaño de botones", _open_editor, Vector2(420, 48))
	_row(grid, "Distribución táctil", edit)

	_relay_host = LineEdit.new()
	_relay_host.placeholder_text = "ej. relay.midominio.com (vacío = sin relay)"
	_relay_host.text = str(Game.get_setting("relay_host", ""))
	_relay_host.custom_minimum_size = Vector2(420, 44)
	_relay_host.text_submitted.connect(func(t: String): Game.set_setting("relay_host", t.strip_edges()))
	_row(grid, "Servidor relay (salas por código)", _relay_host)

	_relay_port = LineEdit.new()
	_relay_port.text = str(Game.get_setting("relay_port", 7777))
	_relay_port.custom_minimum_size = Vector2(160, 44)
	_relay_port.text_submitted.connect(func(t: String): Game.set_setting("relay_port", int(t)))
	_row(grid, "Puerto relay", _relay_port)

	var help := Label.new()
	help.position = Vector2(60, 470)
	help.custom_minimum_size = Vector2(1160, 0)
	help.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	help.add_theme_font_size_override("font_size", 18)
	help.text = ("Teclado J1: A D W S · J ligero · K fuerte · L bloqueo · E dash · F agarre · U I O hechizos 1-3 · Y súper · H ultimate · T transformación.\n"
		+ "Teclado J2: flechas · KP1 ligero · KP2 fuerte · KP3 bloqueo · KP4 dash · KP5 agarre · KP7-9 hechizos · KP0 súper · KP. ultimate · KP+ transformación.\n"
		+ "Pausa: Esc. Para cambiar el servidor relay, escribe el host y pulsa Intro.")
	add_child(help)

	var back := UIKit.button("Volver", func(): Game.goto("menu"), Vector2(220, 52))
	back.position = Vector2(60, 640)
	add_child(back)


func _row(grid: GridContainer, text: String, control: Control) -> void:
	var l := Label.new()
	l.text = text
	l.add_theme_font_size_override("font_size", 20)
	grid.add_child(l)
	grid.add_child(control)


func _open_editor() -> void:
	if _editor != null:
		return
	_editor = TouchControls.new()
	_editor.set_anchors_preset(Control.PRESET_FULL_RECT)
	_editor.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(_editor)
	_editor.edit_closed.connect(_close_editor)
	_editor.start_editing()


func _close_editor() -> void:
	if _editor != null:
		_editor.queue_free()
		_editor = null
