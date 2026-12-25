package com.al88b.spaceanarchy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.util.Log;
import android.util.SparseArray;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * Space Anarchy: the game's rules and drawing, ported from the C++/SDL2
 * version (src/FunctionDefinitions.cpp and src/main.cpp in
 * sidescrollingspaceshooter). Names, numbers and timings follow the original
 * so the two play the same.
 *
 * The game always works on a 1280x720 screen and runs its logic 60 times a
 * second; GameView scales the picture to fit the phone.
 */
final class Game {

	private static final String TAG = "SpaceAnarchy";

	// ---- Constants (FunctionDeclarations.h) ----
	static final int SCREEN_WIDTH = 1280;
	static final int SCREEN_HEIGHT = 720;
	static final int FPS = 60;

	private static final int PLAYER_SPEED = 4;
	private static final int PLAYER_BULLET_SPEED = 16;
	private static final int ALIEN_BULLET_SPEED = 8;
	private static final int SIDE_PLAYER = 0;
	private static final int SIDE_ALIEN = 1;
	private static final int GLYPH_HEIGHT = 28;
	private static final int GLYPH_WIDTH = 18;
	private static final int NUM_HIGHSCORES = 8;
	private static final int MAX_SCORE_NAME_LENGTH = 16;

	private static final int TEXT_LEFT = 0;
	private static final int TEXT_CENTER = 1;
	private static final int TEXT_RIGHT = 2;

	// Bat-wing sprite sheets: 480x1200, wings up in the top half and wings
	// down in the bottom half. The head sits 108px higher in the bottom half,
	// so each frame is cut from a different y to keep the head still.
	private static final int BAT_FRAME_W = 480;
	private static final int BAT_FRAME_H = 456;
	private static final int[] BAT_FRAME_Y = {139, 631};
	private static final float BAT_SCALE = 1.5f;      // file pixels per screen pixel
	private static final float BOSS_BAT_SCALE = 1.0f; // the boss is drawn bigger
	private static final int BAT_FLAP_MS = 150;

	// ---- Boss ----
	private static final int BOSS_HEALTH = 60;
	private static final int BOSS_SPEED_X = 3;
	private static final int BOSS_SPEED_Y = 4;

	// ---- Wave timings (ms since the stage started) ----
	private static final int WAVE1_START_MS = 5000;
	private static final int WAVE1_END_MS = 15000;
	private static final int WAVE2_START_MS = WAVE1_END_MS + 5000;  // 20s: Charles
	private static final int WAVE2_END_MS = WAVE2_START_MS + 10000;
	private static final int WAVE3_START_MS = WAVE2_END_MS + 5000;  // 35s: Je
	private static final int WAVE3_END_MS = WAVE3_START_MS + 10000;
	private static final int WAVE4_START_MS = WAVE3_END_MS + 5000;  // 50s: Bush
	private static final int WAVE4_END_MS = WAVE4_START_MS + 10000;
	private static final int WAVE5_START_MS = WAVE4_END_MS + 5000;  // 65s: RM
	private static final int WAVE5_END_MS = WAVE5_START_MS + 10000;
	private static final int WAVE6_START_MS = WAVE5_END_MS + 5000;  // 80s: Paaf
	private static final int WAVE6_END_MS = WAVE6_START_MS + 10000;
	private static final int BOSS_SPAWN_MS = WAVE6_END_MS + 5000;   // 95s

	// The LOSER screen stays up for 7 seconds, with FIRE disabled throughout
	private static final int LOSE_SCREEN_FRAMES = FPS * 7;

	private static final int TITLE_SCROLL_SPEED = 3;
	private static final String TITLE_SCROLL_TEXT =
			"PRESS FIRE TO PLAY!          "
			+ "PROGRAMMING, GRAPHICS AND SOUND BY KRYPTON 85          "
			+ "USE THE D-PAD TO MOVE AND THE FIRE BUTTON TO SHOOT, "
			+ "OR PLUG IN A JOYPAD, BUTTON A TO FIRE          "
			+ "PRESS FIRE TO PLAY!";

	enum State { TITLE, HIGHSCORE, GAME, ENTER_HIGHSCORE }

	/** A ship, bullet, enemy or points pod (Laser in the C++ version). */
	static final class Entity {
		float x, y, dx, dy;
		int w, h;
		int health, reload, side;
		Bitmap texture;
		int flapPhase; // so the bats don't all flap in step
	}

	static final class Explosion {
		float x, y, dx, dy;
		int r, g, b, a;
	}

	static final class Highscore {
		boolean recent;
		int score;
		String name = "";
	}

	private final Input input;
	private final Audio audio;
	private final SharedPreferences prefs;
	private final Random rnd = new Random();

	// ---- Textures ----
	private final Bitmap bgTexture, bulletTexture, alienBulletTexture, bossBulletTexture;
	private final Bitmap batTexture, charlesTexture, jeTexture, bushTexture, rmTexture, paafTexture, bossTexture;
	private final Bitmap playerTexture, explosionTexture, fontTexture, pointsTexture, sdl2Texture, shooterTexture;
	private Bitmap currentEnemyTexture;

	// ---- Stage ----
	private final ArrayList<Entity> fighters = new ArrayList<>();
	private final ArrayList<Entity> bullets = new ArrayList<>();
	private final ArrayList<Explosion> explosions = new ArrayList<>();
	private final ArrayList<Entity> pointsPods = new ArrayList<>();
	private int score;

	private Entity player;
	private Entity boss;
	private boolean bossSpawned, bossEntering;
	private int bossTurnTimer;

	private State state = State.TITLE;
	private int lives = 5;
	private int enemySpawnTimer, stageResetTimer;
	private boolean makeEnemies;
	private boolean right; // last alien bullet went right: bullets are drawn flipped

	private long frames;         // every update, for animation
	private long playMs;         // time spent playing, for the waves (stops while paused)
	private long gameStartMs = -1;
	private boolean destroySoundPlayed, bossWarningPlayed;

	// Where the player was when the last life was lost, so the next life can
	// carry on from there: time into the waves (ms) and the ship's position
	private long deathElapsed;
	private float deathX, deathY;

	private int winTimer, loseTimer, fireLock;
	private boolean paused;

	// Menus only start a game on a new press of FIRE, so a finger still on
	// the button from the game that just ended doesn't start another
	private boolean fireArmed = true;

