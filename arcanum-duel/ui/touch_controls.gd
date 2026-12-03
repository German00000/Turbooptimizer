class_name TouchControls
extends Control
## Controles táctiles multitoque: joystick virtual y botones. Se pueden mover y cambiar de
## tamaño en el modo de edición; la distribución se guarda en los ajustes.
##
## Coordenadas: el Control ocupa toda la pantalla base (1280x720), así que las posiciones
## de los toques coinciden con las de dibujo.

signal edit_closed

const STICK_ID := "stick"
const DEADZONE := 0.34

var _defs: Dictionary = {}          # id -> {label, bits, pos, r}
var _layout: Dictionary = {}        # id -> {x, y, s}
var _held: Dictionary = {}          # índice de toque -> id
var _pressed_ids: Dictionary = {}   # id -> true
var _stick_index := -1
var _stick_vec := Vector2.ZERO
var _spell_sel := 1
var editing := false
var _selected := ""
var _drag_index := -1
var _font: Font


func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	set_anchors_preset(Control.PRESET_FULL_RECT)
	_font = ThemeDB.fallback_font
	_defs = {
		STICK_ID: {"label": "", "bits": 0, "pos": Vector2(150, 520), "r": 92.0},
		"dash": {"label": "Dash", "bits": InputBits.DASH, "pos": Vector2(300, 642), "r": 40.0},
		"grab": {"label": "Agarre", "bits": InputBits.GRAB, "pos": Vector2(420, 600), "r": 40.0},
		"block": {"label": "Bloqueo", "bits": InputBits.BLOCK, "pos": Vector2(930, 642), "r": 44.0},
		"jump": {"label": "Salto", "bits": InputBits.JUMP, "pos": Vector2(1040, 490), "r": 44.0},
		"light": {"label": "Ataque", "bits": InputBits.LIGHT, "pos": Vector2(1110, 642), "r": 50.0},
		"heavy": {"label": "Fuerte", "bits": InputBits.HEAVY, "pos": Vector2(1225, 520), "r": 50.0},
		"magic": {"label": "Magia", "bits": 0, "pos": Vector2(760, 642), "r": 46.0},
		"chip1": {"label": "I", "bits": InputBits.SPELL1, "pos": Vector2(700, 556), "r": 22.0},
		"chip2": {"label": "II", "bits": InputBits.SPELL2, "pos": Vector2(748, 548), "r": 22.0},
		"chip3": {"label": "III", "bits": InputBits.SPELL3, "pos": Vector2(796, 556), "r": 22.0},
		"super": {"label": "Super", "bits": InputBits.SUPER, "pos": Vector2(1225, 330), "r": 42.0},
		"ult": {"label": "Ultimate", "bits": InputBits.ULT, "pos": Vector2(1110, 250), "r": 42.0},
		"trans": {"label": "Transf.", "bits": InputBits.TRANS, "pos": Vector2(950, 330), "r": 40.0},
	}
	_layout = Game.get_setting("touch_layout", {})


func set_spell_selection(n: int) -> void:
	_spell_sel = clampi(n, 1, 3)


func spell_selection() -> int:
	return _spell_sel


## Bits de todos los botones y del joystick en este instante.
func bits() -> int:
	var out := 0
	for id in _pressed_ids.keys():
		out |= _bits_of(str(id))
	if _stick_index >= 0:
		if _stick_vec.x < -DEADZONE:
			out |= InputBits.LEFT
		elif _stick_vec.x > DEADZONE:
			out |= InputBits.RIGHT
		if _stick_vec.y > 0.55:
			out |= InputBits.DOWN
		elif _stick_vec.y < -0.55:
			out |= InputBits.UP
	return out


func _bits_of(id: String) -> int:
	if id == "magic":
		return [InputBits.SPELL1, InputBits.SPELL2, InputBits.SPELL3][_spell_sel - 1]
	if not _defs.has(id):
		return 0
	return int(_defs[id].bits)


func _pos_of(id: String) -> Vector2:
	var d: Dictionary = _defs[id]
	if _layout.has(id):
		var l: Dictionary = _layout[id]
		return Vector2(float(l.x), float(l.y))
	return d.pos


