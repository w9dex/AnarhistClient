package asura.client.bind;

import asura.client.config.ConfigManager;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Locale;

public final class Bind {
	public enum Mode {
		TOGGLE("Toggle"),
		HOLD("Hold");

		public final String label;

		Mode(String label) {
			this.label = label;
		}
	}

	private int key = Keys.UNKNOWN;
	private boolean mouse;
	private Mode mode = Mode.TOGGLE;
	private transient boolean heldActive;
	public transient float listenAnim;
	public transient float modeAnim;
	public transient float bindHover;
	public transient float modeHover;

	public boolean isUnbound() {
		return key < 0;
	}

	public int key() {
		return key;
	}

	public boolean isMouse() {
		return mouse;
	}

	public Mode mode() {
		return mode;
	}

	public boolean isHeldActive() {
		return heldActive;
	}

	public void setHeldActive(boolean heldActive) {
		this.heldActive = heldActive;
	}

	public void setKeyboard(int keyCode) {
		if (keyCode < 0 || keyCode == InputConstants.UNKNOWN.getValue()) {
			clear();
			return;
		}
		if (this.mouse || this.key != keyCode) {
			this.key = keyCode;
			this.mouse = false;
			this.heldActive = false;
			ConfigManager.markDirty();
		}
	}

	public void setMouse(int button) {
		if (button < 0) {
			clear();
			return;
		}
		if (!this.mouse || this.key != button) {
			this.key = button;
			this.mouse = true;
			this.heldActive = false;
			ConfigManager.markDirty();
		}
	}

	public void setMode(Mode mode) {
		if (mode != null && this.mode != mode) {
			this.mode = mode;
			this.heldActive = false;
			ConfigManager.markDirty();
		}
	}

	public void snapAnims() {
		this.modeAnim = mode == Mode.HOLD ? 1f : 0f;
	}

	public void cycleMode() {
		setMode(mode == Mode.TOGGLE ? Mode.HOLD : Mode.TOGGLE);
	}

	public void clear() {
		if (!isUnbound() || mouse || heldActive) {
			this.key = Keys.UNKNOWN;
			this.mouse = false;
			this.heldActive = false;
			ConfigManager.markDirty();
		}
	}

	public boolean matchesKeyboard(int keyCode) {
		return !mouse && !isUnbound() && key == keyCode;
	}

	public boolean matchesMouse(int button) {
		return mouse && !isUnbound() && key == button;
	}

	public String label() {
		if (isUnbound()) {
			return "None";
		}
		if (mouse) {
			if (key == Keys.MOUSE_LEFT) {
				return "LMB";
			}
			if (key == Keys.MOUSE_RIGHT) {
				return "RMB";
			}
			if (key == Keys.MOUSE_MIDDLE) {
				return "MMB";
			}
			String name = InputConstants.Type.MOUSE.getOrCreate(key).getName();
			return "M" + name.substring(name.lastIndexOf('.') + 1);
		}
		return keyboardName(key);
	}

	public String serializeKey() {
		if (isUnbound()) {
			return "none";
		}
		InputConstants.Type type = mouse ? InputConstants.Type.MOUSE : InputConstants.Type.KEYBOARD;
		return type.getOrCreate(key).getName();
	}

	public void deserializeKey(String raw) {
		if (raw == null || raw.isBlank() || raw.equalsIgnoreCase("none")) {
			clear();
			return;
		}
		String trimmed = raw.trim();
		try {
			InputConstants.Key mcKey = InputConstants.getKey(trimmed);
			if (mcKey == InputConstants.UNKNOWN || mcKey.getValue() < 0) {
				clear();
			} else if (mcKey.getType() == InputConstants.Type.MOUSE) {
				setMouse(mcKey.getValue());
			} else if (mcKey.getType() == InputConstants.Type.KEYBOARD) {
				setKeyboard(mcKey.getValue());
			} else {
				clear();
			}
			return;
		} catch (IllegalArgumentException ignored) {
		}
		try {
			InputConstants.Key mcKey = InputConstants.getKey("key.keyboard." + trimmed.toLowerCase(Locale.ROOT));
			if (mcKey != InputConstants.UNKNOWN && mcKey.getValue() >= 0) {
				setKeyboard(mcKey.getValue());
				return;
			}
		} catch (IllegalArgumentException ignored) {
		}
		clear();
	}

	private static String keyboardName(int key) {
		String name = InputConstants.Type.KEYBOARD.getOrCreate(key).getName().replace("key.keyboard.", "");
		if (name.startsWith("keypad.") && !name.equals("keypad.enter")) {
			return "Num" + name.substring(7);
		}
		return switch (name) {
			case "space" -> "Space";
			case "tab" -> "Tab";
			case "enter", "keypad.enter" -> "Enter";
			case "backspace" -> "Back";
			case "delete" -> "Del";
			case "insert" -> "Ins";
			case "home" -> "Home";
			case "end" -> "End";
			case "page.up" -> "PgUp";
			case "page.down" -> "PgDn";
			case "caps.lock" -> "Caps";
			case "left.shift" -> "LShift";
			case "right.shift" -> "RShift";
			case "left.control" -> "LCtrl";
			case "right.control" -> "RCtrl";
			case "left.alt" -> "LAlt";
			case "right.alt" -> "RAlt";
			case "left.win" -> "LSuper";
			case "right.win" -> "RSuper";
			case "up" -> "Up";
			case "down" -> "Down";
			case "left" -> "Left";
			case "right" -> "Right";
			case "grave.accent" -> "`";
			case "minus" -> "-";
			case "equal" -> "=";
			case "left.bracket" -> "[";
			case "right.bracket" -> "]";
			case "backslash" -> "\\";
			case "semicolon" -> ";";
			case "apostrophe" -> "'";
			case "comma" -> ",";
			case "period" -> ".";
			case "slash" -> "/";
			default -> name.toUpperCase(Locale.ROOT);
		};
	}
}
