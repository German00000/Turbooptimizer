class_name SerenMoriel
extends RefCounted
## Seren Moriel, maga de cristal. Escudos, lanzas y lluvias de esquirlas.

static func get_data() -> Dictionary:
	return {
		"id": "seren",
		"name": "Seren Moriel",
		"title": "Custodia del Prisma",
		"style": "crystal",
		"quote": "Cada reflejo guarda una promesa; cada grieta, una lección.",
		"colors": {
			"skin": Color(0.95, 0.86, 0.80),
			"hair": Color(0.80, 0.78, 0.98),
			"armor": Color(0.82, 0.95, 1.0),
			"trim": Color(0.45, 0.92, 1.0),
			"cape": Color(0.30, 0.52, 0.78),
			"accent": Color(0.40, 0.92, 1.0),
			"glow": Color(0.80, 0.98, 1.0),
		},
		"grimoire": {
			"name": "Códice de Cuarzo Vivo",
			"cover": Color(0.14, 0.40, 0.56),
			"page": Color(0.88, 0.97, 1.0),
			"rune": "crystal",
		},
		"passive": {
			"name": "Resonancia Cristalina",
			"desc": "Bloquear carga el poder al doble de velocidad. Una parada perfecta da contraataque.",
			"taken": 0.95, "regen": 1.0, "block_pw": 2.0,
		},
		"mobility": {
			"name": "Salto Prismático",
			"desc": "Salto corto hacia atrás con invulnerabilidad. Enfría 0.8 s.",
		},
		"transform": {
			"name": "Forma Prisma",
			"desc": "10 s: vuelo breve (salto extra), +15% velocidad y +20% daño. El hechizo 2 se vuelve Torbellino de Prisma.",
			"duration": 600, "speed": 1.15, "damage": 1.2, "hover": true,
			"aura": Color(0.40, 0.95, 1.0),
			"replace": {"spell2": "t_spell2"},
		},
		"spells": {
			"spell1": {"name": "Lanza de Cuarzo", "desc": "Lanza rápida y precisa, de daño moderado.", "cost": 12},
			"spell2": {"name": "Muro Prismático", "desc": "Levanta un muro que frena proyectiles y empuja al rival.", "cost": 20},
			"spell3": {"name": "Lluvia de Esquirlas", "desc": "Cinco esquirlas caen sobre la zona del rival.", "cost": 26},
		},
		"super_name": "Refracción Final",
		"ult_name": "Catedral de Cristal",
		"moves": {
			"light1": {
				"name": "Golpe de Bastón", "dur": 16, "sound": "slash",
				"vel": [[3, 7, 1.6]], "cancel_from": 7,
				"chain": {"light": "light2", "heavy": "heavy"}, "chain_from": 9,
				"boxes": [{"f": [4, 7], "r": Rect2(10, -132, 52, 30), "dmg": 40, "hs": 11, "bs": 6, "kb": Vector2(2.5, 0), "hitstop": 5}],
			},
			"light2": {
				"name": "Destello", "dur": 16, "sound": "slash",
				"vel": [[3, 6, 1.8]], "cancel_from": 6,
				"chain": {"heavy": "heavy"}, "chain_from": 9,
				"boxes": [{"f": [3, 6], "r": Rect2(8, -146, 58, 40), "dmg": 42, "hs": 11, "bs": 6, "kb": Vector2(2.5, 0), "hitstop": 5}],
			},
			"heavy": {
				"name": "Lanza Prismática", "dur": 34, "sound": "heavy",
				"vel": [[6, 12, 3.0]], "cancel_from": 14,
				"boxes": [{"f": [10, 14], "r": Rect2(0, -134, 116, 52), "dmg": 100, "hs": 18, "bs": 12, "kb": Vector2(6, 0), "hitstop": 9}],
			},
			"crouch_light": {
				"name": "Barrido de Cuarzo", "dur": 20, "sound": "slash", "hurt": "crouch", "cancel_from": 8,
				"boxes": [{"f": [5, 8], "r": Rect2(4, -62, 82, 28), "dmg": 42, "hs": 12, "bs": 7, "kb": Vector2(2, 0), "hitstop": 5}],
			},
			"crouch_heavy": {
				"name": "Cristal Ascendente", "dur": 36, "sound": "heavy", "hurt": "crouch", "cancel_from": 13,
				"boxes": [{"f": [10, 13], "r": Rect2(4, -164, 62, 150), "dmg": 86, "hs": 18, "bs": 11, "lift": -16.0, "hitstop": 10}],
			},
			"air_light": {
				"name": "Tajo Aéreo", "dur": 24, "sound": "slash", "air": true, "hurt": "air",
				"boxes": [{"f": [4, 14], "r": Rect2(-12, -112, 80, 60), "dmg": 48, "hs": 14, "bs": 9, "kb": Vector2(2, 0), "hitstop": 5}],
			},
			"air_heavy": {
				"name": "Caída de Cuarzo", "dur": 34, "sound": "heavy", "air": true, "hurt": "air",
				"boxes": [{"f": [8, 16], "r": Rect2(-14, -102, 82, 92), "dmg": 80, "hs": 20, "bs": 12, "lift": 12.0, "kd": true, "hitstop": 8}],
			},
			"grab": {
				"name": "Abrazo Cristalino", "dur": 34, "sound": "grab", "ground": true, "cooldown": 20,
				"vel": [[8, 12, 1.5]],
				"boxes": [{"f": [10, 13], "r": Rect2(0, -140, 82, 140), "dmg": 84, "grab": true, "hitstop": 8}],
			},
			"spell1": {
				"name": "Lanza de Cuarzo", "dur": 30, "sound": "cast_crystal", "cost_mp": 12,
				"spawns": [{"f": 12, "kind": "orb", "x": 44, "y": -120, "vx": 16, "w": 56, "h": 14, "life": 90,
					"dmg": 50, "hs": 12, "bs": 8, "kb": Vector2(3, 0), "hitstop": 4, "style": "crystal"}],
			},
			"spell2": {
				"name": "Muro Prismático", "dur": 46, "sound": "wall", "cost_mp": 20,
				"spawns": [{"f": 16, "kind": "wall", "x": 96, "y": 0, "w": 26, "h": 190, "life": 150, "style": "crystal"}],
			},
			"spell3": {
				"name": "Lluvia de Esquirlas", "dur": 62, "sound": "cast_crystal", "cost_mp": 26,
				"spawns": [
					{"f": 20, "kind": "shard", "x": 120, "y": -520, "vy": 2.0, "w": 22, "h": 64, "life": 150, "dmg": 42, "hs": 12, "bs": 8, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
					{"f": 25, "kind": "shard", "x": 190, "y": -520, "vy": 2.0, "w": 22, "h": 64, "life": 150, "dmg": 42, "hs": 12, "bs": 8, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
					{"f": 30, "kind": "shard", "x": 260, "y": -520, "vy": 2.0, "w": 22, "h": 64, "life": 150, "dmg": 42, "hs": 12, "bs": 8, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
					{"f": 35, "kind": "shard", "x": 330, "y": -520, "vy": 2.0, "w": 22, "h": 64, "life": 150, "dmg": 42, "hs": 12, "bs": 8, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
					{"f": 40, "kind": "shard", "x": 400, "y": -520, "vy": 2.0, "w": 22, "h": 64, "life": 150, "dmg": 42, "hs": 12, "bs": 8, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
				],
			},
			"super": {
				"name": "Refracción Final", "dur": 70, "sound": "super", "ground": true, "cost_pw": 40, "cine": 0, "announce": true,
				"boxes": [
					{"f": [18, 22], "r": Rect2(6, -160, 300, 46), "dmg": 58, "hs": 14, "bs": 10, "kb": Vector2(3, 0), "hitstop": 6, "type": "magic"},
					{"f": [26, 30], "r": Rect2(6, -160, 300, 46), "dmg": 58, "hs": 14, "bs": 10, "kb": Vector2(3, 0), "hitstop": 6, "type": "magic"},
					{"f": [34, 38], "r": Rect2(6, -160, 300, 46), "dmg": 58, "hs": 14, "bs": 10, "kb": Vector2(3, 0), "hitstop": 6, "type": "magic"},
				],
				"spawns": [{"f": 18, "kind": "zone", "x": 150, "y": -137, "w": 300, "h": 46, "life": 24, "visual": true, "style": "crystal"}],
			},
			"ult": {
				"name": "Catedral de Cristal", "dur": 170, "sound": "ult", "ground": true, "cost_pw": 100,
				"cine": 42, "announce": true,
				"spawns": [
					{"f": 60, "kind": "zone", "at_opp": true, "x": 0, "y": 0, "w": 240, "h": 360, "life": 60, "visual": true, "style": "crystal"},
					{"f": 88, "kind": "zone", "at_opp": true, "x": 0, "y": 0, "w": 200, "h": 320, "life": 60, "once": true,
						"interval": 1, "dmg": 230, "hs": 30, "bs": 20, "kb": Vector2(0, 0), "lift": -14.0, "hitstop": 16, "style": "crystal"},
				],
			},
			"transform": {
				"name": "Forma Prisma", "dur": 40, "sound": "trans", "ground": true, "cost_mp": 60, "announce": true,
				"inv": [0, 20],
			},
			"t_spell2": {
				"name": "Torbellino de Prisma", "dur": 40, "sound": "cast_crystal", "cost_mp": 18,
				"spawns": [
					{"f": 12, "kind": "orb", "x": 44, "y": -150, "vx": 14, "w": 40, "h": 14, "life": 90, "dmg": 38, "hs": 11, "bs": 7, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
					{"f": 12, "kind": "orb", "x": 44, "y": -120, "vx": 14, "w": 40, "h": 14, "life": 90, "dmg": 38, "hs": 11, "bs": 7, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
					{"f": 12, "kind": "orb", "x": 44, "y": -90, "vx": 14, "w": 40, "h": 14, "life": 90, "dmg": 38, "hs": 11, "bs": 7, "kb": Vector2(2, 0), "hitstop": 4, "style": "crystal"},
				],
			},
			"mobility": {
				"name": "Pulso Prismático", "dur": 24, "sound": "whoosh", "cooldown": 50, "inv": [0, 12],
				"vel": [[0, 12, 14.0]],
			},
			"mobility_back": {
				"name": "Salto Prismático", "dur": 22, "sound": "whoosh", "cooldown": 50, "inv": [0, 10],
				"vel": [[0, 10, -13.0]],
			},
		},
	}
