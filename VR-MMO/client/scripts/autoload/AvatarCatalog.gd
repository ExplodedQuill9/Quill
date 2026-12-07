extends Node

## Loads avatar forms/parts from exported core pack (and runtime snapshot later).
## "Be anything" = pick a form + fill slots + morphs + colors anytime.

var forms: Dictionary = {}
var parts: Dictionary = {}

func _ready() -> void:
	_load_dir("res://../content/packs/core/avatars")
	# Godot exports may not see ../content — also mirror under resources
	_load_dir("res://resources/avatars")

func _load_dir(path: String) -> void:
	var dir := DirAccess.open(path)
	if dir == null:
		return
	dir.list_dir_begin()
	var file := dir.get_next()
	while file != "":
		if file.ends_with(".json"):
			var txt := FileAccess.get_file_as_string(path.path_join(file))
			var data = JSON.parse_string(txt)
			if typeof(data) == TYPE_DICTIONARY:
				var id := str(data.get("id", ""))
				var kind := str(data.get("kind", ""))
				if kind == "avatar_form":
					forms[id] = data
				elif kind == "avatar_part":
					parts[id] = data
		file = dir.get_next()

func parts_for_slot(slot: String) -> Array:
	var out: Array = []
	for id in parts:
		if str(parts[id].get("slot", "")) == slot:
			out.append(parts[id])
	return out

func apply_form_defaults(form_id: String, appearance: Dictionary) -> Dictionary:
	if not forms.has(form_id):
		return appearance
	var form: Dictionary = forms[form_id]
	appearance["formId"] = form_id
	var defaults: Dictionary = form.get("defaultParts", {})
	var p: Dictionary = appearance.get("parts", {})
	for k in defaults:
		p[k] = defaults[k]
	appearance["parts"] = p
	return appearance
