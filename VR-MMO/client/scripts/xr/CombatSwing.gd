extends Node
class_name CombatSwing

## Simple VR swing → hit detect → haptic. Foundation combat feel (SAO edge).

signal hit(target: Node3D, strength: float)

@export var controller_path: NodePath
@export var tip_path: NodePath
@export var hit_radius: float = 0.18
@export var min_speed: float = 1.2

var _controller: XRController3D
var _tip: Node3D
var _last_pos: Vector3
var _cooldown: float = 0.0

func _ready() -> void:
	_controller = get_node_or_null(controller_path) as XRController3D
	_tip = get_node_or_null(tip_path) as Node3D
	if _tip:
		_last_pos = _tip.global_position

func _physics_process(delta: float) -> void:
	if _tip == null or _controller == null:
		return
	_cooldown = maxf(0.0, _cooldown - delta)
	var pos := _tip.global_position
	var speed := pos.distance_to(_last_pos) / maxf(delta, 0.0001)
	_last_pos = pos
	if _cooldown > 0.0 or speed < min_speed:
		return
	var space := _tip.get_world_3d().direct_space_state
	var q := PhysicsShapeQueryParameters3D.new()
	var sphere := SphereShape3D.new()
	sphere.radius = hit_radius
	q.shape = sphere
	q.transform = Transform3D(Basis(), pos)
	q.collide_with_areas = true
	q.collide_with_bodies = true
	var hits := space.intersect_shape(q, 8)
	for h in hits:
		var collider = h.get("collider")
		if collider == null:
			continue
		if collider.is_in_group("enemy") or collider.is_in_group("training_spark"):
			var strength := clampf((speed - min_speed) / 4.0, 0.2, 1.0)
			Haptics.pulse_hit(_controller, strength)
			hit.emit(collider, strength)
			_cooldown = 0.15
			break