	// ---- Title and high scores ----
	private final Highscore[] highscores = new Highscore[NUM_HIGHSCORES];
	private Highscore newHighscore;
	private int cursorBlink, reveal, timeout;
	private int titleScrollX = SCREEN_WIDTH;
	private int scrollingOffset;
	private final StringBuilder inputText = new StringBuilder();
	private boolean keyBackspace, keyReturn;

	// ---- Drawing ----
	private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint tintPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint addPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint rectPaint = new Paint();
	private final SparseArray<ColorFilter> tints = new SparseArray<>();
	private final Rect src = new Rect();
	private final Rect dst = new Rect();

	Game(Context context, Input input, Audio audio) {
		this.input = input;
		this.audio = audio;
		this.prefs = context.getSharedPreferences("highscores", Context.MODE_PRIVATE);

		bgTexture = load(context, "images/space.png");
		bulletTexture = load(context, "images/playerBullet.png");
		batTexture = load(context, "images/TrumpBatWings.png");
		charlesTexture = load(context, "images/CharlesBatWings.png");
		jeTexture = load(context, "images/JeBatWings.png");
		bushTexture = load(context, "images/BushBatWings.png");
		rmTexture = load(context, "images/RMBatWings.png");
		paafTexture = load(context, "images/PaafBatWings.png");
		bossTexture = load(context, "images/BossBatWings.png");
		alienBulletTexture = load(context, "images/alienBullet.png");
		bossBulletTexture = load(context, "images/mhMissile.png");
		playerTexture = load(context, "images/player.png");
		explosionTexture = load(context, "images/explosion.png");
		pointsTexture = load(context, "images/points.png");
		fontTexture = load(context, "images/font.png");
		sdl2Texture = load(context, "images/sdl2.png");
		shooterTexture = load(context, "images/shooter.png");
		currentEnemyTexture = batTexture;

		addPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));

		initHighscoreTable();
		loadHighscores();
		timeout = FPS * 5;
		resetStage();
	}

	private static Bitmap load(Context context, String name) {
		BitmapFactory.Options o = new BitmapFactory.Options();
		o.inPreferredConfig = Bitmap.Config.ARGB_8888;
		o.inScaled = false;
		try (InputStream in = context.getAssets().open(name)) {
			Bitmap b = BitmapFactory.decodeStream(in, null, o);
			if (b != null)
				return b;
		} catch (IOException e) {
			Log.e(TAG, "Couldn't load " + name, e);
		}
		// Keep going with a placeholder rather than crash
		return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
	}

	// =================================================================
	// What the touch controls should show
	// =================================================================

	int controlMode() {
		switch (state) {
			case GAME:
				return (loseTimer > 0 || winTimer > 0) ? TouchControls.MODE_NONE
						: paused ? TouchControls.MODE_MENU : TouchControls.MODE_PLAY;
			case ENTER_HIGHSCORE:
				return TouchControls.MODE_NONE;
			default:
				return TouchControls.MODE_MENU;
		}
	}

	/** The app went into the background: pause a game in progress. */
	void onAppPause() {
		if (state == State.GAME && winTimer == 0 && loseTimer == 0 && lives > 0) {
			paused = true;
			fireArmed = false;
		}
	}

	// =================================================================
	// One frame of logic (the main loop in main.cpp)
	// =================================================================

	void update() {
		frames++;

		audio.setMusic(state == State.GAME
				? (boss != null ? Audio.MUS_BOSS : Audio.MUS_GAME)
				: Audio.MUS_HIGHSCORE);

		// Scroll the background
		--scrollingOffset;
		if (scrollingOffset < -bgTexture.getWidth())
			scrollingOffset = 0;

		switch (state) {
			case TITLE:
				logicTitle();
				break;

			case GAME:
				if (paused) {
					if (menuFire())
						paused = false;
					break;
				}
				playMs = playMs + 1000 / FPS + ((frames % 3 == 0) ? 1 : 0); // 16.67ms a frame
				if (lives <= 0)
					startLoseScreen();
				if (loseTimer == 0)
					runEnemies();
				logic();
				break;

			case HIGHSCORE:
				logicScores();
				if (menuFire())
					startNewGame();
				else if (newHighscore != null)
					state = State.ENTER_HIGHSCORE;
				break;

			case ENTER_HIGHSCORE:
				readNameInput();
				doNameInput();
				if (++cursorBlink >= FPS)
					cursorBlink = 0;
				if (newHighscore == null) {
					state = State.HIGHSCORE;
					timeout = FPS * 5;
					fireArmed = false;
				}
				break;
		}

		// Taps only matter on the name screen
		if (state != State.ENTER_HIGHSCORE)
			input.taps.clear();
		if (state != State.ENTER_HIGHSCORE)
			input.typed.clear();
	}

	void draw(Canvas c) {
		// The PC version clears to white and draws the background twice, side
		// by side, scrolling left
		c.drawColor(Color.WHITE);
		c.drawBitmap(bgTexture, scrollingOffset, 0, paint);
		c.drawBitmap(bgTexture, scrollingOffset + bgTexture.getWidth(), 0, paint);

		switch (state) {
			case TITLE:
				drawTitle(c);
				break;
			case GAME:
				drawGame(c);
				if (paused) {
					drawText(c, SCREEN_WIDTH / 2, 300, 255, 255, 255, TEXT_CENTER, "PAUSED");
					drawText(c, SCREEN_WIDTH / 2, 360, 255, 255, 255, TEXT_CENTER, "PRESS FIRE TO CARRY ON");
				}
				break;
			case HIGHSCORE:
				if (newHighscore != null)
					drawNameInput(c);
				else
					drawHighscores(c);
				break;
			case ENTER_HIGHSCORE:
				if (newHighscore != null)
					drawNameInput(c);
				break;
		}
	}

	/** FIRE on a menu: only a fresh press counts. */
	private boolean menuFire() {
		if (!inputFire()) {
			fireArmed = true;
			return false;
		}
		if (!fireArmed)
			return false;
		fireArmed = false;
		return true;
	}

	// =================================================================
	// Playing
	// =================================================================

	private void logic() {
		if (winTimer > 0) {
			doExplosions();
			if (--winTimer <= 0)
				winGame();
			return;
		}

		if (loseTimer > 0) {
			doExplosions();
			if (--loseTimer <= 0)
				loseGame();
			return;
		}

		doPlayer();
		doEnemies();
		doFighters();
		doBoss();
		doBullets();
		if (makeEnemies)
			spawnEnemies();
		clipPlayer();

		if (player == null && --stageResetTimer <= 0)
			respawnPlayer();

		doExplosions();
		doPointsPods();
	}

	private void drawGame(Canvas c) {
		drawBullets(c);
		drawFighters(c);
		drawBoss(c);
		drawExplosions(c);
		drawHud(c);

		// Cakes go down before the WINNER / LOSER text so they never cover it
		drawPointsPods(c);

		if (winTimer > 0) {
			// Giant red WINNER! across the top
			drawSmallText(c, SCREEN_WIDTH / 2, 48, 255, 0, 0, TEXT_CENTER, 9.0f, "WINNER!");
			int smallY = SCREEN_HEIGHT / 2 + GLYPH_HEIGHT / 2 + 8;
			int lineGap = GLYPH_HEIGHT + 4;
			drawSmallText(c, SCREEN_WIDTH / 2, smallY, 255, 255, 255, TEXT_CENTER, 1.0f,
					"THE NEW WORLD ORDER HAS BEEN SMASHED");
			drawSmallText(c, SCREEN_WIDTH / 2, smallY + lineGap, 255, 255, 255, TEXT_CENTER, 1.0f,
					"PEACE LOVE AND ANARCHY WILL REIGN IN THE SOLAR SYSTEM FOR MILLENEA!");
			drawSmallText(c, SCREEN_WIDTH / 2, smallY + 2 * lineGap, 255, 255, 255, TEXT_CENTER, 1.0f,
					"NOW GO FIGHT THE TALIBAN AND THE RUSSIANS");
		}

		if (loseTimer > 0) {
			// Giant green LOSER
			drawSmallText(c, SCREEN_WIDTH / 2, 48, 0, 255, 0, TEXT_CENTER, 9.0f, "LOSER");
			int smallY = SCREEN_HEIGHT / 2 + GLYPH_HEIGHT / 2 + 8;
			int lineGap = GLYPH_HEIGHT + 4;
			drawSmallText(c, SCREEN_WIDTH / 2, smallY, 255, 255, 255, TEXT_CENTER, 1.0f,
					"THE NEW WORLD ORDER HAS VAPORISED ALL THE PUNKS, HIPPIES AND RAVERS.");
			drawSmallText(c, SCREEN_WIDTH / 2, smallY + lineGap, 255, 255, 255, TEXT_CENTER, 1.0f,
					"MISERY WILL REIGN IN THE SOLAR SYSTEM FOR MILLENNIA");
		}
	}

	private boolean isBatTexture(Bitmap t) {
		return t != null && (t == batTexture || t == charlesTexture || t == jeTexture
				|| t == bushTexture || t == rmTexture || t == paafTexture || t == bossTexture);
	}

	private void initPlayer() {
		player = new Entity();
		player.health = 1;
		player.x = 100;
		player.y = 100;
		player.texture = playerTexture;
		player.w = playerTexture.getWidth();
		player.h = playerTexture.getHeight();
		player.side = SIDE_PLAYER;
		fighters.add(player);
	}

	private void doFighters() {
		for (Iterator<Entity> it = fighters.iterator(); it.hasNext(); ) {
			Entity e = it.next();
			e.x += e.dx;
			e.y += e.dy;

			if (e != player && e.x < -e.w)
				e.health = 0;

			if (e.health <= 0) {
				if (e == player)
					player = null;
				it.remove();
			}
		}
	}

	private void spawnEnemies() {
		if (--enemySpawnTimer <= 0) {
			Entity enemy = new Entity();
			enemy.x = SCREEN_WIDTH;
			enemy.y = rnd.nextInt(SCREEN_HEIGHT);
			enemy.texture = currentEnemyTexture;
			if (isBatTexture(enemy.texture)) {
				// Size of one animation frame on screen, not the whole sheet
				enemy.w = (int) (BAT_FRAME_W / BAT_SCALE);
				enemy.h = (int) (BAT_FRAME_H / BAT_SCALE);
			} else {
				enemy.w = enemy.texture.getWidth();
				enemy.h = enemy.texture.getHeight();
			}
			enemy.flapPhase = rnd.nextInt(BAT_FLAP_MS * 2);

			enemy.dx = -(2 + rnd.nextInt(4));
			enemy.dy = (-100 + rnd.nextInt(200)) / 100f;

			enemy.side = SIDE_ALIEN;
			enemy.health = 1;
			enemy.reload = FPS * (1 + rnd.nextInt(3));

			fighters.add(enemy);
			enemySpawnTimer = 30 + rnd.nextInt(FPS);
		}
	}

	private void drawBatFrame(Canvas c, Entity e) {
		int frame = (int) (((frames * 1000 / FPS) + e.flapPhase) / BAT_FLAP_MS) % 2;
		src.set(0, BAT_FRAME_Y[frame], BAT_FRAME_W, BAT_FRAME_Y[frame] + BAT_FRAME_H);
		dst.set((int) e.x, (int) e.y, (int) e.x + e.w, (int) e.y + e.h);
		c.drawBitmap(e.texture, src, dst, paint);
	}

	private void drawFighters(Canvas c) {
		for (Entity e : fighters) {
			if (isBatTexture(e.texture))
				drawBatFrame(c, e);
			else
				c.drawBitmap(e.texture, (int) e.x, (int) e.y, paint);
		}
	}

	private void doPlayer() {
		if (player == null)
			return;

		player.dx = player.dy = 0;

		if (player.reload > 0)
			player.reload--;

		if (input.up())
			player.dy = -PLAYER_SPEED;
		if (input.down())
			player.dy = PLAYER_SPEED;
		if (input.left())
			player.dx = -PLAYER_SPEED;
		if (input.right())
			player.dx = PLAYER_SPEED;

		if (inputFire() && player.reload <= 0) {
			fireBullet();
			audio.playSound(Audio.SND_PLAYER_FIRE, Audio.CH_PLAYER);
		}
	}

	private boolean inputFire() {
		// FIRE does nothing while the LOSER screen is showing
		return loseTimer <= 0 && input.fire();
	}

	private void doBullets() {
		for (Iterator<Entity> it = bullets.iterator(); it.hasNext(); ) {
			Entity b = it.next();
			b.x += b.dx;
			b.y += b.dy;

			if (bulletHitFighter(b) || bulletHitBoss(b) || b.x < -b.w || b.y < -b.h
					|| b.x > SCREEN_WIDTH || b.y > SCREEN_HEIGHT)
				it.remove();
		}
	}

	private void fireBullet() {
		Entity bullet = new Entity();
		bullet.x = player.x;
		bullet.y = player.y;
		bullet.dx = PLAYER_BULLET_SPEED;
		bullet.health = 1;
		bullet.texture = bulletTexture;
		bullet.side = SIDE_PLAYER;
		bullet.w = bulletTexture.getWidth();
		bullet.h = bulletTexture.getHeight();
		bullet.y += (player.h / 2) - (bullet.h / 2);
		bullets.add(bullet);

		player.reload = 8;
	}

	private void drawBullets(Canvas c) {
		for (Entity b : bullets) {
			if (right) {
				// Drawn mirrored, as in the PC version
				c.save();
				c.scale(-1, 1, (int) b.x + b.w / 2f, 0);
				c.drawBitmap(b.texture, (int) b.x, (int) b.y, paint);
				c.restore();
			} else {
				c.drawBitmap(b.texture, (int) b.x, (int) b.y, paint);
			}
		}
	}

	private boolean bulletHitFighter(Entity b) {
		for (Entity e : fighters) {
			if (e.health > 0 && e.side != b.side
					&& collision(b.x, b.y, b.w, b.h, e.x, e.y, e.w, e.h)) {
				b.health = 0;
				e.health = 0;
				addExplosions((int) e.x, (int) e.y, 32);

				if (e == player) {
					audio.playSound(Audio.SND_PLAYER_DIE, Audio.CH_PLAYER);
					loseLife();
				} else {
					audio.playSound(Audio.SND_ALIEN_DIE, Audio.CH_ANY);
					// Each enemy shouts or growls when it is shot down
					if (e.texture == batTexture)
						audio.playSound(Audio.SND_TRUMP_HEY, Audio.CH_ANY);
					else if (e.texture == charlesTexture)
						audio.playSound(Audio.SND_CHARLES_HEY, Audio.CH_ANY);
					else if (e.texture == jeTexture)
						audio.playSound(Audio.SND_EPSTEIN_GROWL, Audio.CH_ANY);
					else if (e.texture == bushTexture)
						audio.playSound(Audio.SND_BUSH_HEY, Audio.CH_ANY);
					else if (e.texture == rmTexture)
						audio.playSound(Audio.SND_RM_HEY, Audio.CH_ANY);
					else if (e.texture == paafTexture)
						audio.playSound(Audio.SND_EPSTEIN_GROWL, Audio.CH_ANY);
					addPointsPod((int) (e.x + e.w / 2f), (int) (e.y + e.h / 2f));
					score++;
				}
				return true;
			}
		}
		return false;
	}

	private static boolean collision(float x1, float y1, int w1, int h1, float x2, float y2, int w2, int h2) {
		// Integer positions, as in the PC version
		int ax = (int) x1, ay = (int) y1, bx = (int) x2, by = (int) y2;
		return Math.max(ax, bx) < Math.min(ax + w1, bx + w2) && Math.max(ay, by) < Math.min(ay + h1, by + h2);
	}

	private void resetStage() {
		fighters.clear();
		bullets.clear();
		explosions.clear();
		pointsPods.clear();

		boss = null;
		bossSpawned = false;

		initPlayer();

		enemySpawnTimer = 0;
		stageResetTimer = FPS * 2;
		gameStartMs = -1;
		destroySoundPlayed = false;
		bossWarningPlayed = false;
		winTimer = 0;
		loseTimer = 0;
	}

	/** Takes a life and remembers where the player got to. */
	private void loseLife() {
		lives--;

		deathElapsed = playMs - gameStartMs;
		deathX = player.x;
		deathY = player.y;
	}

	/**
	 * Starts the next life from where the last one ended: same point in the
	 * waves, same ship position, and the boss keeps the damage it has taken.
	 * (startNewGame() still begins from the first wave.)
	 */
	private void respawnPlayer() {
		int bossHealth = boss != null ? boss.health : BOSS_HEALTH;

		resetStage();

		gameStartMs = playMs - deathElapsed;

		// Don't repeat announcements the player has already heard
		destroySoundPlayed = deathElapsed >= WAVE1_START_MS - 2000;
		bossWarningPlayed = deathElapsed >= BOSS_SPAWN_MS - 1000;

		player.x = Math.min(deathX, SCREEN_WIDTH - player.w);
		player.y = deathY;

		if (deathElapsed >= BOSS_SPAWN_MS) {
			spawnBoss();
			boss.health = bossHealth;
			bossSpawned = true;

			// The boss flies back in from the right and is deadly to touch,
			// so start the player in the left half, clear of it
			player.x = Math.min(player.x, SCREEN_WIDTH / 2 - player.w);
		}
	}

	private void doEnemies() {
		for (int i = 0; i < fighters.size(); i++) {
			Entity e = fighters.get(i);
			if (e != player) {
				e.y = Math.min(Math.max(e.y, 0), SCREEN_HEIGHT - e.h);

				if (player != null && --e.reload <= 0) {
					fireAlienBullet(e);
					audio.playSound(Audio.SND_ALIEN_FIRE, Audio.CH_ALIEN_FIRE);
				}
			}
		}
	}

	private void fireAlienBullet(Entity e) {
		Entity bullet = new Entity();
		bullet.x = e.x;
		bullet.y = e.y;
		bullet.health = 1;
		bullet.texture = (e == boss) ? bossBulletTexture : alienBulletTexture;
		bullet.side = SIDE_ALIEN;
		bullet.w = bullet.texture.getWidth();
		bullet.h = bullet.texture.getHeight();

		bullet.x += (e.w / 2) - (bullet.w / 2);
		bullet.y += (e.h / 2) - (bullet.h / 2);

		// Aim at the middle of the player
		float[] slope = calcSlope((int) player.x + player.w / 2, (int) player.y + player.h / 2, (int) e.x, (int) e.y);
		bullet.dx = slope[0] * ALIEN_BULLET_SPEED;
		bullet.dy = slope[1] * ALIEN_BULLET_SPEED;
		bullets.add(bullet);

		e.reload = rnd.nextInt(FPS) * 2;

		right = bullet.dx >= 1;
	}

	private static float[] calcSlope(int x1, int y1, int x2, int y2) {
		int steps = Math.max(Math.abs(x1 - x2), Math.abs(y1 - y2));
		if (steps == 0)
			return new float[]{0, 0};
		return new float[]{(x1 - x2) / (float) steps, (y1 - y2) / (float) steps};
	}

	private void clipPlayer() {
		if (player == null)
			return;
		if (player.x < 0)
			player.x = 0;
		if (player.y < 0)
			player.y = 0;
		if (player.x > SCREEN_WIDTH)
			player.x = SCREEN_WIDTH;
		if (player.y > SCREEN_HEIGHT - player.h)
			player.y = SCREEN_HEIGHT - player.h;
	}

	private void doExplosions() {
		for (Iterator<Explosion> it = explosions.iterator(); it.hasNext(); ) {
			Explosion e = it.next();
			e.x += e.dx;
			e.y += e.dy;
			if (--e.a <= 0)
				it.remove();
		}
	}

	private void addExplosions(int x, int y, int num) {
		for (int i = 0; i < num; i++) {
			Explosion e = new Explosion();
			e.x = x + rnd.nextInt(32) - rnd.nextInt(32);
			e.y = y + rnd.nextInt(32) - rnd.nextInt(32);
			e.dx = (rnd.nextInt(10) - rnd.nextInt(10)) / 10f;
			e.dy = (rnd.nextInt(10) - rnd.nextInt(10)) / 10f;

			switch (rnd.nextInt(4)) {
				case 0:
					e.r = 255;
					break;
				case 1:
					e.r = 255;
					e.g = 128;
					break;
				case 2:
					e.r = 255;
					e.g = 255;
					break;
				default:
					e.r = 255;
					e.g = 255;
					e.b = 255;
					break;
			}

			e.a = rnd.nextInt(FPS) * 3;
			explosions.add(e);
		}
	}

	private void drawExplosions(Canvas c) {
		// Additive blending, tinted and faded, as in the PC version
		for (Explosion e : explosions) {
			addPaint.setColorFilter(tint(e.r, e.g, e.b));
			addPaint.setAlpha(Math.min(255, Math.max(0, e.a)));
			c.drawBitmap(explosionTexture, (int) e.x, (int) e.y, addPaint);
		}
	}

	private void drawHud(Canvas c) {
		drawText(c, 10, 10, 255, 255, 255, TEXT_LEFT, String.format(java.util.Locale.ROOT, "SCORE: %03d", score));

		// LIVES: followed by one small ship per life left
		int livesY = 10 + GLYPH_HEIGHT + 8;
		drawText(c, 10, livesY, 255, 255, 255, TEXT_LEFT, "LIVES:");

		int shipW = 48;
		int shipH = 25;
		int shipX = 10 + "LIVES:".length() * GLYPH_WIDTH + 10;
		int shipY = livesY + (GLYPH_HEIGHT - shipH) / 2;
		int shown = Math.min(Math.max(lives, 0), 5);
		for (int i = 0; i < shown; i++) {
			dst.set(shipX + i * (shipW + 6), shipY, shipX + i * (shipW + 6) + shipW, shipY + shipH);
			c.drawBitmap(playerTexture, null, dst, paint);
		}

		if (score < highscores[0].score)
			drawText(c, SCREEN_WIDTH - 10, 10, 255, 255, 255, TEXT_RIGHT,
					String.format(java.util.Locale.ROOT, "HIGHSCORE: %03d", highscores[0].score));
		else
			drawText(c, SCREEN_WIDTH - 10, 10, 0, 255, 0, TEXT_RIGHT,
					String.format(java.util.Locale.ROOT, "HIGHSCORE: %03d", score));
	}

	private void doPointsPods() {
		for (Iterator<Entity> it = pointsPods.iterator(); it.hasNext(); ) {
			Entity e = it.next();

			if (e.x < 0) {
				e.x = 0;
				e.dx = -e.dx;
			}
			if (e.x + e.w > SCREEN_WIDTH) {
				e.x = SCREEN_WIDTH - e.w;
				e.dx = -e.dx;
			}
			if (e.y < 0) {
				e.y = 0;
				e.dy = -e.dy;
			}
			if (e.y + e.h > SCREEN_HEIGHT) {
				e.y = SCREEN_HEIGHT - e.h;
				e.dy = -e.dy;
			}

			e.x += e.dx;
			e.y += e.dy;

			if (player != null && collision(e.x, e.y, e.w, e.h, player.x, player.y, player.w, player.h)) {
				e.health = 0;
				score++;
				audio.playSound(Audio.SND_POINTS, Audio.CH_POINTS);
			}

			if (--e.health <= 0)
				it.remove();
		}
	}

	private void addPointsPod(int x, int y) {
		Entity e = new Entity();
		e.x = x;
		e.y = y;
		e.dx = -rnd.nextInt(5);
		e.dy = rnd.nextInt(5) - rnd.nextInt(5);
		e.health = FPS * 10;
		e.texture = pointsTexture;
		e.w = pointsTexture.getWidth();
		e.h = pointsTexture.getHeight();
		e.x -= e.w / 2;
		e.y -= e.h / 2;
		pointsPods.add(e);
	}

	private void drawPointsPods(Canvas c) {
		for (Entity e : pointsPods) {
			// Blinks for the last two seconds before it disappears
			if (e.health > FPS * 2 || e.health % 12 < 6)
				c.drawBitmap(e.texture, (int) e.x, (int) e.y, paint);
		}
	}

	private void runEnemies() {
		if (gameStartMs < 0)
			gameStartMs = playMs;

		long elapsed = playMs - gameStartMs;

		if (!destroySoundPlayed && elapsed >= WAVE1_START_MS - 2000) {
			audio.playSound(Audio.SND_DESTROY_ENEMIES, Audio.CH_ANY);
			destroySoundPlayed = true;
		}

		boolean wave1 = elapsed >= WAVE1_START_MS && elapsed < WAVE1_END_MS;
		boolean wave2 = elapsed >= WAVE2_START_MS && elapsed < WAVE2_END_MS;
		boolean wave3 = elapsed >= WAVE3_START_MS && elapsed < WAVE3_END_MS;
		boolean wave4 = elapsed >= WAVE4_START_MS && elapsed < WAVE4_END_MS;
		boolean wave5 = elapsed >= WAVE5_START_MS && elapsed < WAVE5_END_MS;
		boolean wave6 = elapsed >= WAVE6_START_MS && elapsed < WAVE6_END_MS;

		makeEnemies = wave1 || wave2 || wave3 || wave4 || wave5 || wave6;

		if (wave6)
			currentEnemyTexture = paafTexture;
		else if (wave5)
			currentEnemyTexture = rmTexture;
		else if (wave4)
			currentEnemyTexture = bushTexture;
		else if (wave3)
			currentEnemyTexture = jeTexture;
		else if (wave2)
			currentEnemyTexture = charlesTexture;
		else
			currentEnemyTexture = batTexture;

		if (!bossWarningPlayed && elapsed >= BOSS_SPAWN_MS - 1000) {
			audio.playSound(Audio.SND_GET_TONY, Audio.CH_ANY);
			bossWarningPlayed = true;
		}

		if (elapsed >= BOSS_SPAWN_MS && !bossSpawned) {
			spawnBoss();
			bossSpawned = true;
		}

		// Clear leftover enemies in the gaps after each wave
		if (!makeEnemies && elapsed >= WAVE1_END_MS) {
			for (Entity e : fighters) {
				if (e != player)
					e.health = 0;
			}
		}
	}

	// ---- Boss ----

	private void spawnBoss() {
		boss = new Entity();
		boss.texture = bossTexture;
		boss.w = (int) (BAT_FRAME_W / BOSS_BAT_SCALE);
		boss.h = (int) (BAT_FRAME_H / BOSS_BAT_SCALE);

		// Start just off the right edge, vertically centred, and fly in
		boss.x = SCREEN_WIDTH;
		boss.y = (SCREEN_HEIGHT / 2f) - (boss.h / 2f);
		boss.dx = -BOSS_SPEED_X;
		boss.dy = 0;
		bossEntering = true;

		boss.health = BOSS_HEALTH;
		boss.side = SIDE_ALIEN;
		boss.reload = FPS * 2;
	}

	private void doBoss() {
		if (boss == null)
			return;

		boss.x += boss.dx;
		boss.y += boss.dy;

		// It strafes around the right half of the screen
		int minX = SCREEN_WIDTH / 2;
		int maxX = SCREEN_WIDTH - boss.w;
		int minY = 0;
		int maxY = SCREEN_HEIGHT - boss.h;

		if (bossEntering) {
			if (boss.x <= maxX - 50) {
				bossEntering = false;
				boss.dx = rnd.nextBoolean() ? BOSS_SPEED_X : -BOSS_SPEED_X;
				boss.dy = rnd.nextBoolean() ? BOSS_SPEED_Y : -BOSS_SPEED_Y;
				bossTurnTimer = FPS + rnd.nextInt(FPS * 2);
			}
			return;
		}

		if (boss.x < minX) {
			boss.x = minX;
			boss.dx = BOSS_SPEED_X;
		}
		if (boss.x > maxX) {
			boss.x = maxX;
			boss.dx = -BOSS_SPEED_X;
		}
		if (boss.y < minY) {
			boss.y = minY;
			boss.dy = BOSS_SPEED_Y;
		}
		if (boss.y > maxY) {
			boss.y = maxY;
			boss.dy = -BOSS_SPEED_Y;
		}

		// Every 1-3 seconds, randomly change direction
		if (--bossTurnTimer <= 0) {
			if (rnd.nextBoolean())
				boss.dx = -boss.dx;
			if (rnd.nextBoolean())
				boss.dy = -boss.dy;
			bossTurnTimer = FPS + rnd.nextInt(FPS * 2);
		}

		if (player != null && --boss.reload <= 0) {
			fireAlienBullet(boss);
			audio.playSound(Audio.SND_ALIEN_FIRE, Audio.CH_ALIEN_FIRE);
			boss.reload = FPS / 2 + rnd.nextInt(FPS);
		}

		// Ramming the boss kills the player
		if (player != null && player.health > 0
				&& collision(player.x, player.y, player.w, player.h, boss.x, boss.y, boss.w, boss.h)) {
			player.health = 0;
			addExplosions((int) player.x, (int) player.y, 32);
			audio.playSound(Audio.SND_PLAYER_DIE, Audio.CH_PLAYER);
			loseLife();
		}
	}

	private boolean bulletHitBoss(Entity b) {
		if (boss == null || b.side != SIDE_PLAYER)
			return false;
		if (!collision(b.x, b.y, b.w, b.h, boss.x, boss.y, boss.w, boss.h))
			return false;

		b.health = 0;
		boss.health--;
		addExplosions((int) b.x, (int) b.y, 4); // small "hit" spark

		if (boss.health <= 0) {
			addExplosions((int) (boss.x + boss.w / 2f), (int) (boss.y + boss.h / 2f), 96);
			audio.playSound(Audio.SND_ALIEN_DIE, Audio.CH_ANY);
			addPointsPod((int) (boss.x + boss.w / 2f), (int) (boss.y + boss.h / 2f));
			score += 10;
			boss = null;
			winTimer = FPS * 10;
		}
		return true;
	}

	private void drawBoss(Canvas c) {
		if (boss == null)
			return;

		drawBatFrame(c, boss);

		// Health bar above the boss
		int bx = (int) boss.x, by = (int) boss.y - 12;
		rectPaint.setColor(Color.rgb(80, 0, 0));
		c.drawRect(bx, by, bx + boss.w, by + 6, rectPaint);
		rectPaint.setColor(Color.rgb(255, 40, 40));
		c.drawRect(bx, by, bx + boss.w * boss.health / BOSS_HEALTH, by + 6, rectPaint);
	}

	// ---- Winning and losing ----

	private void winGame() {
		addHighscore(score);
		resetStage();
		fireLock = FPS;
		fireArmed = false;

		if (newHighscore != null) {
			state = State.ENTER_HIGHSCORE;
		} else {
			state = State.TITLE;
			timeout = FPS * 5;
			reveal = 0;
			resetTitleScroll();
		}
	}

	private void startLoseScreen() {
		if (loseTimer == 0)
			loseTimer = LOSE_SCREEN_FRAMES;
	}

	private void loseGame() {
		addHighscore(score);
		state = State.HIGHSCORE;
		fireArmed = false;
	}

	private void startNewGame() {
		lives = 5;
		score = 0;
		paused = false;
		resetStage();
		state = State.GAME;
	}

	// =================================================================
	// Title screen
	// =================================================================

	private void resetTitleScroll() {
		titleScrollX = SCREEN_WIDTH;
	}

	private void logicTitle() {
		if (reveal < SCREEN_HEIGHT)
			reveal++;

		// Scroll the message right to left; once it has gone, show the
		// high score table for a while
		titleScrollX -= TITLE_SCROLL_SPEED;
		if (titleScrollX < -(TITLE_SCROLL_TEXT.length() * GLYPH_WIDTH)) {
			state = State.HIGHSCORE;
			timeout = FPS * 5;
			resetTitleScroll();
		}

		if (fireLock > 0)
			fireLock--;
		else if (menuFire())
			startNewGame();
	}

	private void drawTitle(Canvas c) {
		// The SPACE logo slides down into view, then ANARCHY below it
		int w = sdl2Texture.getWidth();
		int h = Math.min(reveal, sdl2Texture.getHeight());
		int x = SCREEN_WIDTH / 2 - w / 2;
		src.set(0, 0, w, h);
		dst.set(x, 100, x + w, 100 + h);
		c.drawBitmap(sdl2Texture, src, dst, paint);

		w = shooterTexture.getWidth();
		x = SCREEN_WIDTH / 2 - w / 2;
		c.drawBitmap(shooterTexture, x, 250, paint);

		drawText(c, titleScrollX, 600, 255, 255, 255, TEXT_LEFT, TITLE_SCROLL_TEXT);
	}

	// =================================================================
	// High scores
	// =================================================================

	private void logicScores() {
		if (--timeout <= 0) {
			state = State.TITLE;
			timeout = FPS * 5;
			reveal = 0;
			resetTitleScroll();
		}
	}

	private void initHighscoreTable() {
		for (int i = 0; i < NUM_HIGHSCORES; i++) {
			highscores[i] = new Highscore();
			highscores[i].score = NUM_HIGHSCORES - i;
			highscores[i].name = "ANONYMOUS";
		}
		newHighscore = null;
		cursorBlink = 0;
	}

	/** High scores are kept between games (the PC version forgets them on quit). */
	private void loadHighscores() {
		for (int i = 0; i < NUM_HIGHSCORES; i++) {
			if (prefs.contains("score" + i)) {
				highscores[i].score = prefs.getInt("score" + i, highscores[i].score);
				highscores[i].name = prefs.getString("name" + i, highscores[i].name);
			}
		}
	}

	private void saveHighscores() {
		SharedPreferences.Editor ed = prefs.edit();
		for (int i = 0; i < NUM_HIGHSCORES; i++) {
			ed.putInt("score" + i, highscores[i].score);
			ed.putString("name" + i, highscores[i].name);
		}
		ed.apply();
	}

	private void addHighscore(int newScore) {
		ArrayList<Highscore> all = new ArrayList<>();
		for (Highscore h : highscores) {
			h.recent = false;
			all.add(h);
		}
		Highscore mine = new Highscore();
		mine.score = newScore;
		mine.recent = true;
		all.add(mine);

		// Highest first; a new score that only equals the lowest doesn't get in
		all.sort((a, b) -> b.score - a.score);

		newHighscore = null;
		for (int i = 0; i < NUM_HIGHSCORES; i++) {
			highscores[i] = all.get(i);
			if (highscores[i].recent)
				newHighscore = highscores[i];
		}
		saveHighscores();
	}

	private void drawHighscores(Canvas c) {
		int y = 150;
		drawText(c, SCREEN_WIDTH / 2, 70, 255, 255, 255, TEXT_CENTER, "HIGHSCORES");

		for (int i = 0; i < NUM_HIGHSCORES; i++) {
			int b = highscores[i].recent ? 0 : 255; // your latest score is yellow
			drawText(c, SCREEN_WIDTH / 2, y, 255, 255, b, TEXT_CENTER,
					String.format(java.util.Locale.ROOT, "#%d. %-15s ...... %03d",
							i + 1, highscores[i].name, highscores[i].score));
			y += 50;
		}

		drawText(c, SCREEN_WIDTH / 2, 600, 255, 255, 255, TEXT_CENTER, "PRESS FIRE TO PLAY!");
	}

	// ---- Entering a name ----

	/** Collects this frame's typing: hardware keys and taps on the on-screen keyboard. */
	private void readNameInput() {
		inputText.setLength(0);

		Character ch;
		while ((ch = input.typed.poll()) != null)
			inputText.append(ch.charValue());

		float[] tap;
		while ((tap = input.taps.poll()) != null)
			oskHandlePress((int) tap[0], (int) tap[1]);

		if (input.backspace.getAndSet(false))
			keyBackspace = true;
		if (input.enter.getAndSet(false))
			keyReturn = true;
	}

	private void doNameInput() {
		StringBuilder name = new StringBuilder(newHighscore.name);

		for (int i = 0; i < inputText.length(); i++) {
			char c = Character.toUpperCase(inputText.charAt(i));
			if (name.length() < MAX_SCORE_NAME_LENGTH - 1 && c >= ' ' && c <= 'Z')
				name.append(c);
		}

		if (name.length() > 0 && keyBackspace)
			name.setLength(name.length() - 1);
		keyBackspace = false;

		newHighscore.name = name.toString();

		if (keyReturn || input.confirm()) {
			if (newHighscore.name.isEmpty())
				newHighscore.name = "ANONYMOUS";
			newHighscore = null;
			saveHighscores();
		}
		keyReturn = false;
	}

	// ---- On-screen keyboard for the name ----

	private static final int OSK_KEY_W = 90;
	private static final int OSK_KEY_H = 60;
	private static final int OSK_GAP = 10;
	private static final int OSK_TOP = 300;
	private static final int OSK_CHAR = 0, OSK_SPACE = 1, OSK_DEL = 2, OSK_OK = 3;
	private static final String[] OSK_ROWS = {"1234567890", "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};

	private static final class OskKey {
		final Rect r;
		final char c;
		final int type;

		OskKey(int x, int y, int w, int h, char c, int type) {
			this.r = new Rect(x, y, x + w, y + h);
			this.c = c;
			this.type = type;
		}
	}

	private final ArrayList<OskKey> oskKeys = new ArrayList<>();
	private int oskPressed = -1, oskPressTimer;

	private void oskBuild() {
		oskKeys.clear();
		for (int row = 0; row < OSK_ROWS.length; row++) {
			String keys = OSK_ROWS[row];
			int rowW = keys.length() * (OSK_KEY_W + OSK_GAP) - OSK_GAP;
			int x = (SCREEN_WIDTH - rowW) / 2;
			int y = OSK_TOP + row * (OSK_KEY_H + OSK_GAP);
			for (int i = 0; i < keys.length(); i++)
				oskKeys.add(new OskKey(x + i * (OSK_KEY_W + OSK_GAP), y, OSK_KEY_W, OSK_KEY_H, keys.charAt(i), OSK_CHAR));
		}
		// Bottom row: wide SPACE, DEL, OK
		int y = OSK_TOP + 4 * (OSK_KEY_H + OSK_GAP);
		int spaceW = 4 * OSK_KEY_W + 3 * OSK_GAP;
		int bigW = 2 * OSK_KEY_W + OSK_GAP;
		int x = (SCREEN_WIDTH - (spaceW + 2 * bigW + 2 * OSK_GAP)) / 2;
		oskKeys.add(new OskKey(x, y, spaceW, OSK_KEY_H, ' ', OSK_SPACE));
		x += spaceW + OSK_GAP;
		oskKeys.add(new OskKey(x, y, bigW, OSK_KEY_H, (char) 0, OSK_DEL));
		x += bigW + OSK_GAP;
		oskKeys.add(new OskKey(x, y, bigW, OSK_KEY_H, (char) 0, OSK_OK));
	}

	private void oskHandlePress(int x, int y) {
		if (oskKeys.isEmpty())
			oskBuild();

		for (int i = 0; i < oskKeys.size(); i++) {
			OskKey k = oskKeys.get(i);
			if (!k.r.contains(x, y))
				continue;

			oskPressed = i;
			oskPressTimer = 8; // highlight for a few frames

			if (k.type == OSK_DEL)
				keyBackspace = true;
			else if (k.type == OSK_OK)
				keyReturn = true;
			else
				inputText.append(k.c);
			return;
		}
	}

	private void drawOnScreenKeyboard(Canvas c) {
		if (oskKeys.isEmpty())
			oskBuild();

		for (int i = 0; i < oskKeys.size(); i++) {
			OskKey k = oskKeys.get(i);

			rectPaint.setStyle(Paint.Style.FILL);
			rectPaint.setColor(i == oskPressed && oskPressTimer > 0 ? Color.rgb(0, 160, 0) : Color.rgb(30, 30, 70));
			c.drawRect(k.r, rectPaint);

			rectPaint.setStyle(Paint.Style.STROKE);
			rectPaint.setStrokeWidth(1);
			rectPaint.setColor(Color.rgb(128, 255, 128));
			c.drawRect(k.r, rectPaint);
			rectPaint.setStyle(Paint.Style.FILL);

			String label = k.type == OSK_SPACE ? "SPACE" : k.type == OSK_DEL ? "DEL" : k.type == OSK_OK ? "OK" : String.valueOf(k.c);
			drawText(c, k.r.centerX(), k.r.top + (k.r.height() - GLYPH_HEIGHT) / 2, 255, 255, 255, TEXT_CENTER, label);
		}

		if (oskPressTimer > 0)
			oskPressTimer--;
	}

	private void drawNameInput(Canvas c) {
		drawText(c, SCREEN_WIDTH / 2, 70, 255, 255, 255, TEXT_CENTER, "CONGRATULATIONS, YOU'VE GAINED A HIGHSCORE!");
		drawText(c, SCREEN_WIDTH / 2, 120, 255, 255, 255, TEXT_CENTER, "ENTER YOUR NAME BELOW:");
		drawText(c, SCREEN_WIDTH / 2, 250, 128, 255, 128, TEXT_CENTER, newHighscore.name);

		if (cursorBlink < FPS / 2) {
			int x = (SCREEN_WIDTH / 2) + (newHighscore.name.length() * GLYPH_WIDTH) / 2 + 5;
			rectPaint.setColor(Color.rgb(0, 255, 0));
			c.drawRect(x, 250, x + GLYPH_WIDTH, 250 + GLYPH_HEIGHT, rectPaint);
		}

		drawOnScreenKeyboard(c);

		drawText(c, SCREEN_WIDTH / 2, 670, 255, 255, 255, TEXT_CENTER, "TAP OK WHEN FINISHED");
	}

	// =================================================================
	// Text, using the bitmap font in font.png (characters ' ' to 'Z')
	// =================================================================

	private ColorFilter tint(int r, int g, int b) {
		int key = Color.rgb(r, g, b);
		ColorFilter f = tints.get(key);
		if (f == null) {
			f = new LightingColorFilter(key & 0xFFFFFF, 0);
			tints.put(key, f);
		}
		return f;
	}

	private void drawText(Canvas c, int x, int y, int r, int g, int b, int align, String text) {
		int len = text.length();
		if (align == TEXT_RIGHT)
			x -= len * GLYPH_WIDTH;
		else if (align == TEXT_CENTER)
			x -= (len * GLYPH_WIDTH) / 2;

		// Nothing to draw if the whole line is off screen (the title scroller)
		if (x > SCREEN_WIDTH || x + len * GLYPH_WIDTH < 0)
			return;

		tintPaint.setColorFilter((r & g & b) == 255 ? null : tint(r, g, b));

		for (int i = 0; i < len; i++) {
			char ch = text.charAt(i);
			// Other characters are skipped without leaving a gap, as on PC
			if (ch >= ' ' && ch <= 'Z') {
				if (x + GLYPH_WIDTH >= 0 && x <= SCREEN_WIDTH) {
					int sx = (ch - ' ') * GLYPH_WIDTH;
					src.set(sx, 0, sx + GLYPH_WIDTH, GLYPH_HEIGHT);
					dst.set(x, y, x + GLYPH_WIDTH, y + GLYPH_HEIGHT);
					c.drawBitmap(fontTexture, src, dst, tintPaint);
				}
				x += GLYPH_WIDTH;
			}
		}
	}

	private void drawSmallText(Canvas c, int x, int y, int r, int g, int b, int align, float scale, String text) {
		int w = (int) (GLYPH_WIDTH * scale);
		int h = (int) (GLYPH_HEIGHT * scale);
		int len = text.length();

		if (align == TEXT_CENTER)
			x -= (len * w) / 2;
		else if (align == TEXT_RIGHT)
			x -= len * w;

		tintPaint.setColorFilter((r & g & b) == 255 ? null : tint(r, g, b));

		for (int i = 0; i < len; i++) {
			char ch = Character.toUpperCase(text.charAt(i));
			if (ch >= ' ' && ch <= 'Z') {
				int sx = (ch - ' ') * GLYPH_WIDTH;
				src.set(sx, 0, sx + GLYPH_WIDTH, GLYPH_HEIGHT);
				dst.set(x, y, x + w, y + h);
				c.drawBitmap(fontTexture, src, dst, tintPaint);
			}
			x += w;
		}
	}

	void release() {
		audio.release();
	}
}
