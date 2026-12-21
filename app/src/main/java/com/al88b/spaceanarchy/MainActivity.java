package com.al88b.spaceanarchy;

import android.app.Activity;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** The one screen of the app: the game, full screen, with the system bars hidden. */
public final class MainActivity extends Activity {

	private GameView view;

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		Window w = getWindow();
		w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			w.getAttributes().layoutInDisplayCutoutMode =
					WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
		} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			w.getAttributes().layoutInDisplayCutoutMode =
					WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
		}

		// The volume buttons change the game's volume
		setVolumeControlStream(AudioManager.STREAM_MUSIC);

		view = new GameView(this);
		setContentView(view);
		hideSystemBars();
	}

	@Override
	protected void onResume() {
		super.onResume();
		hideSystemBars();
		view.resume();
	}

	@Override
	protected void onPause() {
		view.pause();
		super.onPause();
	}

	@Override
	protected void onDestroy() {
		view.release();
		super.onDestroy();
	}

	@Override
	public void onWindowFocusChanged(boolean hasFocus) {
		super.onWindowFocusChanged(hasFocus);
		if (hasFocus)
			hideSystemBars();
	}

	@Override
	public boolean dispatchKeyEvent(KeyEvent event) {
		if (view.handleKey(event))
			return true;
		return super.dispatchKeyEvent(event);
	}

	@Override
	public boolean dispatchGenericMotionEvent(MotionEvent event) {
		if (view.handleMotion(event))
			return true;
		return super.dispatchGenericMotionEvent(event);
	}

	/** Full screen: the status and navigation bars come back with a swipe from the edge. */
	@SuppressWarnings("deprecation")
	private void hideSystemBars() {
		Window w = getWindow();
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			w.setDecorFitsSystemWindows(false);
			WindowInsetsController c = w.getInsetsController();
			if (c != null) {
				c.hide(WindowInsets.Type.systemBars());
				c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
			}
		} else {
			w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
					| View.SYSTEM_UI_FLAG_FULLSCREEN
					| View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
					| View.SYSTEM_UI_FLAG_LAYOUT_STABLE
					| View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
					| View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
		}
	}
}
