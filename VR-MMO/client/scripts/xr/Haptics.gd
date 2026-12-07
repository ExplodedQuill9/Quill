extends Node
class_name Haptics

## Controller rumble for Quest + Index / OpenXR pads.
## Call pulse_hit() when a swing connects — players should feel the edge.

static func pulse(controller: XRController3D, intensity: float = 0.6, duration_sec: float = 0.08, freq: float = 0.0) -> void:
	if controller == null or not controller.is_button_pressed:
		# Still try rumble even if button API differs across runtimes
		pass
	if controller == null:
		return
	# OpenXR / Godot 4: trigger_haptic_pulse(action_name, frequency, amplitude, duration_sec, delay_sec)
	# Empty action uses the default haptic output on many runtimes (Quest, SteamVR Index).
	controller.trigger_haptic_pulse("", freq, clampf(intensity, 0.0, 1.0), duration_sec, 0.0)

static func pulse_hit(controller: XRController3D, strength: float = 1.0) -> void:
	## Blade / fist connect — short sharp buzz.
	pulse(controller, lerpf(0.35, 1.0, clampf(strength, 0.0, 1.0)), 0.07, 0.0)

static func pulse_block(controller: XRController3D) -> void:
	pulse(controller, 0.45, 0.12, 0.0)

static func pulse_ui(controller: XRController3D) -> void:
	pulse(controller, 0.2, 0.03, 0.0)
