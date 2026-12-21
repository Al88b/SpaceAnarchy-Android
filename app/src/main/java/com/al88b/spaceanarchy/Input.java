package com.al88b.spaceanarchy;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Everything the player is pressing, from every input at once: the on-screen
 * D-pad and fire button, a keyboard, and a game controller. Each direction or
 * button counts as pressed if any of them is pressing it, like the PC version.
 *
 * Written from the UI thread (touch, key and motion events) and read from the
 * game thread, so the fields are volatile and one-off events go in queues.
 */
final class Input {

	/** Stick or trigger travel needed to count as pressed (8000 of 32767 on PC). */
	static final float DEADZONE = 8000f / 32767f;

	// Keyboard and controller buttons (arrow keys and the controller's D-pad
	// both arrive as Android's DPAD key codes)
	volatile boolean keyUp, keyDown, keyLeft, keyRight, keyFire, keyConfirm;

	// Controller sticks, hat and trigger, from -1 to 1 (trigger 0 to 1)
	volatile float axisX, axisY, hatX, hatY, rightTrigger;

	final TouchControls touch;

	/** Letters typed on a hardware keyboard, for the high score name. */
	final ConcurrentLinkedQueue<Character> typed = new ConcurrentLinkedQueue<>();

	/** Taps on the screen, in game coordinates (1280x720), for the on-screen keyboard. */
	final ConcurrentLinkedQueue<float[]> taps = new ConcurrentLinkedQueue<>();

	final AtomicBoolean backspace = new AtomicBoolean();
	final AtomicBoolean enter = new AtomicBoolean();

	Input(TouchControls touch) {
		this.touch = touch;
	}

	boolean up() {
		return keyUp || touch.up || hatY < -0.5f || axisY < -DEADZONE;
	}

	boolean down() {
		return keyDown || touch.down || hatY > 0.5f || axisY > DEADZONE;
	}

	boolean left() {
		return keyLeft || touch.left || hatX < -0.5f || axisX < -DEADZONE;
	}

	boolean right() {
		return keyRight || touch.right || hatX > 0.5f || axisX > DEADZONE;
	}

	/** Fire: the FIRE button, Left Ctrl or Space, controller A / Cross, or the right trigger. */
	boolean fire() {
		return keyFire || touch.fire || rightTrigger > DEADZONE;
	}

	/** Confirm the high score name: controller Start (Enter and the OK key also work). */
	boolean confirm() {
		return keyConfirm;
	}

	/** Forget anything held, for example when the app goes into the background. */
	void releaseAll() {
		keyUp = keyDown = keyLeft = keyRight = keyFire = keyConfirm = false;
		axisX = axisY = hatX = hatY = rightTrigger = 0f;
		touch.releaseAll();
	}
}
