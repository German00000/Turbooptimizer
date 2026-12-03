class_name StageDB
extends RefCounted
## Escenarios. Cada uno define paleta, nombre y tipo de ambiente. Son datos puros:
## la simulación solo usa FLOOR_Y y ARENA_X, así que cualquier escenario es compatible.

static func ids() -> Array:
	return ["plaza_real"]


static func get_stage(id: String) -> Dictionary:
	match id:
		_:
			return {
				"id": "plaza_real",
				"name": "Plaza Real de Solvarion",
				"sky_top": Color(0.16, 0.08, 0.30),
				"sky_bottom": Color(0.98, 0.50, 0.36),
				"sun": Color(1.0, 0.86, 0.55),
				"hill": Color(0.30, 0.16, 0.34),
				"castle": Color(0.20, 0.12, 0.28),
				"floor": Color(0.36, 0.26, 0.34),
				"floor_line": Color(1.0, 0.72, 0.36),
				"ambient": "embers",
				"ambient_color": Color(1.0, 0.7, 0.35),
				"desc": "Una plaza de piedra dorada frente al palacio, con brasas flotando en el aire.",
			}
