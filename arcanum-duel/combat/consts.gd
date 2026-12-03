class_name C
extends RefCounted
## Constantes de la simulación. Todo corre a 60 ticks por segundo y es determinista:
## la misma entrada produce siempre el mismo resultado (importante para la red).

const TICK_HZ := 60
const DT := 1.0 / 60.0

# Escenario (coordenadas de pantalla: y crece hacia abajo, los pies están en FLOOR_Y)
const FLOOR_Y := 560.0
const ARENA_X := 520.0
const PUSH_HALF := 24.0

# Recursos
const MAX_HP := 1000.0
const MAX_MP := 100.0
const START_MP := 50.0
const MP_REGEN := 0.11           # por tick (~6.6 por segundo)
const MAX_POWER := 100.0
const SUPER_COST := 40.0
const ULT_COST := 100.0
const TRANS_MP_COST := 60.0
const TRANS_TICKS := 600         # 10 s de transformación

# Movimiento
const GRAVITY := 1.25
const FALL_MAX := 24.0
const WALK_SPEED := 5.2
const JUMP_VY := -21.5
const AIR_CONTROL := 4.2

# Partida
const ROUND_TICKS := 3600        # 60 s por round
const ROUNDS_TO_WIN := 2
const INTRO_TICKS := 100
const KO_TICKS := 130
const ROUND_END_TICKS := 150
const BUFFER_TICKS := 7
const PARRY_WINDOW := 9
const COUNTER_TICKS := 100
const COMBO_TIMEOUT := 90
const CRIT_CHANCE := 0.08
const KNOCKDOWN_TICKS := 38
const GETUP_INV := 16

# Cajas de colisión del cuerpo (relativas a los pies)
const HURT_STAND := Rect2(-30, -150, 60, 150)
const HURT_CROUCH := Rect2(-30, -92, 60, 92)
const HURT_AIR := Rect2(-28, -128, 56, 128)

# Estados del luchador
const ST_IDLE := 0
const ST_WALK := 1
const ST_CROUCH := 2
const ST_JUMP := 3
const ST_MOVE := 4
const ST_BLOCK := 5
const ST_HIT := 6
const ST_BLOCKSTUN := 7
const ST_KNOCK := 8
const ST_GETUP := 9
const ST_WIN := 10
const ST_LOSE := 11

# Fases de la partida
const PH_INTRO := 0
const PH_FIGHT := 1
const PH_KO := 2
const PH_ROUND_END := 3
const PH_MATCH_END := 4

# Tipos de combo
const KIND_PHYS := 1
const KIND_MAGIC := 2
