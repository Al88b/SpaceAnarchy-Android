package com.al88b.spaceanarchy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowInsets;

/**
 * Runs the game: a thread that updates it 60 times a second, draws the
 * 1280x720 picture scaled to fit the screen (with black bars if the shape
 * differs), and draws the touch controls over it. Also turns touch, keyboard
 * and controller events into Input.
 */
final class GameView extends SurfaceView implements SurfaceHolder.Callback, Runnable {

	private static final String TAG = "SpaceAnarchy";
	private static final long STEP_NS = 1_000_000_000L / Game.FPS;

	private final TouchControls controls = new TouchControls();
	private final Input input = new Input(controls);
	// Created on the game thread, read on the UI thread
	private volatile Audio audio;
	private volatile Game game;

	private Thread thread;
	private volatile boolean running;
	private boolean surfaceReady, resumed;

	// Where the game picture goes on screen
	private volatile float scale = 1f, offsetX, offsetY;

	GameView(Context context) {
		super(context);
		getHolder().addCallback(this);
		setFocusable(true);
		setFocusableInTouchMode(true);
		setKeepScreenOn(true);
	}

	// ---- Lifecycle ----

	void resume() {
		resumed = true;
		if (audio != null)
			audio.resume();
		startThread();
	}

	void pause() {
		resumed = false;
		stopThread();
		input.releaseAll();
		if (game != null)
			game.onAppPause();
		if (audio != null)
			audio.pause();
	}

	void release() {
		stopThread();
		if (game != null)
			game.release();
		else if (audio != null)
			audio.release();
		game = null;
		audio = null;
	}

	@Override
	public void surfaceCreated(SurfaceHolder holder) {
		surfaceReady = true;
		startThread();
	}

