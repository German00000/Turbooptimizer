extends Control
## Enrutador de pantallas. Cada pantalla es un Control con un método `setup(args)`.

const SCREENS := {
	"menu": "res://ui/main_menu.gd",
	"charselect": "res://ui/char_select.gd",
	"battle": "res://ui/battle_screen.gd",
	"online": "res://lobby/lobby_screen.gd",
	"options": "res://ui/options_screen.gd",
	"grimoire": "res://grimoires/grimoire_screen.gd",
}

var current: Control = null


func _ready() -> void:
	set_anchors_preset(Control.PRESET_FULL_RECT)
	Game.main_node = self
	goto("menu")


func goto(screen: String, args: Dictionary = {}) -> void:
	if not SCREENS.has(screen):
		push_error("Pantalla desconocida: " + screen)
		return
	if current != null:
		current.queue_free()
		current = null
	var node := Control.new()
	node.set_script(load(SCREENS[screen]))
	node.set_anchors_preset(Control.PRESET_FULL_RECT)
	add_child(node)
	current = node
	node.call("setup", args)
