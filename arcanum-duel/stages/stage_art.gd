class_name StageArt
extends RefCounted
## Fondo del escenario: cielo en bandas, sol, castillos y colinas en silueta, suelo con
## perspectiva y brasas flotantes. Todo procedural y barato de dibujar.

const LEFT := -980.0
const RIGHT := 980.0


static func draw(ci: CanvasItem, stage: Dictionary, t: float, low: bool) -> void:
	_sky(ci, stage)
	ci.draw_circle(Vector2(300, 110), 150.0, Color(stage.sun, 0.12))
	ci.draw_circle(Vector2(300, 110), 96.0, Color(stage.sun, 0.25))
	ci.draw_circle(Vector2(300, 110), 66.0, stage.sun)
	_mountains(ci, stage)
	_castle(ci, stage)
	_hills(ci, stage)
	_floor(ci, stage, t)
	_embers(ci, stage, t, low)


static func _sky(ci: CanvasItem, stage: Dictionary) -> void:
	var top: Color = stage.sky_top
	var bottom: Color = stage.sky_bottom
	var bands := 14
	for i in bands:
		var f := float(i) / float(bands - 1)
		var y0 := -340.0 + f * 900.0
		ci.draw_rect(Rect2(LEFT, y0, RIGHT - LEFT, 900.0 / float(bands) + 2.0), top.lerp(bottom, f))


static func _mountains(ci: CanvasItem, stage: Dictionary) -> void:
	var pts := PackedVector2Array([Vector2(LEFT, 440)])
	var x := LEFT
	var k := 0
	while x < RIGHT:
		var peak := 360.0 + 40.0 * sin(float(k) * 1.7) + 24.0 * cos(float(k) * 3.1)
		pts.append(Vector2(x + 60.0, peak))
		x += 120.0
		k += 1
	pts.append(Vector2(RIGHT, 440))
	FighterArt.fill(ci, pts, Color(stage.hill, 0.85).darkened(0.1))


static func _castle(ci: CanvasItem, stage: Dictionary) -> void:
	var col: Color = stage.castle
	var towers := [[-640, 300, 70, 170], [-520, 240, 90, 230], [-380, 320, 60, 150], [-160, 250, 110, 220], [60, 300, 70, 170], [240, 230, 80, 240]]
	for tw in towers:
		var x: float = tw[0]
		var y: float = tw[1]
		var w: float = tw[2]
		var h: float = tw[3]
		ci.draw_rect(Rect2(x, y, w, h + 440.0 - y), col)
		FighterArt.fill(ci, PackedVector2Array([Vector2(x - 6, y), Vector2(x + w * 0.5, y - 60.0), Vector2(x + w + 6, y)]), col.darkened(0.2))
		ci.draw_rect(Rect2(x + w * 0.4, y + 30.0, 10.0, 18.0), Color(1.0, 0.8, 0.4, 0.8))


static func _hills(ci: CanvasItem, stage: Dictionary) -> void:
	var pts := PackedVector2Array([Vector2(LEFT, 520)])
	var x := LEFT
	while x <= RIGHT:
		pts.append(Vector2(x, 470.0 + 26.0 * sin(x * 0.006) + 12.0 * cos(x * 0.017)))
		x += 60.0
	pts.append(Vector2(RIGHT, 520))
	FighterArt.fill(ci, pts, Color(stage.hill).darkened(0.2))


static func _floor(ci: CanvasItem, stage: Dictionary, t: float) -> void:
	var floor_c: Color = stage.floor
	ci.draw_rect(Rect2(LEFT, C.FLOOR_Y, RIGHT - LEFT, 300.0), floor_c)
	ci.draw_line(Vector2(LEFT, C.FLOOR_Y), Vector2(RIGHT, C.FLOOR_Y), stage.floor_line, 4.0)
	ci.draw_line(Vector2(LEFT, C.FLOOR_Y + 3.0), Vector2(RIGHT, C.FLOOR_Y + 3.0), Color(stage.floor_line, 0.3), 10.0)
	# Juntas de baldosas con perspectiva
	var vp := Vector2(0, C.FLOOR_Y - 180.0)
	for i in range(-12, 13):
		var bottom := Vector2(float(i) * 140.0, 900.0)
		ci.draw_line(vp, bottom, Color(0, 0, 0, 0.18), 2.0)
	for j in 6:
		var yy := C.FLOOR_Y + pow(float(j) + 1.0, 1.6) * 6.0
		ci.draw_line(Vector2(LEFT, yy), Vector2(RIGHT, yy), Color(0, 0, 0, 0.14), 2.0)
	# Brillo que recorre el suelo
	var sweep := fmod(t * 180.0, 1600.0) - 800.0
	ci.draw_line(Vector2(sweep, C.FLOOR_Y + 8.0), Vector2(sweep + 120.0, C.FLOOR_Y + 8.0), Color(1, 0.9, 0.6, 0.35), 3.0)


static func _embers(ci: CanvasItem, stage: Dictionary, t: float, low: bool) -> void:
	var n := 10 if low else 28
	var col: Color = stage.ambient_color
	for i in n:
		var speed := 26.0 + float(i % 5) * 9.0
		var y := C.FLOOR_Y - fmod(t * speed + float(i) * 97.0, 640.0)
		var x := -700.0 + fmod(float(i) * 173.0, 1400.0) + sin(t * 0.8 + float(i)) * 22.0
		var a := clampf((C.FLOOR_Y - y) / 300.0, 0.0, 1.0) * clampf((y + 80.0) / 120.0, 0.0, 1.0)
		ci.draw_circle(Vector2(x, y), 1.5 + float(i % 3), Color(col, 0.7 * a))
