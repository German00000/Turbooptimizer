class_name InputBits
extends RefCounted
## Entrada de un jugador en un único entero (máscara de bits).
## Así el teclado, el táctil, la IA y la red usan exactamente el mismo formato.

const LEFT := 1
const RIGHT := 2
const UP := 4
const DOWN := 8
const LIGHT := 16
const HEAVY := 32
const BLOCK := 64
const JUMP := 128
const DASH := 256
const GRAB := 512
const SPELL1 := 1024
const SPELL2 := 2048
const SPELL3 := 4096
const SUPER := 8192
const ULT := 16384
const TRANS := 32768

## Botones que se bufferean (se recuerdan unos ticks tras pulsarlos).
const BUFFERED := [LIGHT, HEAVY, JUMP, DASH, GRAB, SPELL1, SPELL2, SPELL3, SUPER, ULT, TRANS]

## Nombre de botón usado en las tablas de cadenas de ataques.
const NAME_TO_BIT := {
	"light": LIGHT, "heavy": HEAVY, "jump": JUMP, "dash": DASH, "grab": GRAB,
	"spell1": SPELL1, "spell2": SPELL2, "spell3": SPELL3, "super": SUPER, "ult": ULT,
}

static func has(bits: int, flag: int) -> bool:
	return (bits & flag) != 0
