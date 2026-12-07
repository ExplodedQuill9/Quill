extends Node3D
class_name AvatarBody

## Procedural stylized body from appearance dict.
## Foundation meshes — contributors add real GLB parts later via content packs (add-only).

@onready var root: Node3D = $Root

var _meshes: Dictionary = {}

func _ready() -> void:
	if root == null:
		root = Node3D.new()
		root.name = "Root"
		add_child(root)
	rebuild(GameState.appearance)
	GameState.appearance_changed.connect(func (): rebuild(GameState.appearance))

func rebuild(appearance: Dictionary) -> void:
	for c in root.get_children():
		c.queue_free()
	_meshes.clear()
	var scale_v := float(appearance.get("scale", 1.0))
	var morphs: Dictionary = appearance.get("morphs", {})
	var height := lerpf(0.85, 1.25, float(morphs.get("height", 0.5)))
	var build := lerpf(0.75, 1.25, float(morphs.get("build", 0.45)))
	root.scale = Vector3(build * scale_v, height * scale_v, build * scale_v)

	var colors: Dictionary = appearance.get("colors", {})
	var primary := Color.html(str(colors.get("primary", "#7ec8e3")))
	var secondary := Color.html(str(colors.get("secondary", "#1b1f3b")))
	var accent := Color.html(str(colors.get("accent", "#ff4d6d")))

	_add_part("torso", Vector3(0, 1.1, 0), Vector3(0.35, 0.45, 0.22), primary)
	_add_part("head", Vector3(0, 1.55, 0), Vector3(0.22, 0.24, 0.22), primary)
	_add_part("hair", Vector3(0, 1.68, -0.02), Vector3(0.26, 0.16, 0.28), accent)
	_add_part("leg_l", Vector3(-0.1, 0.45, 0), Vector3(0.1, 0.45, 0.1), secondary)
	_add_part("leg_r", Vector3(0.1, 0.45, 0), Vector3(0.1, 0.45, 0.1), secondary)
	_add_part("arm_l", Vector3(-0.42, 1.15, 0), Vector3(0.08, 0.35, 0.08), primary)
	_add_part("arm_r", Vector3(0.42, 1.15, 0), Vector3(0.08, 0.35, 0.08), primary)

	var parts: Dictionary = appearance.get("parts", {})
	if parts.has("tail") and str(parts["tail"]) != "":
		_add_part("tail", Vector3(0, 0.95, -0.28), Vector3(0.08, 0.08, 0.35), accent)
	if parts.has("wings") and str(parts["wings"]) != "":
		_add_part("wing_l", Vector3(-0.35, 1.25, -0.15), Vector3(0.05, 0.35, 0.45), Color(1, 1, 1, 0.35))
		_add_part("wing_r", Vector3(0.35, 1.25, -0.15), Vector3(0.05, 0.35, 0.45), Color(1, 1, 1, 0.35))
	if parts.has("horns") and str(parts["horns"]) != "":
		_add_part("horn_l", Vector3(-0.1, 1.72, 0), Vector3(0.04, 0.12, 0.04), secondary)
		_add_part("horn_r", Vector3(0.1, 1.72, 0), Vector3(0.04, 0.12, 0.04), secondary)

	var gear: Dictionary = appearance.get("gear", {})
	if str(gear.get("weapon", "")) != "":
		_add_part("weapon", Vector3(0.55, 1.0, 0), Vector3(0.03, 0.45, 0.06), Color(0.85, 0.85, 0.95))

func _add_part(id: String, pos: Vector3, size: Vector3, color: Color) -> void:
	var mi := MeshInstance3D.new()
	var box := BoxMesh.new()
	box.size = size
	mi.mesh = box
	mi.position = pos
	var mat := StandardMaterial3D.new()
	mat.albedo_color = color
	mat.roughness = 0.72
	mat.rim_enabled = true
	mat.rim = 0.35
	mat.rim_tint = 0.55
	mat.clearcoat_enabled = true
	mat.clearcoat = 0.12
	mi.material_override = mat
	root.add_child(mi)
	_meshes[id] = mi
