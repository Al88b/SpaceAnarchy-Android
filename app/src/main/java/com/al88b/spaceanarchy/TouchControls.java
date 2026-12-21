package com.al88b.spaceanarchy;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;

/**
 * The on-screen control pad for phones and tablets: an eight-way D-pad in
 * the bottom-left corner and a FIRE button in the bottom-right, drawn
 * see-through over the game. Several fingers work at once, so you can move
 * and fire together, and sliding a thumb around the D-pad changes direction
 * without lifting it.
 *
 * The controls hide themselves when a keyboard or controller is used and come
 * back as soon as the screen is touched.
 */
final class TouchControls {

	/** No controls: the high score name screen, which has its own keyboard. */
	static final int MODE_NONE = 0;
	/** Title and high score screens: FIRE starts a game, and so does a tap anywhere. */
	static final int MODE_MENU = 1;
	/** Playing: D-pad and FIRE. */
	static final int MODE_PLAY = 2;

	volatile boolean up, down, left, right, fire;

	/** False after keyboard or controller input; true again on the next touch. */
	volatile boolean visible = true;

	// Layout in screen pixels, worked out in layout()
	private float padCx, padCy, padSize;
	private float fireCx, fireCy, fireR;
	private boolean laidOut;

	private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path arrow = new Path();
	private final RectF arm = new RectF();

	TouchControls() {
		edge.setStyle(Paint.Style.STROKE);
		label.setTextAlign(Paint.Align.CENTER);
		label.setFakeBoldText(true);
	}

	/**
	 * Places the controls for a screen of the given size. safe is the part of
	 * the screen clear of camera cut-outs and the system gesture areas.
	 */
	void layout(int width, int height, float density, Rect safe) {
		float margin = 20 * density;
		padSize = Math.min(190 * density, height * 0.48f);
		fireR = Math.min(56 * density, height * 0.15f);

		padCx = safe.left + margin + padSize / 2;
		padCy = height - safe.bottom - margin - padSize / 2;
		fireCx = width - safe.right - margin - fireR * 1.15f;
		fireCy = padCy;

		edge.setStrokeWidth(Math.max(2, 2 * density));
		label.setTextSize(fireR * 0.42f);
		laidOut = true;
	}

	void releaseAll() {
		up = down = left = right = fire = false;
	}

