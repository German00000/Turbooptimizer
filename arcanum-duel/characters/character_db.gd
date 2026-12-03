class_name CharacterDB
extends RefCounted
## Registro de personajes. Añadir un personaje = crear su archivo y registrarlo aquí.

static var _cache: Dictionary = {}


static func ids() -> Array:
	return ["ardan", "seren"]


static func get_char(id: String) -> Dictionary:
	if _cache.has(id):
		return _cache[id]
	var d: Dictionary = {}
	match id:
		"ardan":
			d = ArdanVesk.get_data()
		"seren":
			d = SerenMoriel.get_data()
		_:
			d = ArdanVesk.get_data()
	_cache[id] = d
	return d
