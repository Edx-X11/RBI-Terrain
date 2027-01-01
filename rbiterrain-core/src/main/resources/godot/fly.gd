# A camera to look round your land. W A S D to move, Q and E for down and up, Shift to go faster, hold the right
# mouse button to look. Swap it for your own player when you're ready. Made by RBI Terrain; yours to change.
extends Camera3D

@export var speed := 60.0
@export var turn := 0.25

func _unhandled_input(event: InputEvent) -> void:
	if event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_RIGHT:
		Input.mouse_mode = Input.MOUSE_MODE_CAPTURED if event.pressed else Input.MOUSE_MODE_VISIBLE
	elif event is InputEventMouseMotion and Input.mouse_mode == Input.MOUSE_MODE_CAPTURED:
		rotation_degrees.y -= event.relative.x * turn
		rotation_degrees.x = clampf(rotation_degrees.x - event.relative.y * turn, -89.0, 89.0)

func _process(delta: float) -> void:
	var way := Vector3.ZERO
	if Input.is_physical_key_pressed(KEY_W): way.z -= 1.0
	if Input.is_physical_key_pressed(KEY_S): way.z += 1.0
	if Input.is_physical_key_pressed(KEY_A): way.x -= 1.0
	if Input.is_physical_key_pressed(KEY_D): way.x += 1.0
	if Input.is_physical_key_pressed(KEY_Q): way.y -= 1.0
	if Input.is_physical_key_pressed(KEY_E): way.y += 1.0
	var fast := 5.0 if Input.is_physical_key_pressed(KEY_SHIFT) else 1.0
	position += global_basis * way.normalized() * speed * fast * delta
