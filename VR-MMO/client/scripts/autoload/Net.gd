extends Node

## WebSocket client to the authoritative host.
## Clients never delete/override existence — server enforces add-only.

signal connected
signal disconnected
signal welcome(rules: Dictionary)
signal hello_ok(payload: Dictionary)
signal world_snapshot(payload: Dictionary)
signal quest_update(payload: Dictionary)
signal avatar_saved(payload: Dictionary)
signal server_error(payload: Dictionary)
signal existence_added(record: Dictionary)

var _ws: WebSocketPeer = WebSocketPeer.new()
var _active: bool = false

func _process(_delta: float) -> void:
	if not _active:
		return
	_ws.poll()
	var state := _ws.get_ready_state()
	if state == WebSocketPeer.STATE_OPEN:
		while _ws.get_available_packet_count() > 0:
			var raw := _ws.get_packet().get_string_from_utf8()
			_handle(raw)
	elif state == WebSocketPeer.STATE_CLOSED:
		_active = false
		disconnected.emit()

func connect_to_host(url: String = "") -> void:
	if url != "":
		GameState.server_url = url
	var err := _ws.connect_to_url(GameState.server_url)
	if err != OK:
		push_error("Failed to connect: %s" % error_string(err))
		return
	_active = true

func send_msg(payload: Dictionary) -> void:
	if _ws.get_ready_state() != WebSocketPeer.STATE_OPEN:
		return
	_ws.send_text(JSON.stringify(payload))

func hello(display_name: String, admin_key: String = "") -> void:
	var msg := {"type": "hello", "displayName": display_name}
	if admin_key != "":
		msg["adminKey"] = admin_key
	send_msg(msg)

func save_avatar(appearance: Dictionary) -> void:
	send_msg({"type": "avatar.save", "appearance": appearance})

func quest_event(quest_id: String, event: String) -> void:
	send_msg({"type": "quest.event", "questId": quest_id, "event": event})

func propose_content(kind: String, id: String, data: Dictionary) -> void:
	## Add-only. If id exists, server rejects. Cannot delete others' work.
	send_msg({"type": "content.propose", "kind": kind, "id": id, "data": data})

func admin_unpublish(id: String, reason: String) -> void:
	send_msg({"type": "admin.unpublish", "id": id, "reason": reason})

func _handle(raw: String) -> void:
	var data = JSON.parse_string(raw)
	if typeof(data) != TYPE_DICTIONARY:
		return
	var t: String = str(data.get("type", ""))
	match t:
		"welcome":
			welcome.emit(data.get("rules", {}))
			connected.emit()
		"hello.ok":
			var session: Dictionary = data.get("session", {})
			GameState.account_id = str(session.get("accountId", ""))
			GameState.caps = session.get("caps", [])
			GameState.apply_player_payload(data.get("player", {}))
			hello_ok.emit(data)
		"world.snapshot":
			world_snapshot.emit(data)
		"quest.update":
			GameState.apply_player_payload(data.get("player", {}))
			quest_update.emit(data)
		"avatar.saved":
			GameState.appearance = data.get("appearance", GameState.appearance)
			GameState.appearance_changed.emit()
			avatar_saved.emit(data)
		"existence.added":
			existence_added.emit(data.get("record", {}))
		"error":
			server_error.emit(data)
			push_warning("Server: %s — %s" % [data.get("error"), data.get("message", "")])
