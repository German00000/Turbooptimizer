extends Control
## Selección de luchadores. Modos con dos pasos (jugador y rival) o con un paso (campañas).

const LEVEL_NAMES := ["Fácil", "Normal", "Difícil", "Experto", "Pesadilla"]

var mode := "ai"
var args: Dictionary = {}
var step := 0
var picks: Array = ["", ""]
var _cards: Dictionary = {}
var _title: Label
var _info: Label
var _level: OptionButton
var _start_btn: Button
var _row: HBoxContainer


class CardArt extends Control:
	var cid := ""
	var t := 0.0
	func _ready() -> void:
		custom_minimum_size = Vector2(260, 230)
		mouse_filter = Control.MOUSE_FILTER_IGNORE
	func _process(delta: float) -> void:
		t += delta
		queue_redraw()
	func _draw() -> void:
		if cid == "":
			return
		draw_rect(Rect2(Vector2.ZERO, size), Color(0.1, 0.05, 0.18, 0.9))
		var sc := 1.25
		draw_set_transform(Vector2(size.x * 0.5, size.y * 0.92), 0.0, Vector2(sc, sc))
		FighterArt.draw(self, UIKit.showcase_state(cid, 0.0, 1), t, 0.0)
		draw_set_transform(Vector2.ZERO, 0.0, Vector2.ONE)


func setup(a: Dictionary) -> void:
	theme = UIKit.theme()
	args = a
	mode = str(a.get("mode", "ai"))
	var root := VBoxContainer.new()
	root.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.offset_left = 40
	root.offset_right = -40
	root.offset_top = 24
	root.offset_bottom = -24
	root.add_theme_constant_override("separation", 14)
	add_child(root)
	_title = Label.new()
	_title.add_theme_font_size_override("font_size", 40)
	_title.add_theme_color_override("font_color", UIKit.GOLD)
	root.add_child(_title)
	_info = Label.new()
	_info.add_theme_font_size_override("font_size", 18)
	_info.modulate = Color(1, 1, 1, 0.75)
	root.add_child(_info)
	_row = HBoxContainer.new()
	_row.add_theme_constant_override("separation", 24)
	_row.alignment = BoxContainer.ALIGNMENT_CENTER
	root.add_child(_row)
	for cid in CharacterDB.ids():
		_row.add_child(_card(str(cid)))
	var bottom := HBoxContainer.new()
	bottom.add_theme_constant_override("separation", 16)
	root.add_child(bottom)
	bottom.add_child(UIKit.button("Volver", _back, Vector2(200, 52)))
	if mode == "ai":
		_level = OptionButton.new()
		for n in LEVEL_NAMES:
			_level.add_item("IA " + n)
		_level.select(1)
		_level.custom_minimum_size = Vector2(240, 52)
		bottom.add_child(_level)
	_start_btn = UIKit.button("Comenzar", _start, Vector2(260, 52))
	bottom.add_child(_start_btn)
	_refresh()


func _card(cid: String) -> Control:
	var d := CharacterDB.get_char(cid)
	var box := PanelContainer.new()
	box.custom_minimum_size = Vector2(380, 0)
	var v := VBoxContainer.new()
	v.add_theme_constant_override("separation", 4)
	box.add_child(v)
	var art := CardArt.new()
	art.cid = cid
	v.add_child(art)
	var name_l := Label.new()
	name_l.text = "%s — %s" % [d.name, d.title]
	name_l.add_theme_font_size_override("font_size", 22)
	name_l.add_theme_color_override("font_color", d.colors.accent)
	v.add_child(name_l)
	var detail := Label.new()
	detail.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	detail.add_theme_font_size_override("font_size", 15)
	var spell_names := []
	for k in ["spell1", "spell2", "spell3"]:
		spell_names.append(str(d.spells[k].name))
	detail.text = "Magia: %s\nHechizos: %s\nSúper: %s · Ultimate: %s\nPasiva: %s\nMovilidad: %s\nTransformación: %s\n\"%s\"" % [
		"Fuego" if d.style == "fire" else "Cristal", ", ".join(spell_names), d.super_name, d.ult_name,
		d.passive.name, d.mobility.name, d.transform.name, d.quote]
	v.add_child(detail)
	var btn := Button.new()
	btn.text = "Elegir"
	btn.custom_minimum_size = Vector2(0, 44)
	btn.pressed.connect(_pick.bind(cid))
	v.add_child(btn)
	_cards[cid] = {"box": box, "btn": btn}
	return box


func _current_step_count() -> int:
	return 1 if mode == "story" or mode == "arcade" else 2


func _pick(cid: String) -> void:
	picks[step] = cid
	if step + 1 < _current_step_count():
		step += 1
	_refresh()


func _refresh() -> void:
	var names := []
	for p in picks:
		names.append(CharacterDB.get_char(str(p)).name if str(p) != "" else "—")
	if mode == "story" or mode == "arcade":
		_title.text = "Elige a tu luchador" if mode == "story" else "Arcade · elige a tu luchador"
		_info.text = "Historia: tres rivales con reglas cada vez más difíciles." if mode == "story" else "Racha: cada victoria trae un rival más fuerte."
	elif mode == "training":
		_title.text = "Entrenamiento · elige a tu luchador"
		_info.text = "El muñeco de la derecha lo eliges tú (pausa para cambiar su comportamiento)."
	elif mode == "local":
		_title.text = "Jugador %d · elige luchador" % (step + 1)
		_info.text = "Jugador 1: teclado A D W S J K L · Jugador 2: flechas y teclado numérico"
	else:
		_title.text = "Tu luchador" if step == 0 else "Elige a tu rival"
		_info.text = "Tú: %s   ·   Rival: %s" % [names[0], names[1]]
	for cid in _cards.keys():
		var c: Dictionary = _cards[cid]
		var selected: bool = picks[step] == cid or (picks[0] == cid and step == 1)
		(c.btn as Button).text = "Elegido" if (picks[0] == cid and step == 0) else "Elegir"
		(c.box as PanelContainer).modulate = Color(1, 1, 1) if not selected else Color(1.0, 0.9, 0.6)
	_start_btn.visible = step + 1 >= _current_step_count() and picks[step] != ""


func _back() -> void:
	if step > 0:
		step -= 1
		_refresh()
	else:
		Game.goto("menu")


func _start() -> void:
	var p1: String = picks[0]
	if p1 == "":
		return
	var p2: String = picks[1] if picks[1] != "" else _other(p1)
	var start := {"p1": p1, "p2": p2, "stage": "plaza_real", "seed": int(Time.get_unix_time_from_system()) % 100000}
	match mode:
		"ai":
			start["mode"] = "ai"
			start["ai_level"] = _level.selected + 1 if _level != null else 2
		"local":
			start["mode"] = "local"
		"training":
			start["mode"] = "training"
		"story":
			var c: Dictionary = args.get("campaign", {})
			var opps: Array = c.get("opponents", [])
			var first: Dictionary = opps[0]
			start["mode"] = "story"
			start["p2"] = str(first.c)
			start["ai_level"] = int(first.lvl)
			start["campaign"] = {"kind": "story", "step": 0, "opponents": opps}
		"arcade":
			start["mode"] = "arcade"
			start["p2"] = _other(p1)
			start["ai_level"] = 1
			start["campaign"] = {"kind": "arcade", "step": 0}
	Game.goto("battle", start)


func _other(cid: String) -> String:
	for c in CharacterDB.ids():
		if str(c) != cid:
			return str(c)
	return cid
