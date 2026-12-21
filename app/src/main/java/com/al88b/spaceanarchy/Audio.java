package com.al88b.spaceanarchy;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;
import android.util.Log;

import java.io.IOException;

/**
 * Sound effects and music, the Android equivalent of the PC version's
 * SDL_mixer code.
 *
 * Effects play on up to 8 voices at once. Like SDL_mixer's channels, some
 * effects have a voice of their own (the player's gun, the aliens' guns and
 * the points pickup), so a new shot cuts off the previous one instead of
 * piling up; the rest play on any free voice.
 */
final class Audio {

	private static final String TAG = "SpaceAnarchy";

	// Voices, as in the PC version
	static final int CH_ANY = -1;
	static final int CH_PLAYER = 0;
	static final int CH_ALIEN_FIRE = 1;
	static final int CH_POINTS = 2;

	// Sound effects
	static final int SND_PLAYER_FIRE = 0;
	static final int SND_ALIEN_FIRE = 1;
	static final int SND_PLAYER_DIE = 2;
	static final int SND_ALIEN_DIE = 3;
	static final int SND_POINTS = 4;
	static final int SND_DESTROY_ENEMIES = 5;
	static final int SND_TRUMP_HEY = 6;
	static final int SND_CHARLES_HEY = 7;
	static final int SND_EPSTEIN_GROWL = 8;
	static final int SND_BUSH_HEY = 9;
	static final int SND_RM_HEY = 10;
	static final int SND_GET_TONY = 11;

	private static final String[] SOUND_FILES = {
			"sounds/334227__jradcoolness__laser.ogg",
			"sounds/196914__dpoggioli__laser-gun.ogg",
			"sounds/245372__quaker540__hq-explosion.ogg",
			"sounds/10_Guage_Shotgun-SoundBible.com-74120584.ogg",
			"sounds/powerUpSound.ogg",
			"sounds/DestroyEnemies.ogg",
			"sounds/TrumpHey.ogg",
			"sounds/CharlesHey.ogg",
			"sounds/EpsteinGrowl.ogg",
			"sounds/BushHey.ogg",
			"sounds/rmhey.ogg",
			"sounds/GetTony.ogg",
	};

	// Music tracks
	static final int MUS_NONE = -1;
	static final int MUS_GAME = 0;
	static final int MUS_HIGHSCORE = 1;
	static final int MUS_BOSS = 2;

	private static final String[] MUSIC_FILES = {
			"music/spaceAnarchy2.ogg",
			"music/highScoreMusic.ogg",
			"music/TonyMusic.mp3",
	};

	private final SoundPool pool;
	private final int[] soundIds = new int[SOUND_FILES.length];
	private final int[] channelStream = new int[3];

	private final MediaPlayer[] music = new MediaPlayer[MUSIC_FILES.length];
	private int currentMusic = MUS_NONE;
	private boolean appPaused;

	Audio(Context context) {
		AudioAttributes attrs = new AudioAttributes.Builder()
				.setUsage(AudioAttributes.USAGE_GAME)
				.setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
				.build();
		pool = new SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build();

		for (int i = 0; i < SOUND_FILES.length; i++) {
			try (AssetFileDescriptor fd = context.getAssets().openFd(SOUND_FILES[i])) {
				soundIds[i] = pool.load(fd, 1);
			} catch (IOException e) {
				Log.w(TAG, "Couldn't load " + SOUND_FILES[i], e);
			}
		}

		AudioAttributes musicAttrs = new AudioAttributes.Builder()
				.setUsage(AudioAttributes.USAGE_GAME)
				.setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
				.build();
		for (int i = 0; i < MUSIC_FILES.length; i++) {
			try (AssetFileDescriptor fd = context.getAssets().openFd(MUSIC_FILES[i])) {
				MediaPlayer mp = new MediaPlayer();
				mp.setAudioAttributes(musicAttrs);
				mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
				mp.setLooping(true);
				mp.prepare();
				music[i] = mp;
			} catch (IOException | RuntimeException e) {
				Log.w(TAG, "Couldn't load " + MUSIC_FILES[i], e);
			}
		}
	}

	void playSound(int id, int channel) {
		int sound = soundIds[id];
		if (sound == 0)
			return;
		if (channel >= 0 && channelStream[channel] != 0)
			pool.stop(channelStream[channel]);
		int stream = pool.play(sound, 1f, 1f, 1, 0, 1f);
		if (channel >= 0)
			channelStream[channel] = stream;
	}

	/** Switches to a music track, starting it from the beginning, as Mix_PlayMusic does. */
	void setMusic(int track) {
		if (track == currentMusic)
			return;
		MediaPlayer old = currentMusic >= 0 ? music[currentMusic] : null;
		if (old != null) {
			try {
				old.pause();
				old.seekTo(0);
			} catch (IllegalStateException ignored) {
			}
		}
		currentMusic = track;
		MediaPlayer mp = track >= 0 ? music[track] : null;
		if (mp != null && !appPaused) {
			try {
				mp.start();
			} catch (IllegalStateException ignored) {
			}
		}
	}

	/** The app went into the background: silence everything. */
	void pause() {
		appPaused = true;
		pool.autoPause();
		MediaPlayer mp = currentMusic >= 0 ? music[currentMusic] : null;
		if (mp != null) {
			try {
				mp.pause();
			} catch (IllegalStateException ignored) {
			}
		}
	}

	/** The app came back: carry on where the music left off. */
	void resume() {
		appPaused = false;
		pool.autoResume();
		MediaPlayer mp = currentMusic >= 0 ? music[currentMusic] : null;
		if (mp != null) {
			try {
				mp.start();
			} catch (IllegalStateException ignored) {
			}
		}
	}

	void release() {
		pool.release();
		for (MediaPlayer mp : music) {
			if (mp != null)
				mp.release();
		}
	}
}
