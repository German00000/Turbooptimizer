class_name MagicEntity
extends RefCounted
## Objeto mágico en el escenario: proyectil ("orb"), esquirla que cae ("shard"),
## muro que bloquea proyectiles y mueve al rival ("wall") o zona que daña ("zone").

var kind := "orb"
var owner := 0
var pos := Vector2.ZERO
var vel := Vector2.ZERO
var size := Vector2(40, 40)
var style := "fire"
var hit_type := "magic"

var dmg := 40.0
var hs := 12
var bs := 8
var kb := Vector2(3, 0)
var lift := 0.0
var hitstop := 4
var kd := false

var life := 90
var age := 0
var alive := true
var once := true
var hit_done := false
var interval := 20
var tick_t := 0
var visual_only := false
var gravity := 0.0


func rect() -> Rect2:
	return Rect2(pos - size * 0.5, size)


func snap() -> Dictionary:
	return {
		"k": kind, "x": pos.x, "y": pos.y, "w": size.x, "h": size.y,
		"st": style, "lf": life, "ag": age, "ow": owner, "vx": vel.x, "vy": vel.y,
		"hd": hit_done,
	}
