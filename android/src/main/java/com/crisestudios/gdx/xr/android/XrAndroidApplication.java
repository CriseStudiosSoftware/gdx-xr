package com.crisestudios.gdx.xr.android;

import android.app.Activity;
import android.os.Build;
import android.os.Debug;
import android.os.Process;
import android.view.WindowManager;
import com.badlogic.gdx.Application;
import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.ApplicationLogger;
import com.badlogic.gdx.Audio;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.LifecycleListener;
import com.badlogic.gdx.Net;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.backends.android.AndroidApplicationLogger;
import com.badlogic.gdx.backends.android.AndroidAudio;
import com.badlogic.gdx.backends.android.AndroidClipboard;
import com.badlogic.gdx.backends.android.AndroidGL30;
import com.badlogic.gdx.backends.android.AndroidPreferences;
import com.badlogic.gdx.backends.android.DefaultAndroidAudio;
import com.badlogic.gdx.backends.android.DefaultAndroidFiles;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Clipboard;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.SnapshotArray;
import com.crisestudios.gdx.xr.Xr;
import com.crisestudios.gdx.xr.XrApplicationListener;
import com.crisestudios.gdx.xr.XrMultiviewListener;

/**
 * libGDX {@link Application} for standalone OpenXR headsets (Meta Quest). Extend it like libGDX's
 * {@code AndroidApplication} and call {@link #initialize} from {@code onCreate}:
 *
 * <pre>
 * public class MyActivity extends XrAndroidApplication {
 * 	protected void onCreate (Bundle state) {
 * 		super.onCreate(state);
 * 		initialize(new MyGame(), new XrAndroidApplicationConfiguration());
 * 	}
 * }
 * </pre>
 *
 * There is no GLSurfaceView: a dedicated render thread owns its own EGL context (OpenGL ES 3) and
 * runs the OpenXR frame loop, paced by {@code xrWaitFrame}. The OpenXR session state, not the
 * Activity lifecycle, decides when frames are rendered. {@code Gdx.net} is not available yet.
 */
public class XrAndroidApplication extends Activity implements Application {

	private static final String TAG = "gdx-xr";
	private static final long IDLE_SLEEP_MILLIS = 10;

	private XrApplicationListener listener;
	private XrAndroidApplicationConfiguration config;
	private XrAndroidRuntime runtime;
	private XrAndroidGraphics graphics;
	private AndroidXrInput xrInput;
	private final XrAndroidInput input = new XrAndroidInput();
	private Files files;
	private AndroidAudio audio;
	private Clipboard clipboard;
	private ApplicationLogger logger = new AndroidApplicationLogger();
	private int logLevel = LOG_INFO;

	private final Array<Runnable> runnables = new Array<>();
	private final Array<Runnable> executedRunnables = new Array<>();
	private final SnapshotArray<LifecycleListener> lifecycleListeners = new SnapshotArray<>(LifecycleListener.class);

	private Thread renderThread;
	private volatile boolean stopRequested;
	private volatile boolean exitRequested;
	/** Pending listener pause (true) / resume (false) notifications from the UI thread; guarded by {@code this}. */
	private final Array<Boolean> pendingLifecycle = new Array<>();
	private boolean resumedOnce;

	/**
	 * Sets up the libGDX modules and starts the render thread, which creates the OpenXR session and
	 * then calls {@code listener.create()}. Call once from {@code onCreate}.
	 *
	 * @param listener the application
	 * @param config   the configuration
	 */
	protected void initialize (XrApplicationListener listener, XrAndroidApplicationConfiguration config) {
		if (renderThread != null) throw new IllegalStateException("initialize() must only be called once");
		this.listener = listener;
		this.config = config;
		GdxNativesLoader.load();
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

		xrInput = new AndroidXrInput();
		runtime = new XrAndroidRuntime(config, xrInput);
		graphics = new XrAndroidGraphics(runtime);
		files = new DefaultAndroidFiles(getAssets(), this, true);
		if (config.useAudio) audio = new DefaultAndroidAudio(this, config.audio);
		clipboard = new AndroidClipboard(this);

		Gdx.app = this;
		Gdx.graphics = graphics;
		Gdx.input = input;
		Gdx.files = files;
		Gdx.audio = audio;
		Gdx.net = null;

		renderThread = new Thread(this::renderLoop, "gdx-xr render");
		renderThread.start();
	}

	// --- render thread ---

