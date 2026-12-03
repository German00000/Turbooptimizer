class_name ArdanVesk
extends RefCounted
## Ardan Vesk, caballero de brasa. Magia de FUEGO: ataques pesados, pilares y explosiones.

static func get_data() -> Dictionary:
	return {
		"id": "ardan",
		"name": "Ardan Vesk",
		"title": "Caballero de Brasa",
		"style": "fire",
		"quote": "Donde pisa mi espada, el suelo recuerda el incendio.",
		"colors": {
			"skin": Color(0.96, 0.80, 0.66),
			"hair": Color(0.72, 0.16, 0.10),
			"armor": Color(0.22, 0.20, 0.30),
			"trim": Color(1.0, 0.72, 0.25),
			"cape": Color(0.62, 0.08, 0.10),
			"accent": Color(1.0, 0.46, 0.12),
			"glow": Color(1.0, 0.82, 0.35),
		},
		"grimoire": {
			"name": "Libro de Brasa Eterna",
			"cover": Color(0.46, 0.10, 0.08),
			"page": Color(0.98, 0.90, 0.74),
			"rune": "fire",
		},
		"passive": {
			"name": "Corazón de Brasa",
			"desc": "Recibe un 8% menos de daño y regenera maná un 20% más rápido.",
			"taken": 0.92, "regen": 1.2, "block_pw": 1.0,
		},
		"mobility": {
			"name": "Paso Ígneo",
			"desc": "Embestida corta con invulnerabilidad inicial. Enfría 0.8 s.",
		},
		"transform": {
			"name": "Forma Ígnea",
			"desc": "10 s: +15% velocidad y +20% daño. El hechizo 2 se vuelve Torbellino Solar.",
			"duration": 600, "speed": 1.15, "damage": 1.2, "hover": false,
			"aura": Color(1.0, 0.45, 0.10),
			"replace": {"spell2": "t_spell2"},
		},
		"spells": {
			"spell1": {"name": "Estela Ígnea", "desc": "Proyectil de brasa que avanza en línea recta.", "cost": 14},
			"spell2": {"name": "Espiral de Brasa", "desc": "Columna ascendente que lanza al rival por los aires.", "cost": 22},
			"spell3": {"name": "Pilar Ígneo", "desc": "Un pilar de fuego a distancia que quema a quien se acerque.", "cost": 26},
		},
		"unlock": {"page_secret_1": {"spell3": "spell3_b"}},
		"super_name": "Tajo Solar",
		"ult_name": "Juicio del Horizonte",
		"moves": {
			"light1": {
				"name": "Corte Inicial", "dur": 20, "sound": "slash",
				"vel": [[4, 9, 2.4]], "cancel_from": 9,
				"chain": {"light": "light2", "heavy": "heavy"}, "chain_from": 10,
				"boxes": [{"f": [5, 9], "r": Rect2(6, -128, 76, 46), "dmg": 55, "hs": 13, "bs": 8, "kb": Vector2(3, 0), "hitstop": 6}],
			},
			"light2": {
				"name": "Segundo Corte", "dur": 22, "sound": "slash",
				"vel": [[4, 10, 2.6]], "cancel_from": 10,
				"chain": {"heavy": "heavy"}, "chain_from": 11,
				"boxes": [{"f": [5, 10], "r": Rect2(6, -122, 84, 50), "dmg": 60, "hs": 14, "bs": 9, "kb": Vector2(3.5, 0), "hitstop": 6}],
			},
			"heavy": {
				"name": "Corte Pesado", "dur": 38, "sound": "heavy",
				"vel": [[10, 16, 2.0]], "cancel_from": 16,
				"boxes": [{"f": [12, 16], "r": Rect2(-4, -150, 110, 80), "dmg": 110, "hs": 22, "bs": 14, "kb": Vector2(7, 0), "hitstop": 10}],
			},
			"crouch_light": {
				"name": "Barrido Ígneo", "dur": 20, "sound": "slash", "hurt": "crouch", "cancel_from": 8,
				"boxes": [{"f": [4, 8], "r": Rect2(4, -64, 84, 30), "dmg": 45, "hs": 12, "bs": 7, "kb": Vector2(2, 0), "hitstop": 5}],
			},
			"crouch_heavy": {
				"name": "Ascenso de Brasa", "dur": 36, "sound": "heavy", "hurt": "crouch", "cancel_from": 14,
				"boxes": [{"f": [10, 14], "r": Rect2(0, -130, 70, 120), "dmg": 90, "hs": 20, "bs": 12, "lift": -16.0, "hitstop": 10}],
			},
			"air_light": {
				"name": "Tajo Aéreo", "dur": 26, "sound": "slash", "air": true, "hurt": "air",
				"boxes": [{"f": [4, 14], "r": Rect2(-10, -112, 80, 60), "dmg": 50, "hs": 15, "bs": 9, "kb": Vector2(2, 0), "hitstop": 5}],
			},
			"air_heavy": {
				"name": "Golpe Descendente", "dur": 34, "sound": "heavy", "air": true, "hurt": "air",
				"boxes": [{"f": [8, 16], "r": Rect2(-12, -100, 84, 84), "dmg": 80, "hs": 20, "bs": 12, "lift": 12.0, "kd": true, "hitstop": 8}],
			},
			"grab": {
				"name": "Sujeción de Brasa", "dur": 34, "sound": "grab", "ground": true, "cooldown": 20,
				"vel": [[8, 12, 1.5]],
				"boxes": [{"f": [10, 13], "r": Rect2(0, -140, 84, 140), "dmg": 90, "grab": true, "hitstop": 8}],
			},
			"spell1": {
				"name": "Estela Ígnea", "dur": 40, "sound": "cast_fire", "cost_mp": 14,
				"spawns": [{"f": 14, "kind": "orb", "x": 46, "y": -112, "vx": 12, "w": 44, "h": 44, "life": 110,
					"dmg": 70, "hs": 14, "bs": 9, "kb": Vector2(4, 0), "hitstop": 5, "style": "fire"}],
			},
			"spell2": {
				"name": "Espiral de Brasa", "dur": 48, "sound": "cast_fire", "cost_mp": 22,
				"vel": [[4, 12, 1.6]],
				"spawns": [{"f": 12, "kind": "zone", "x": 30, "y": 0, "w": 120, "h": 220, "life": 22, "visual": true, "style": "fire"}],
				"boxes": [{"f": [12, 20], "r": Rect2(-6, -220, 96, 210), "dmg": 115, "hs": 24, "bs": 14, "lift": -20.0, "hitstop": 10, "type": "magic"}],
			},
			"spell3": {
				"name": "Pilar Ígneo", "dur": 52, "sound": "cast_fire", "cost_mp": 26,
				"spawns": [{"f": 20, "kind": "zone", "x": 250, "y": 0, "w": 110, "h": 230, "life": 170, "once": false,
					"interval": 24, "dmg": 26, "hs": 10, "bs": 6, "kb": Vector2(1, 0), "hitstop": 2, "style": "fire"}],
			},
			"super": {
				"name": "Tajo Solar", "dur": 62, "sound": "super", "ground": true, "cost_pw": 40, "cine": 0, "announce": true,
				"inv": [0, 8], "vel": [[12, 20, 3.0]],
				"boxes": [{"f": [18, 26], "r": Rect2(-10, -200, 250, 130), "dmg": 190, "hs": 26, "bs": 16, "kb": Vector2(9, 0), "lift": -6.0, "hitstop": 14, "type": "magic"}],
				"spawns": [{"f": 16, "kind": "orb", "x": 60, "y": -110, "vx": 17, "w": 110, "h": 110, "life": 70,
					"dmg": 90, "hs": 18, "bs": 12, "kb": Vector2(6, 0), "hitstop": 10, "style": "fire"}],
			},
			"ult": {
				"name": "Juicio del Horizonte", "dur": 170, "sound": "ult", "ground": true, "cost_pw": 100,
				"cine": 42, "announce": true,
				"boxes": [{"f": [96, 106], "r": Rect2(-30, -260, 330, 260), "dmg": 340, "hs": 40, "bs": 22, "kb": Vector2(14, 0), "lift": -12.0, "kd": true, "hitstop": 22, "type": "magic"}],
				"spawns": [
					{"f": 40, "kind": "zone", "x": 180, "y": 0, "w": 380, "h": 300, "life": 60, "visual": true, "style": "fire"},
					{"f": 70, "kind": "zone", "at_opp": true, "x": 0, "y": 0, "w": 200, "h": 300, "life": 40, "visual": true, "style": "fire"},
				],
			},
			"transform": {
				"name": "Forma Ígnea", "dur": 40, "sound": "trans", "ground": true, "cost_mp": 60, "announce": true,
				"inv": [0, 20],
			},
			"t_spell2": {
				"name": "Torbellino Solar", "dur": 46, "sound": "cast_fire", "cost_mp": 18,
				"vel": [[6, 30, 2.8]],
				"boxes": [
					{"f": [10, 18], "r": Rect2(0, -130, 160, 120), "dmg": 62, "hs": 12, "bs": 8, "kb": Vector2(5, 0), "hitstop": 6, "type": "magic"},
					{"f": [22, 30], "r": Rect2(0, -130, 160, 120), "dmg": 62, "hs": 12, "bs": 8, "kb": Vector2(5, 0), "hitstop": 6, "type": "magic"},
				],
			},
			"spell3_b": {
				"name": "Pilar Ígneo Doble", "dur": 58, "sound": "cast_fire", "cost_mp": 30,
				"spawns": [
					{"f": 20, "kind": "zone", "x": 230, "y": 0, "w": 110, "h": 230, "life": 170, "once": false,
						"interval": 24, "dmg": 30, "hs": 10, "bs": 6, "kb": Vector2(1, 0), "hitstop": 2, "style": "fire"},
					{"f": 27, "kind": "zone", "x": 340, "y": 0, "w": 110, "h": 230, "life": 160, "once": false,
						"interval": 24, "dmg": 30, "hs": 10, "bs": 6, "kb": Vector2(1, 0), "hitstop": 2, "style": "fire"},
				],
			},
			"mobility": {
				"name": "Paso Ígneo", "dur": 24, "sound": "whoosh", "cooldown": 50, "inv": [0, 12],
				"vel": [[0, 12, 15.0]],
			},
			"mobility_back": {
				"name": "Retroceso Ígneo", "dur": 22, "sound": "whoosh", "cooldown": 50, "inv": [0, 10],
				"vel": [[0, 10, -12.0]],
			},
		},
	}