func _scale_of(id: String) -> float:
	if _layout.has(id):
		return float((_layout[id] as Dictionary).get("s", 1.0))
	return 1.0


func _radius(id: String) -> float:
	return float(_defs[id].r) * _scale_of(id)


func _hit_test(p: Vector2) -> String:
	var best := ""
	var best_d := 1.0e9
	for id in _defs.keys():
		var ids := str(id)
		if ids == "chip1" or ids == "chip2" or ids == "chip3":
			if not _chips_visible():
				continue
		var c := _pos_of(ids)
		var r := _radius(ids)
		var dist := p.distance_to(c)
		if dist <= r * 1.1 and dist < best_d:
			best_d = dist
			best = ids
	return best


func _chips_visible() -> bool:
	return true  # los selectores de hechizo siempre visibles


# ---------------------------------------------------------------- entrada

func _input(event: InputEvent) -> void:
	if not visible:
		return
	if event is InputEventScreenTouch:
		var t := event as InputEventScreenTouch
		if t.pressed:
			_on_press(t.index, t.position)
		else:
			_on_release(t.index)
	elif event is InputEventScreenDrag:
		var d := event as InputEventScreenDrag
		_on_drag(d.index, d.position)


func _on_press(index: int, p: Vector2) -> void:
	if editing:
		_edit_press(index, p)
		return
	var id := _hit_test(p)
	if id == "" and p.x < 330.0 and p.y > 380.0:
		id = STICK_ID
	if id == "":
		return
	if id == STICK_ID:
		_stick_index = index
		_stick_vec = Vector2.ZERO
		_update_stick(p)
		return
	if id == "chip1" or id == "chip2" or id == "chip3":
		_spell_sel = int(id.substr(4))
		return
	_held[index] = id
	_pressed_ids[id] = true


func _on_release(index: int) -> void:
	if index == _stick_index:
		_stick_index = -1
		_stick_vec = Vector2.ZERO
	if _held.has(index):
		_pressed_ids.erase(_held[index])
		_held.erase(index)
	if index == _drag_index:
		_drag_index = -1


func _on_drag(index: int, p: Vector2) -> void:
	if index == _stick_index:
		_update_stick(p)
	elif editing and index == _drag_index and _selected != "":
		_layout[_selected] = {"x": clampf(p.x, 40.0, 1240.0), "y": clampf(p.y, 40.0, 680.0), "s": _scale_of(_selected)}
		queue_redraw()


func _update_stick(p: Vector2) -> void:
	var c := _pos_of(STICK_ID)
	var r := _radius(STICK_ID)
	var v := (p - c) / maxf(r, 1.0)
	_stick_vec = v.limit_length(1.0)


# ---------------------------------------------------------------- edición de la distribución

const PANEL_BTNS := {"minus": Rect2(420, 26, 90, 48), "plus": Rect2(520, 26, 90, 48),
	"reset": Rect2(620, 26, 130, 48), "done": Rect2(760, 26, 130, 48)}


func start_editing() -> void:
	editing = true
	_held.clear()
	_pressed_ids.clear()
	_stick_index = -1
	_stick_vec = Vector2.ZERO
	queue_redraw()


func stop_editing(save: bool) -> void:
	editing = false
	if save:
		Game.set_setting("touch_layout", _layout)
	edit_closed.emit()
	queue_redraw()


func _edit_press(index: int, p: Vector2) -> void:
	for k in PANEL_BTNS.keys():
		if (PANEL_BTNS[k] as Rect2).has_point(p):
			match str(k):
				"minus":
					if _selected != "":
						_set_scale(_selected, _scale_of(_selected) - 0.1)
				"plus":
					if _selected != "":
						_set_scale(_selected, _scale_of(_selected) + 0.1)
				"reset":
					if _selected != "":
						_layout.erase(_selected)
					else:
						_layout.clear()
				"done":
					stop_editing(true)
			queue_redraw()
			return
	var id := _hit_test(p)
	if id != "":
		_selected = id
		_drag_index = index
		if not _layout.has(id):
			_layout[id] = {"x": _pos_of(id).x, "y": _pos_of(id).y, "s": 1.0}
	else:
		_selected = ""
	queue_redraw()


func _set_scale(id: String, s: float) -> void:
	var pos := _pos_of(id)
	_layout[id] = {"x": pos.x, "y": pos.y, "s": clampf(s, 0.6, 1.8)}