	private void renderLoop () {
		Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
		XrEgl egl = new XrEgl();
		boolean created = false;
		try {
			egl.create();
			AndroidGL30 gl = new AndroidGL30();
			graphics.initGL(gl);
			Gdx.gl = Gdx.gl20 = Gdx.gl30 = gl;
			Gdx.app.log(TAG, "OpenGL ES: " + graphics.getGLVersion().getDebugVersionString().replace('\n', ' '));

			boolean multiviewListener = listener instanceof XrMultiviewListener;
			if (config.multiview && !multiviewListener) {
				Gdx.app.log("gdx-xr", "Multiview: the listener does not implement XrMultiviewListener, rendering each eye separately");
			}
			runtime.init(this, egl.display, egl.config, egl.context, config.multiview && multiviewListener);
			Xr.session = runtime;
			Xr.input = xrInput;
			listener.create();
			created = true;
			listener.resize(runtime.getEyeWidth(), runtime.getEyeHeight());

			while (!stopRequested && !runtime.isExiting()) {
				if (exitRequested) {
					exitRequested = false;
					runtime.requestExit();
				}
				dispatchLifecycle();
				runRunnables();
				runtime.pollEvents();
				if (runtime.isSessionRunning()) {
					runtime.frame(listener, graphics);
				} else {
					graphics.resetDeltaTime();
					Thread.sleep(IDLE_SLEEP_MILLIS);
				}
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Throwable t) {
			error(TAG, "Render thread failed", t);
		} finally {
			try {
				if (created) {
					listener.pause();
					notifyLifecycle(true);
					listener.dispose();
					for (LifecycleListener l : lifecycleListeners) l.dispose();
				}
			} catch (Throwable t) {
				error(TAG, "dispose failed", t);
			}
			runtime.dispose();
			Xr.session = null;
			Xr.input = null;
			egl.destroy();
			Gdx.app.log(TAG, "Render thread finished");
			if (!stopRequested) runOnUiThread(this::finish);
		}
	}

	private void dispatchLifecycle () {
		while (true) {
			Boolean pause;
			synchronized (this) {
				if (pendingLifecycle.size == 0) return;
				pause = pendingLifecycle.removeIndex(0);
			}
			if (pause) {
				listener.pause();
				notifyLifecycle(true);
			} else {
				notifyLifecycle(false);
				listener.resume();
			}
		}
	}

	private void notifyLifecycle (boolean pause) {
		LifecycleListener[] items = lifecycleListeners.begin();
		for (int i = 0, n = lifecycleListeners.size; i < n; i++) {
			if (pause) items[i].pause();
			else items[i].resume();
		}
		lifecycleListeners.end();
	}

	private void runRunnables () {
		synchronized (runnables) {
			executedRunnables.clear();
			executedRunnables.addAll(runnables);
			runnables.clear();
		}
		for (int i = 0; i < executedRunnables.size; i++) executedRunnables.get(i).run();
	}

	// --- Activity lifecycle ---

	@Override
	protected void onPause () {
		if (audio != null) audio.pause();
		synchronized (this) {
			pendingLifecycle.add(Boolean.TRUE);
		}
		super.onPause();
	}

	@Override
	protected void onResume () {
		super.onResume();
		if (audio != null) audio.resume();
		// the first onResume follows initialize(): create() already implies "resumed"
		if (resumedOnce) {
			synchronized (this) {
				pendingLifecycle.add(Boolean.FALSE);
			}
		}
		resumedOnce = true;
	}

	@Override
	protected void onDestroy () {
		stopRequested = true;
		if (renderThread != null) {
			try {
				renderThread.join(3000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		if (audio != null) audio.dispose();
		super.onDestroy();
	}

	// --- Application ---

	@Override
	public ApplicationListener getApplicationListener () {
		return listener;
	}

	@Override
	public Graphics getGraphics () {
		return graphics;
	}

	@Override
	public Audio getAudio () {
		return audio;
	}

	@Override
	public Input getInput () {
		return input;
	}

	@Override
	public Files getFiles () {
		return files;
	}

	/** @return {@code null}: networking is not available in the XR backend yet */
	@Override
	public Net getNet () {
		return null;
	}

	@Override
	public void log (String tag, String message) {
		if (logLevel >= LOG_INFO) logger.log(tag, message);
	}

	@Override
	public void log (String tag, String message, Throwable exception) {
		if (logLevel >= LOG_INFO) logger.log(tag, message, exception);
	}

	@Override
	public void error (String tag, String message) {
		if (logLevel >= LOG_ERROR) logger.error(tag, message);
	}

	@Override
	public void error (String tag, String message, Throwable exception) {
		if (logLevel >= LOG_ERROR) logger.error(tag, message, exception);
	}

	@Override
	public void debug (String tag, String message) {
		if (logLevel >= LOG_DEBUG) logger.debug(tag, message);
	}

	@Override
	public void debug (String tag, String message, Throwable exception) {
		if (logLevel >= LOG_DEBUG) logger.debug(tag, message, exception);
	}

	@Override
	public void setLogLevel (int logLevel) {
		this.logLevel = logLevel;
	}

	@Override
	public int getLogLevel () {
		return logLevel;
	}

	@Override
	public void setApplicationLogger (ApplicationLogger applicationLogger) {
		logger = applicationLogger;
	}

	@Override
	public ApplicationLogger getApplicationLogger () {
		return logger;
	}

	@Override
	public ApplicationType getType () {
		return ApplicationType.Android;
	}

	@Override
	public int getVersion () {
		return Build.VERSION.SDK_INT;
	}

	@Override
	public long getJavaHeap () {
		return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
	}

	@Override
	public long getNativeHeap () {
		return Debug.getNativeHeapAllocatedSize();
	}

	@Override
	public Preferences getPreferences (String name) {
		return new AndroidPreferences(getSharedPreferences(name, MODE_PRIVATE));
	}

	@Override
	public Clipboard getClipboard () {
		return clipboard;
	}

	@Override
	public void postRunnable (Runnable runnable) {
		synchronized (runnables) {
			runnables.add(runnable);
		}
	}

	/** Asks the OpenXR runtime to end the session; the app finishes once the session is EXITING. */
	@Override
	public void exit () {
		exitRequested = true;
	}

	@Override
	public void addLifecycleListener (LifecycleListener listener) {
		lifecycleListeners.add(listener);
	}

	@Override
	public void removeLifecycleListener (LifecycleListener listener) {
		lifecycleListeners.removeValue(listener, true);
	}
}
