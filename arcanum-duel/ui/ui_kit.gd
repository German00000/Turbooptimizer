class_name UIKit
extends RefCounted
## Tema visual y utilidades de interfaz compartidas por todas las pantallas.

const GOLD := Color(1.0, 0.82, 0.38)
const VIOLET := Color(0.20, 0.10, 0.34)
const VIOLET_HI := Color(0.36, 0.18, 0.56)
const EMBER := Color(0.95, 0.42, 0.18)

static var _theme: Theme = null


static func theme() -> Theme:
	if _theme != null:
		return _theme
	var t := Theme.new()
	t.default_font_size = 22
	t.set_color("font_color", "Label", Color(0.98, 0.95, 1.0))
	t.set_font_size("font_size", "Label", 22)
	t.set_stylebox("normal", "Button", _box(VIOLET, GOLD, 1))
	t.set_stylebox("hover", "Button", _box(VIOLET_HI, GOLD, 2))
	t.set_stylebox("pressed", "Button", _box(EMBER.darkened(0.2), GOLD, 2))
	t.set_stylebox("focus", "Button", _box(VIOLET_HI, GOLD, 2))
	t.set_stylebox("disabled", "Button", _box(Color(0.2, 0.2, 0.25), Color(0.4, 0.4, 0.45), 1))
	t.set_color("font_color", "Button", Color(1.0, 0.96, 0.9))
	t.set_color("font_hover_color", "Button", GOLD)
	t.set_color("font_pressed_color", "Button", Color.WHITE)
	t.set_font_size("font_size", "Button", 22)
	t.set_stylebox("panel", "PanelContainer", _box(Color(0.07, 0.04, 0.13, 0.94), GOLD.darkened(0.3), 2, 16))
	t.set_stylebox("normal", "LineEdit", _box(Color(0.1, 0.06, 0.18), GOLD.darkened(0.4), 1))
	t.set_color("font_color", "LineEdit", Color.WHITE)
	_theme = t
	return t


static func _box(bg: Color, border: Color, bw: int, radius: int = 12) -> StyleBoxFlat:
	var sb := StyleBoxFlat.new()
	sb.bg_color = bg
	sb.border_color = border
	sb.set_border_width_all(bw)
	sb.set_corner_radius_all(radius)
	sb.content_margin_left = 16
	sb.content_margin_right = 16
	sb.content_margin_top = 8
	sb.content_margin_bottom = 8
	return sb


static func button(text: String, on_press: Callable, min_size: Vector2 = Vector2(360, 56)) -> Button:
	var b := Button.new()
	b.text = text
	b.custom_minimum_size = min_size
	b.pressed.connect(on_press)
	return b


## Construye un luchador "de vitrina" (estado de reposo) para dibujar en menús.
static func showcase_state(cid: String, x: float, face: int) -> Dictionary:
	return {
		"ci": 0, "cid": cid, "x": x, "y": C.FLOOR_Y, "f": face, "st": C.ST_IDLE,
		"mv": "", "mf": 0, "hp": C.MAX_HP, "mp": C.MAX_MP, "pw": 0.0,
		"inv": false, "tr": false, "trt": 0, "blk": false, "cr": false, "ko": false, "hs": 0, "sb": false,
	}
