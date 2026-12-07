extends Node3D

## Town of First Light — SAO-flavored floor 1 + ESO-style first quest.

@onready var status: Label = %StoryStatus
@onready var customizer_layer: CanvasLayer = %CustomizerLayer
@onready var xr_origin: XROrigin3D = %XROrigin3D

var _xr: bool = false

func _ready() -> void:
	customizer_layer.visible = false
	_setup_xr()
	Net.quest_update.connect(_on_quest)
	Net.hello_ok.connect(func (_p): _refresh_status())
	Net.server_error.connect(func (p): status.text = str(p.get("message", p.get("error"))))
	_refresh_status()
	# Desktop fallback camera already in scene; XR when available
	if not _xr:
		status.text += "\n[Desktop preview — enable OpenXR headset for VR]"

func _setup_xr() -> void:
	var xr := XRServer.find_interface("OpenXR")
	if xr and xr.initialize():
		_xr = true
		get_viewport().use_xr = true
		DisplayServer.window_set_vsync_mode(DisplayServer.VSYNC_DISABLED)

func _refresh_status() -> void:
	var flags: Dictionary = GameState.quest_flags
	if flags.get("quest_first_edge_done", false):
		status.text = "First Edge complete. Customize anytime at the mirror. The world is add-only — grow it."
	elif flags.get("has_starter_blade", false):
		status.text = "Blade claimed. Enter the Practice Hollow (east) and clear the sparks."
	elif flags.get("met_nyra", false):
		status.text = "Nyra: claim your Firstlight Blade from the plinth."
	else:
		status.text = "Town of First Light — talk to Keeper Nyra to begin First Edge."

func _on_quest(_payload: Dictionary) -> void:
	_refresh_status()

func _on_nyra_interact() -> void:
	Net.quest_event("quest_first_edge", "talk_nyra")
	status.text = "Nyra: Your body is yours. First — take a blade and feel this world’s weight."

func _on_blade_claim() -> void:
	Net.quest_event("quest_first_edge", "claim_blade")
	status.text = "Firstlight Blade claimed."

func _on_hollow_cleared() -> void:
	Net.quest_event("quest_first_edge", "clear_hollow")
	status.text = "Hollow cleared. Welcome to Archaea Online."

func _on_mirror_open() -> void:
	customizer_layer.visible = true

func _on_customizer_closed() -> void:
	customizer_layer.visible = false