	/** Works out what is pressed from every finger touching the screen. */
	void onTouchEvent(MotionEvent e, int mode) {
		visible = true;

		boolean u = false, d = false, l = false, r = false, f = false;
		int action = e.getActionMasked();

		if (action != MotionEvent.ACTION_CANCEL && laidOut) {
			int lifting = (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
					? e.getActionIndex() : -1;

			for (int i = 0; i < e.getPointerCount(); i++) {
				if (i == lifting)
					continue;
				float x = e.getX(i), y = e.getY(i);

				if (mode == MODE_MENU) {
					// Any finger anywhere is FIRE on the menus
					f = true;
					continue;
				}
				if (mode != MODE_PLAY)
					continue;

				float fx = x - fireCx, fy = y - fireCy;
				if (fx * fx + fy * fy <= (fireR * 1.4f) * (fireR * 1.4f)) {
					f = true;
					continue;
				}

				// D-pad: generous touch area, a small dead spot in the middle,
				// and eight directions, each 45 degrees wide with diagonals
				// between the arrows
				float px = x - padCx, py = y - padCy;
				float dist = (float) Math.hypot(px, py);
				if (dist <= padSize * 0.85f && dist >= padSize * 0.12f) {
					double ang = Math.toDegrees(Math.atan2(py, px)); // 0 = right, 90 = down
					if (ang > -67.5 && ang < 67.5)
						r = true;
					if (ang > 22.5 && ang < 157.5)
						d = true;
					if (ang > 112.5 || ang < -112.5)
						l = true;
					if (ang > -157.5 && ang < -22.5)
						u = true;
				}
			}
		}

		up = u;
		down = d;
		left = l;
		right = r;
		fire = f;
	}

	void draw(Canvas c, int mode) {
		if (!visible || !laidOut || mode == MODE_NONE)
			return;

		if (mode == MODE_PLAY)
			drawPad(c);
		drawFire(c);
	}

	private void drawPad(Canvas c) {
		float a = padSize / 3; // width of each arm of the cross
		float h = padSize / 2;

		// Base of the cross
		setFill(false);
		arm.set(padCx - a / 2, padCy - h, padCx + a / 2, padCy + h);
		c.drawRoundRect(arm, a * 0.2f, a * 0.2f, fill);
		arm.set(padCx - h, padCy - a / 2, padCx + h, padCy + a / 2);
		c.drawRoundRect(arm, a * 0.2f, a * 0.2f, fill);

		// Lit-up arms for the directions being pressed
		setFill(true);
		if (up) {
			arm.set(padCx - a / 2, padCy - h, padCx + a / 2, padCy - a / 2);
			c.drawRoundRect(arm, a * 0.2f, a * 0.2f, fill);
		}
		if (down) {
			arm.set(padCx - a / 2, padCy + a / 2, padCx + a / 2, padCy + h);
			c.drawRoundRect(arm, a * 0.2f, a * 0.2f, fill);
		}
		if (left) {
			arm.set(padCx - h, padCy - a / 2, padCx - a / 2, padCy + a / 2);
			c.drawRoundRect(arm, a * 0.2f, a * 0.2f, fill);
		}
		if (right) {
			arm.set(padCx + a / 2, padCy - a / 2, padCx + h, padCy + a / 2);
			c.drawRoundRect(arm, a * 0.2f, a * 0.2f, fill);
		}

		edge.setColor(Color.argb(140, 255, 255, 255));
		arm.set(padCx - a / 2, padCy - h, padCx + a / 2, padCy + h);
		c.drawRoundRect(arm, a * 0.2f, a * 0.2f, edge);
		arm.set(padCx - h, padCy - a / 2, padCx + h, padCy + a / 2);
		c.drawRoundRect(arm, a * 0.2f, a * 0.2f, edge);

		// Arrows
		fill.setColor(Color.argb(200, 255, 255, 255));
		float t = a * 0.28f;          // half the arrow's width
		float tip = h - a * 0.2f;     // distance from the centre to the tip
		float base = tip - t * 1.3f;
		drawArrow(c, padCx, padCy - tip, padCx - t, padCy - base, padCx + t, padCy - base);
		drawArrow(c, padCx, padCy + tip, padCx - t, padCy + base, padCx + t, padCy + base);
		drawArrow(c, padCx - tip, padCy, padCx - base, padCy - t, padCx - base, padCy + t);
		drawArrow(c, padCx + tip, padCy, padCx + base, padCy - t, padCx + base, padCy + t);
	}

	private void drawArrow(Canvas c, float x1, float y1, float x2, float y2, float x3, float y3) {
		arrow.reset();
		arrow.moveTo(x1, y1);
		arrow.lineTo(x2, y2);
		arrow.lineTo(x3, y3);
		arrow.close();
		c.drawPath(arrow, fill);
	}

	private void drawFire(Canvas c) {
		fill.setColor(fire ? Color.argb(170, 255, 60, 60) : Color.argb(90, 255, 60, 60));
		c.drawCircle(fireCx, fireCy, fireR, fill);
		edge.setColor(Color.argb(170, 255, 200, 200));
		c.drawCircle(fireCx, fireCy, fireR, edge);
		label.setColor(Color.argb(230, 255, 255, 255));
		c.drawText("FIRE", fireCx, fireCy + label.getTextSize() * 0.35f, label);
	}

	private void setFill(boolean pressed) {
		fill.setColor(pressed ? Color.argb(130, 128, 255, 128) : Color.argb(70, 255, 255, 255));
	}
}