# ---------------------------------------------------------------- dibujo

func _draw() -> void:
	if editing:
		_draw_editor()
		return
	for id in _defs.keys():
		var ids := str(id)
		if ids == "chip1" or ids == "chip2" or ids == "chip3":
			if _chips_visible():
				_draw_chip(ids)
			continue
		if ids == STICK_ID:
			_draw_stick()
			continue
		_draw_button(ids, _pressed_ids.has(ids))


func _draw_button(id: String, down: bool) -> void:
	var c := _pos_of(id)
	var r := _radius(id)
	var base := Color(0.95, 0.85, 0.5, 0.22) if not down else Color(1.0, 0.8, 0.3, 0.55)
	if id == "magic":
		base = Color(0.5, 0.8, 1.0, 0.22) if not down else Color(0.6, 0.9, 1.0, 0.55)
	draw_circle(c, r, base)
	draw_arc(c, r, 0.0, TAU, 32, Color(1, 1, 1, 0.45), 2.5, true)
	var label: String = str(_defs[id].label)
	if id == "magic":
		label = "Magia " + ["I", "II", "III"][_spell_sel - 1]
	if label != "" and _font != null:
		var fs := clampi(int(r * 0.36), 12, 26)
		draw_string(_font, c + Vector2(-r, fs * 0.36), label, HORIZONTAL_ALIGNMENT_CENTER, r * 2.0, fs, Color(1, 1, 1, 0.85))
	if _selected == id and editing:
		draw_arc(c, r + 6.0, 0.0, TAU, 32, Color(0.4, 1.0, 0.6), 3.0, true)


func _draw_chip(id: String) -> void:
	var n := int(id.substr(4))
	var c := _pos_of(id)
	var r := _radius(id)
	var on := n == _spell_sel
	draw_circle(c, r, Color(0.5, 0.8, 1.0, 0.55 if on else 0.2))
	draw_arc(c, r, 0.0, TAU, 24, Color(1, 1, 1, 0.5), 2.0, true)
	if _font != null:
		draw_string(_font, c + Vector2(-r, 6), str(_defs[id].label), HORIZONTAL_ALIGNMENT_CENTER, r * 2.0, 14, Color.WHITE)


func _draw_stick() -> void:
	var c := _pos_of(STICK_ID)
	var r := _radius(STICK_ID)
	draw_circle(c, r, Color(1, 1, 1, 0.12))
	draw_arc(c, r, 0.0, TAU, 40, Color(1, 1, 1, 0.4), 2.5, true)
	var knob := c + (_stick_vec * r * 0.6 if _stick_index >= 0 else Vector2.ZERO)
	draw_circle(knob, r * 0.42, Color(1, 0.85, 0.4, 0.45 if _stick_index >= 0 else 0.3))


func _draw_editor() -> void:
	draw_rect(Rect2(0, 0, 1280, 720), Color(0, 0, 0, 0.35))
	for id in _defs.keys():
		var ids := str(id)
		if ids.begins_with("chip"):
			_draw_chip(ids)
		elif ids == STICK_ID:
			_draw_stick()
		else:
			_draw_button(ids, false)
	draw_rect(Rect2(20, 20, 1240, 60), Color(0.05, 0.03, 0.1, 0.85))
	var labels := {"minus": "Tamaño −", "plus": "Tamaño +", "reset": "Restablecer", "done": "Guardar"}
	for k in PANEL_BTNS.keys():
		var r: Rect2 = PANEL_BTNS[k]
		draw_rect(r, Color(0.9, 0.7, 0.3, 0.7))
		if _font != null:
			draw_string(_font, r.position + Vector2(8, 32), str(labels[k]), HORIZONTAL_ALIGNMENT_CENTER, r.size.x - 16, 18, Color(0.1, 0.05, 0.1))
	if _font != null:
		var hint := "Toca un botón y arrástralo. Selecciona uno y usa Tamaño − / +." if _selected == "" else "Editando: " + str(_defs.get(_selected, {}).get("label", _selected))
		draw_string(_font, Vector2(40, 60), hint, HORIZONTAL_ALIGNMENT_LEFT, 360, 18, Color.WHITE)
