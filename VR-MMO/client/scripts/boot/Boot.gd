extends Control

@onready var name_edit: LineEdit = %NameEdit
@onready var url_edit: LineEdit = %UrlEdit
@onready var status: Label = %Status
@onready var admin_edit: LineEdit = %AdminKeyEdit

func _ready() -> void:
	url_edit.text = GameState.server_url
	name_edit.text = GameState.display_name
	Net.welcome.connect(func (rules):
		status.text = "Connected. add-only=%s host-deletes-only=%s" % [rules.get("addOnly"), rules.get("hostDeletesOnly")]
	)
	Net.hello_ok.connect(func (_p):
		status.text = "Linked in. Entering First Light…"
		get_tree().change_scene_to_file("res://scenes/world/FirstLight.tscn")
	)
	Net.server_error.connect(func (p):
		status.text = "Error: %s" % str(p.get("message", p.get("error")))
	)
	Net.disconnected.connect(func (): status.text = "Disconnected from host.")

func _on_link_pressed() -> void:
	GameState.display_name = name_edit.text.strip_edges()
	GameState.server_url = url_edit.text.strip_edges()
	status.text = "Connecting to host…"
	Net.connect_to_host(GameState.server_url)
	# hello after a short delay so TCP/WS can open
	await get_tree().create_timer(0.4).timeout
	Net.hello(GameState.display_name, admin_edit.text.strip_edges())

func _on_offline_pressed() -> void:
	## Local preview without server (story UI only)
	status.text = "Offline preview — progress will not persist."
	get_tree().change_scene_to_file("res://scenes/world/FirstLight.tscn")
