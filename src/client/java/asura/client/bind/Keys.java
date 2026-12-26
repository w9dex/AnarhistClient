package asura.client.bind;

import com.mojang.blaze3d.platform.InputConstants;

/** Key codes resolved by their stable vanilla names, so no numbers are hardcoded. */
public final class Keys {
	public static final int UNKNOWN = -1;

	public static final int MOUSE_LEFT = code("key.mouse.left");
	public static final int MOUSE_RIGHT = code("key.mouse.right");
	public static final int MOUSE_MIDDLE = code("key.mouse.middle");

	public static final int ESCAPE = kb("escape");
	public static final int ENTER = kb("enter");
	public static final int KEYPAD_ENTER = kb("keypad.enter");
	public static final int BACKSPACE = kb("backspace");
	public static final int DELETE = kb("delete");
	public static final int SPACE = kb("space");
	public static final int MINUS = kb("minus");
	public static final int PERIOD = kb("period");

	private Keys() {
	}

	public static int kb(String name) {
		return code("key.keyboard." + name);
	}

	private static int code(String name) {
		try {
			return InputConstants.getKey(name).getValue();
		} catch (IllegalArgumentException e) {
			return UNKNOWN;
		}
	}
}
