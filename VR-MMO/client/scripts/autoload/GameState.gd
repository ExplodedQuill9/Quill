extends Node

## Shared client state: appearance, quests, zone, host URL.

signal appearance_changed
signal quest_changed
signal zone_changed

var server_url: String = "ws://127.0.0.1:8787"
var display_name: String = "Wanderer"
var account_id: String = ""
var caps: Array = []
var zone_id: String = "zone_first_light"
var quest_flags: Dictionary = {}
var inventory: Array = []

var appearance: Dictionary = {
	"formId": "form_humanoid_anime",
	"displayName": "Wanderer",
	"morphs": {"height": 0.5, "build": 0.45, "face_soft": 0.6, "leg_length": 0.5},
	"colors": {
		"primary": "#7ec8e3",
		"secondary": "#1b1f3b",
		"accent": "#ff4d6d",
		"emission": "#5ce1ff",
		"pattern": "#f4f0ff",
	},
	"parts": {
		"head": "part_head_anime_01",
		"hair": "part_hair_flow_01",
		"eyes": "part_eyes_bright_01",
		"torso": "part_torso_base_01",
		"arms": "part_arms_base_01",
		"legs": "part_legs_base_01",
		"outfit": "outfit_starter_coat_01",
	},
	"gear": {"outfit": "outfit_starter_coat_01", "weapon": ""},
	"scale": 1.0,
}

func is_host_operator() -> bool:
	return caps.has("host.admin") or caps.has("world.delete")

func apply_player_payload(player: Dictionary) -> void:
	if player.has("appearance"):
		appearance = player["appearance"]
		appearance_changed.emit()
	if player.has("questFlags"):
		quest_flags = player["questFlags"]
		quest_changed.emit()
	if player.has("inventory"):
		inventory = player["inventory"]
	if player.has("zoneId"):
		zone_id = player["zoneId"]
		zone_changed.emit()
