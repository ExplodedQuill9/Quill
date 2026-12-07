extends Control

## Full character customization anytime (safe zones / mirror).
## Forms + slots + morphs + colors — RPO-style breadth in foundation form.

signal closed

@onready var form_option: OptionButton = %FormOption
@onready var name_edit: LineEdit = %NameEdit
@onready var height_slider: HSlider = %HeightSlider
@onready var build_slider: HSlider = %BuildSlider
@onready var primary_picker: ColorPickerButton = %PrimaryColor
@onready var accent_picker: ColorPickerButton = %AccentColor
@onready var horns_check: CheckButton = %HornsCheck
@onready var wings_check: CheckButton = %WingsCheck
@onready var tail_check: CheckButton = %TailCheck
@onready var preview_viewport: SubViewport = %PreviewSubViewport
@onready var status_label: Label = %StatusLabel

var _preview_body: AvatarBody
var _draft: Dictionary = {}

func _ready() -> void:
	_draft = GameState.appearance.duplicate(true)
	_preview_body = AvatarBody.new()
	var root := Node3D.new()
	root.name = "Root"
	_preview_body.add_child(root)
	preview_viewport.add_child(_preview_body)
	_fill_forms()
	_sync_controls_from_draft()
	_preview_body.rebuild(_draft)

func _fill_forms() -> void:
	form_option.clear()
	var i := 0
	for id in AvatarCatalog.forms.keys():
		form_option.add_item(str(AvatarCatalog.forms[id].get("name", id)), i)
		form_option.set_item_metadata(i, id)
		if id == str(_draft.get("formId", "")):
			form_option.select(i)
		i += 1

func _sync_controls_from_draft() -> void:
	name_edit.text = str(_draft.get("displayName", "Wanderer"))
	var morphs: Dictionary = _draft.get("morphs", {})
	height_slider.value = float(morphs.get("height", 0.5))
	build_slider.value = float(morphs.get("build", 0.45))
	var colors: Dictionary = _draft.get("colors", {})
	primary_picker.color = Color.html(str(colors.get("primary", "#7ec8e3")))
	accent_picker.color = Color.html(str(colors.get("accent", "#ff4d6d")))
	var parts: Dictionary = _draft.get("parts", {})
	horns_check.button_pressed = parts.has("horns") and str(parts["horns"]) != ""
	wings_check.button_pressed = parts.has("wings") and str(parts["wings"]) != ""
	tail_check.button_pressed = parts.has("tail") and str(parts["tail"]) != ""

func _apply_controls_to_draft() -> void:
	_draft["displayName"] = name_edit.text.strip_edges()
	var morphs: Dictionary = _draft.get("morphs", {})
	morphs["height"] = height_slider.value
	morphs["build"] = build_slider.value
	_draft["morphs"] = morphs
	var colors: Dictionary = _draft.get("colors", {})
	colors["primary"] = "#" + primary_picker.color.to_html(false)
	colors["accent"] = "#" + accent_picker.color.to_html(false)
	_draft["colors"] = colors
	var parts: Dictionary = _draft.get("parts", {})
	parts["horns"] = "part_horns_curve_01" if horns_check.button_pressed else ""
	parts["wings"] = "part_wings_light_01" if wings_check.button_pressed else ""
	parts["tail"] = "part_tail_fox_01" if tail_check.button_pressed else ""
	_draft["parts"] = parts
	var sel := form_option.get_selected()
	if sel >= 0:
		var form_id: String = str(form_option.get_item_metadata(sel))
		_draft = AvatarCatalog.apply_form_defaults(form_id, _draft)
		# re-apply toggles after form defaults
		parts = _draft.get("parts", {})
		parts["horns"] = "part_horns_curve_01" if horns_check.button_pressed else ""
		parts["wings"] = "part_wings_light_01" if wings_check.button_pressed else ""
		parts["tail"] = "part_tail_fox_01" if tail_check.button_pressed else ""
		_draft["parts"] = parts

func _on_any_changed(_v: Variant = null) -> void:
	_apply_controls_to_draft()
	_preview_body.rebuild(_draft)

func _on_save_pressed() -> void:
	_apply_controls_to_draft()
	GameState.appearance = _draft.duplicate(true)
	GameState.appearance_changed.emit()
	Net.save_avatar(GameState.appearance)
	status_label.text = "Saved — you can change again anytime."
	closed.emit()

func _on_close_pressed() -> void:
	closed.emit()
