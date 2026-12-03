extends Control
## Menú principal: modos de un jugador, multijugador y opciones. Fondo animado con el
## mismo escenario del combate y los dos luchadores en reposo.

const STORY := [
	{"c": "seren", "lvl": 2, "line": "Seren Moriel te espera en el puente de cristal: \"Demuestra que tu fuego merece la corona.\""},
	{"c": "ardan", "lvl": 3, "line": "Ardan Vesk alza su espada de brasa: \"Ningún prisma apaga mi llama.\""},
	{"c": "seren", "lvl": 4, "line": "La guardiana final: \"Vence a mi reflejo y el reino será tuyo.\""},
]

var _t := 0.0
var _menu: VBoxContainer
var _title: Label
var _low := false
var _bg: Control


func setup(_args: Dictionary) -> void:
	theme = UIKit.theme()
	_low = Game.low_quality()
	Sfx.play_music(bool(Game.get_setting("music", true)))
	mouse_filter = Control.MOUSE_FILTER_STOP
	var scrim := Control.new()
	scrim.set_anchors_preset(Control.PRESET_FULL_RECT)
	scrim.mouse_filter = Control.MOUSE_FILTER_IGNORE
	scrim.draw.connect(_draw_bg.bind(scrim))
	add_child(scrim)
	_bg = scrim
	_title = Label.new()
	_title.text = "ARCANUM DUEL"
	_title.add_theme_font_size_override("font_size", 64)
	_title.add_theme_color_override("font_color", UIKit.GOLD)
	_title.position = Vector2(60, 40)
	add_child(_title)
	var sub := Label.new()
	sub.text = "Caballeros, magia y libros que cobran vida · contenido original"
	sub.position = Vector2(64, 118)
	sub.add_theme_font_size_override("font_size", 18)
	sub.modulate = Color(1, 1, 1, 0.7)
	add_child(sub)
	_menu = VBoxContainer.new()
	_menu.position = Vector2(64, 180)
	_menu.add_theme_constant_override("separation", 10)
	add_child(_menu)
	_show_root()


func _process(delta: float) -> void:
	_t += delta
	if _bg != null:
		_bg.queue_redraw()
	if _title != null:
		_title.modulate = Color(1, 1, 1).lerp(Color(1, 0.9, 0.6), 0.5 + 0.5 * sin(_t * 1.6))


func _draw_bg(ci: Control) -> void:
	var st := StageDB.get_stage("plaza_real")
	ci.draw_set_transform(Vector2(640, 360 - 230), 0.0, Vector2.ONE)
	StageArt.draw(ci, st, _t, _low)
	ci.draw_set_transform(Vector2.ZERO, 0.0, Vector2.ONE)
	ci.draw_set_transform(Vector2(640 - 260, 360 - 230 + 40), 0.0, Vector2(1.0, 1.0))
	FighterArt.draw(ci, UIKit.showcase_state("ardan", 0.0, 1), _t, 0.0)
	ci.draw_set_transform(Vector2(640 + 240, 360 - 230 + 40), 0.0, Vector2(1.0, 1.0))
	FighterArt.draw(ci, UIKit.showcase_state("seren", 0.0, -1), _t, 0.0)
	ci.draw_set_transform(Vector2.ZERO, 0.0, Vector2.ONE)


func _clear_menu() -> void:
	for c in _menu.get_children():
		c.queue_free()


func _show_root() -> void:
	_clear_menu()
	_add("Un jugador", _show_single)
	_add("Multijugador", _show_multi)
	_add("Libro mágico", func(): Game.goto("grimoire"))
	_add("Opciones", func(): Game.goto("options"))
	_add("Salir", func(): get_tree().quit())


func _show_single() -> void:
	_clear_menu()
	_add("Historia", func(): _start_story())
	_add("Arcade (racha de rivales)", func(): Game.goto("charselect", {"mode": "arcade"}))
	_add("Combate contra la IA", func(): Game.goto("charselect", {"mode": "ai"}))
	_add("Combate rápido", func(): Game.goto("battle", {"mode": "ai", "p1": _random(), "p2": _random(), "ai_level": 2, "stage": "plaza_real"}))
	_add("Entrenamiento", func(): Game.goto("charselect", {"mode": "training"}))
	_add("Volver", _show_root)


func _show_multi() -> void:
	_clear_menu()
	var relay := Net.has_relay()
	_add("Crear sala (código)", func(): Game.goto("online", {"action": "host_relay"}))
	_add("Unirse con código", func(): Game.goto("online", {"action": "join_relay"}))
	_add("Partida rápida", func(): Game.goto("online", {"action": "quick"}))
	_add("Sala LAN / IP directa", func(): Game.goto("online", {"action": "lan"}))
	_add("2 jugadores en este equipo", func(): Game.goto("charselect", {"mode": "local"}))
	if not relay:
		var hint := Label.new()
		hint.text = "Sin servidor relay configurado: las salas funcionan por LAN o IP (Opciones)."
		hint.add_theme_font_size_override("font_size", 16)
		hint.modulate = Color(1, 1, 1, 0.7)
		_menu.add_child(hint)
	_add("Volver", _show_root)


func _start_story() -> void:
	var opponents: Array = []
	for o in STORY:
		opponents.append(o)
	Game.goto("charselect", {"mode": "story", "campaign": {"kind": "story", "step": 0, "opponents": opponents}})


func _add(text: String, cb: Callable) -> void:
	var b := UIKit.button(text, cb, Vector2(420, 54))
	_menu.add_child(b)


func _random() -> String:
	var ids := CharacterDB.ids()
	return str(ids[randi() % ids.size()])