	@Override
	public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
		scale = Math.min(width / (float) Game.SCREEN_WIDTH, height / (float) Game.SCREEN_HEIGHT);
		offsetX = (width - Game.SCREEN_WIDTH * scale) / 2f;
		offsetY = (height - Game.SCREEN_HEIGHT * scale) / 2f;
		controls.layout(width, height, getResources().getDisplayMetrics().density, safeInsets());
	}

	@Override
	public void surfaceDestroyed(SurfaceHolder holder) {
		surfaceReady = false;
		stopThread();
	}

	/** The edges to keep the controls clear of: camera cut-outs and gesture areas. */
	private Rect safeInsets() {
		Rect r = new Rect();
		WindowInsets wi = getRootWindowInsets();
		if (wi == null)
			return r;
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			Insets i = wi.getInsetsIgnoringVisibility(
					WindowInsets.Type.displayCutout() | WindowInsets.Type.mandatorySystemGestures());
			r.set(i.left, i.top, i.right, i.bottom);
		} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			Insets i = wi.getMandatorySystemGestureInsets();
			r.set(i.left, i.top, i.right, i.bottom);
			DisplayCutout dc = wi.getDisplayCutout();
			if (dc != null) {
				r.left = Math.max(r.left, dc.getSafeInsetLeft());
				r.right = Math.max(r.right, dc.getSafeInsetRight());
				r.bottom = Math.max(r.bottom, dc.getSafeInsetBottom());
			}
		} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			DisplayCutout dc = wi.getDisplayCutout();
			if (dc != null)
				r.set(dc.getSafeInsetLeft(), dc.getSafeInsetTop(), dc.getSafeInsetRight(), dc.getSafeInsetBottom());
		}
		return r;
	}

	private synchronized void startThread() {
		if (!resumed || !surfaceReady || running)
			return;
		running = true;
		thread = new Thread(this, "SpaceAnarchy game");
		thread.start();
	}

	private void stopThread() {
		Thread t;
		synchronized (this) {
			running = false;
			t = thread;
			thread = null;
		}
		if (t != null && t != Thread.currentThread()) {
			try {
				t.join(2000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	// ---- The game loop ----

	@Override
	public void run() {
		if (game == null) {
			// Loading the pictures and sounds takes a moment, so do it here
			// rather than on the UI thread
			audio = new Audio(getContext());
			game = new Game(getContext(), input, audio);
			if (!resumed)
				audio.pause();
		}

		long last = System.nanoTime();
		long behind = 0;

		while (running) {
			long now = System.nanoTime();
			behind += now - last;
			last = now;
			// After a long stall (or a debugger pause), don't race to catch up
			if (behind > STEP_NS * 6)
				behind = STEP_NS * 6;

			while (behind >= STEP_NS) {
				game.update();
				behind -= STEP_NS;
			}

			render();

			// lockHardwareCanvas waits for the display, but sleep a little
			// if it doesn't, so the loop doesn't spin
			long spare = STEP_NS - behind - (System.nanoTime() - now);
			if (spare > 2_000_000L) {
				try {
					Thread.sleep(spare / 2_000_000L);
				} catch (InterruptedException e) {
					return;
				}
			}
		}
	}

	private void render() {
		SurfaceHolder holder = getHolder();
		Canvas c = null;
		try {
			c = holder.lockHardwareCanvas();
			if (c == null)
				return;
			c.drawColor(Color.BLACK);

			c.save();
			c.translate(offsetX, offsetY);
			c.scale(scale, scale);
			c.clipRect(0, 0, Game.SCREEN_WIDTH, Game.SCREEN_HEIGHT);
			game.draw(c);
			c.restore();

			controls.draw(c, game.controlMode());
		} catch (IllegalStateException | IllegalArgumentException e) {
			// The surface went away mid-frame
			Log.d(TAG, "Frame skipped", e);
		} finally {
			if (c != null) {
				try {
					holder.unlockCanvasAndPost(c);
				} catch (IllegalStateException ignored) {
				}
			}
		}
	}

	// ---- Input ----

	@Override
	public boolean onTouchEvent(MotionEvent e) {
		Game g = game;
		int mode = g != null ? g.controlMode() : TouchControls.MODE_MENU;
		controls.onTouchEvent(e, mode);

		int action = e.getActionMasked();
		if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
			int i = e.getActionIndex();
			float x = (e.getX(i) - offsetX) / scale;
			float y = (e.getY(i) - offsetY) / scale;
			input.taps.add(new float[]{x, y});
			if (action == MotionEvent.ACTION_DOWN)
				performClick();
		}
		return true;
	}

	@Override
	public boolean performClick() {
		return super.performClick();
	}

	/** Keyboard and controller buttons. Returns false for keys the game doesn't use. */
	boolean handleKey(KeyEvent e) {
		int code = e.getKeyCode();
		boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
		boolean firstPress = down && e.getRepeatCount() == 0;

		switch (code) {
			case KeyEvent.KEYCODE_DPAD_UP:
				input.keyUp = down;
				break;
			case KeyEvent.KEYCODE_DPAD_DOWN:
				input.keyDown = down;
				break;
			case KeyEvent.KEYCODE_DPAD_LEFT:
				input.keyLeft = down;
				break;
			case KeyEvent.KEYCODE_DPAD_RIGHT:
				input.keyRight = down;
				break;

			case KeyEvent.KEYCODE_CTRL_LEFT:
			case KeyEvent.KEYCODE_BUTTON_A:
			case KeyEvent.KEYCODE_BUTTON_R2:
				input.keyFire = down;
				break;
			case KeyEvent.KEYCODE_SPACE:
				// Fire, and a space in the high score name
				input.keyFire = down;
				if (firstPress)
					input.typed.add(' ');
				break;

			case KeyEvent.KEYCODE_BUTTON_START:
				input.keyConfirm = down;
				break;
			case KeyEvent.KEYCODE_ENTER:
			case KeyEvent.KEYCODE_NUMPAD_ENTER:
			case KeyEvent.KEYCODE_DPAD_CENTER:
				if (firstPress)
					input.enter.set(true);
				break;
			case KeyEvent.KEYCODE_DEL:
				if (firstPress)
					input.backspace.set(true);
				break;

			default:
				int ch = e.getUnicodeChar();
				if (ch > ' ' && ch < 127 && !e.isCtrlPressed()) {
					if (firstPress)
						input.typed.add((char) ch);
					break;
				}
				return false; // volume, back, etc. go to the system
		}

		// A keyboard or controller is in use: hide the touch controls
		controls.visible = false;
		return true;
	}

	/** Controller sticks, hat switch and triggers. */
	boolean handleMotion(MotionEvent e) {
		if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK
				|| e.getAction() != MotionEvent.ACTION_MOVE)
			return false;

		input.axisX = e.getAxisValue(MotionEvent.AXIS_X);
		input.axisY = e.getAxisValue(MotionEvent.AXIS_Y);
		input.hatX = e.getAxisValue(MotionEvent.AXIS_HAT_X);
		input.hatY = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
		input.rightTrigger = Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER),
				e.getAxisValue(MotionEvent.AXIS_GAS));

		if (Math.abs(input.axisX) > Input.DEADZONE || Math.abs(input.axisY) > Input.DEADZONE
				|| input.hatX != 0 || input.hatY != 0 || input.rightTrigger > Input.DEADZONE)
			controls.visible = false;
		return true;
	}
}
