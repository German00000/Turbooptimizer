extends Control
## Libro mágico: el grimorio de cada luchador, sus hechizos, pasiva, movilidad y
## transformación, y el progreso para desbloquear páginas ocultas.

var _cid := "ardan"
var _content: VBoxContainer
var _tabs: HBoxContainer
var _art: GrimoireArtView
var _t := 0.0


## Vista que dibuja el libro abierto con símbolos animados.
class GrimoireArtView extends Control:
	var cover := Color.WHITE
	var page := Color.WHITE
	var rune := "fire"
	var t := 0.0
	func _ready() -> void:
		custom_minimum_size = Vector2(300, 240)
		mouse_filter = Control.MOUSE_FILTER_IGNORE
	func _process(delta: float) -> void:
		t += delta
		queue_redraw()
	func _draw() -> void:
		draw_rect(Rect2(Vector2.ZERO, size), Color(0.08, 0.04, 0.14))
		GrimoireArt.draw(self, size * 0.5, 1.0, cover, page, rune, t, 0.0, false)


func setup(_args: Dictionary) -> void:
	theme = UIKit.theme()
	var bg := ColorRect.new()
	bg.color = Color(0.05, 0.03, 0.10)
	bg.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(bg)

	var root := VBoxContainer.new()
	root.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.offset_left = 50
	root.offset_right = -50
	root.offset_top = 24
	root.offset_bottom = -24
	root.add_theme_constant_override("separation", 12)
	add_child(root)

	var title := Label.new()
	title.text = "Libro mágico"
	title.add_theme_font_size_override("font_size", 40)
	title.add_theme_color_override("font_color", UIKit.GOLD)
	root.add_child(title)

	_tabs = HBoxContainer.new()
	_tabs.add_theme_constant_override("separation", 12)
	root.add_child(_tabs)
	for cid in CharacterDB.ids():
		var d := CharacterDB.get_char(str(cid))
		_tabs.add_child(UIKit.button(str(d.name), _select.bind(str(cid)), Vector2(260, 46)))
	_tabs.add_child(UIKit.button("Volver", func(): Game.goto("menu"), Vector2(160, 46)))

	var body := HBoxContainer.new()
	body.add_theme_constant_override("separation", 30)
	body.size_flags_vertical = Control.SIZE_EXPAND_FILL
	root.add_child(body)
	var left := VBoxContainer.new()
	left.add_theme_constant_override("separation", 10)
	body.add_child(left)
	_art = GrimoireArtView.new()
	left.add_child(_art)
	var prog := Label.new()
	prog.name = "Progreso"
	prog.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	prog.custom_minimum_size = Vector2(300, 0)
	prog.add_theme_font_size_override("font_size", 16)
	left.add_child(prog)

	var scroll := ScrollContainer.new()
	scroll.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	scroll.size_flags_vertical = Control.SIZE_EXPAND_FILL
	body.add_child(scroll)
	_content = VBoxContainer.new()
	_content.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	_content.add_theme_constant_override("separation", 8)
	scroll.add_child(_content)
	_select("ardan")


func _process(delta: float) -> void:
	_t += delta


func _select(cid: String) -> void:
	_cid = cid
	var d := CharacterDB.get_char(cid)
	_art.cover = d.grimoire.cover
	_art.page = d.grimoire.page
	_art.rune = str(d.grimoire.rune)
	for c in _content.get_children():
		c.queue_free()
	_head(d.grimoire.name + " · " + d.name, 28, d.colors.accent)
	_text(str(d.quote), true)
	_head("Hechizos", 22)
	for k in ["spell1", "spell2", "spell3"]:
		var sp: Dictionary = d.spells[k]
		_text("%s  (%d MP) — %s" % [sp.name, int(sp.cost), sp.desc])
	_text("Súper (%d de poder): %s" % [int(C.SUPER_COST), d.super_name])
	_text("Ultimate (poder completo): %s" % d.ult_name)
	_head("Pasiva y movilidad", 22)
	_text("%s — %s" % [d.passive.name, d.passive.desc])
	_text("%s — %s" % [d.mobility.name, d.mobility.desc])
	_head("Transformación", 22)
	_text("%s (%d MP) — %s" % [d.transform.name, int(C.TRANS_MP_COST), d.transform.desc])
	_head("Progreso", 22)
	var pages := int(Game.progress.get("pages", 0))
	var unlocked: Array = Game.progress.get("unlocked", [])
	var secret_ok := unlocked.has("page_secret_1")
	_text("Páginas recogidas: %d / 3 (se ganan al vencer a la IA)." % pages)
	if cid == "ardan":
		_text("Página oculta «Pilar Doble»: %s" % ("desbloqueada: el hechizo 3 lanza dos pilares." if secret_ok else "bloqueada. Reúne 3 páginas."))
	else:
		_text("Este libro no tiene páginas ocultas todavía.")
	var prog: Label = get_node_or_null("Progreso") as Label
	if prog != null:
		prog.text = "Victorias contra la IA: %d · Derrotas: %d" % [int(Game.progress.get("wins_ai", 0)), int(Game.progress.get("losses", 0))]


func _head(text: String, size: int, col: Color = UIKit.GOLD) -> void:
	var l := Label.new()
	l.text = text
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", col)
	_content.add_child(l)


func _text(text: String, italic: bool = false) -> void:
	var l := Label.new()
	l.text = text
	l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
	l.custom_minimum_size = Vector2(760, 0)
	l.add_theme_font_size_override("font_size", 18)
	if italic:
		l.modulate = Color(1, 1, 1, 0.75)
	_content.add_child(l)
