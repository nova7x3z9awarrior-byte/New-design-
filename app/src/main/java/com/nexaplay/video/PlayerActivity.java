package com.nexaplay.video;

import android.app.Dialog;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.util.Rational;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import dev.jdtech.mpv.MPVLib;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PlayerActivity extends AppCompatActivity implements PlayerOverlayHelper.Host {

    private static final int ACCENT_LIME = 0xFFFF5436;
    private static final int ACCENT_LIME_SOFT = 0xFF261411;
    private static final int INK_ON_LIME = 0xFFFFFFFF;
    private static final int CORAL_RED = 0xFFFF453A;

    private static final String ACTION_PIP_CONTROL = "com.nexaplay.video.PIP_CONTROL";
    private static final String EXTRA_PIP_CMD = "pip_cmd";
    private static final int PIP_CMD_PLAY_PAUSE = 1;
    private static final int PIP_CMD_PREV = 2;
    private static final int PIP_CMD_NEXT = 3;

    // libmpv Engine
    @Nullable private MPVLib mpv;
    @Nullable private Surface mpvSurface;
    private boolean mpvInitialized = false;
    private boolean mpvSurfaceAttached = false;
    private boolean mpvObserverAttached = false;
    private boolean expectEndFileFromReplace = false;
    private final NexaAudioFxHelper audioFxHelper = NexaPlaybackEngineHolder.get().audioFxHelper;

    // Views
    private FrameLayout videoStageContainer;
    private TextureView mpvTextureView;
    private PrefsManager prefs;
    private VaultManager vaultManager;

    private RelativeLayout controlsOverlay, lockOverlay;
    private LinearLayout topArea, topHudPill, seekHudContainer, topHeaderLandscape, topHeaderPortrait,
            topRightIconsLand, topRightIconsPort, floatingActionsRow, bottomDockCard, centerTransportGroup, timeRow;
    private LinearLayout btnStartOver, btnStartOverMain, bottomControls;
    private FrameLayout seekBarRow;
    private View nightOverlay;
    private SubtitleOverlayView subtitleOverlay;
    private TextView tvPlayerTitleLand, tvPlayerTitlePort, tvCurrentTime, tvRemainingTime, tvGestureHud, tvFastBadge, tvAbBadge;
    private TextView tvTopHudPercent, tvSeekTarget, tvSeekDelta, tvLeftSeekHud, tvRightSeekHud, tvResumeFromTime;
    private ImageView btnPlayPause, btnLockScreen, btnUnlock, ivTopHudIcon;
    private ImageView btnPrevVideo, btnNextVideo, btnRewind10, btnForward10, btnFullscreen;
    private ImageView btnPlayerBackLand, btnQueueLand, btnScreenshotLand, btnMuteLand, btnRotateLand;
    private ImageView btnPlayerBackPort, btnQueuePort, btnRotatePort, btnMutePort, btnScreenshotPort;
    private ImageView btnFloatAudio, btnFloatSub, btnFloatBgPlay, btnFloatPip, btnFloatSpeed, btnFloatTools;
    private ImageView btnResumeSettings, btnDismissStartOver;
    private SeekBar seekBar;

    // Playback & UI state
    private boolean isLocked = false, kidsLock = false, isBgPlay = false, isNightMode = false, isMirrored = false;
    private boolean isMuted = false, isDraggingSeek = false, isSwipeSeeking = false, isLongPressing = false, pendingResumeApplied = false;
    private boolean sleepAtEnd = false, sleepAtQueueEnd = false, launchedFromResume = false;
    private boolean isModalOpen = false, hasStartedPlayback = false, surfacesCreated = false;
    private boolean resumeSeekPending = false, startOverAvailable = false;
    private boolean voutReceived = false, fallbackAttempted = false, autoLangApplied = false;
    private boolean isPausedByUser = false, videoDisplayEnabled = true, shortcutsEnabled = true;
    private boolean pausedByTransientFocus = false, isEnded = false;
    private boolean hasAudioFocus = false;
    private boolean leftToBackground = false, resumeAfterBackground = false, pendingPausedFrameRefresh = false;
    private boolean wasInPipMode = false, pendingPipExitCheck = false, detachedToBgService = false;
    private boolean pipSessionActive = false, showControlsAfterPipExpand = false;
    private boolean hudControlsShowing = false;
    private boolean embeddedBitmapSubActive = false;
    private final ArrayList<WeakReference<Dialog>> activeDialogs = new ArrayList<>();
    private android.animation.ObjectAnimator startOverAlphaAnim = null, startOverTransYAnim = null;

    private int mpvVideoWidth = 0, mpvVideoHeight = 0;
    private float mpvPixelRatio = 1.0f;
    private String activePlayPath = null;
    private String activeKeyPath = null;
    private int modalToken = 0, lastTopInset = 0, lastBottomInset = 0, lastLeftInset = 0, lastRightInset = 0;
    private long pendingResumeMs = 0, audioDelayMs = 0, subDelayMs = 0, totalLen = 0, lastKnownPosMs = 0;
    private long abStartMs = -1L, abEndMs = -1L;
    private long lastSwitchAtMs = 0, dblTapAccumMs = 0, dblTapExpireAt = 0;
    private long lastDragSeekDispatchMs = 0L;
    private int dblTapDir = 0, playbackSeq = 0, subSpeedPercent = 100;
    private int decoderMode = 0, activeDecoder = MediaProbeHelper.DECODER_HW, activeEngineSlot = MediaProbeHelper.SLOT_MPV_HW, triedDecoderSlotsMask = 0;
    private int repeatMode = 0, ratioMode = 0, volumeBoost = 100, eqPresetIndex = 0, videoRotationDeg = 0;
    private float zoomScale = 1.0f, currentSpeed = 1.0f;
    private File tempVaultFile = null, tempSubFile = null, tempAudioFile = null, tempIntentVideoFile = null;
    private VideoItem activeVaultItem = null;
    private MediaProbeHelper.ProbeInfo currentProbe = null;
    private List<SubtitleCueParser.Cue> activeExternalCues = null;
    private String externalSubtitleName = null;
    private boolean usingExternalSubtitle = false;
    private PreloadedSubtitles lastPreloadedSubs = null;

    private static final class PreloadedSubtitles {
        final ArrayList<File> files;
        @Nullable final File primaryFile;
        @Nullable final List<SubtitleCueParser.Cue> primaryCues;

        PreloadedSubtitles(ArrayList<File> files, @Nullable File primaryFile, @Nullable List<SubtitleCueParser.Cue> primaryCues) {
            this.files = files;
            this.primaryFile = primaryFile;
            this.primaryCues = primaryCues;
        }
    }

    private static final class RestoreContext {
        final long posMs;
        final boolean autoPlay;
        final int ratioMode;
        final float zoomScale;
        final int rotationDeg;
        final boolean mirrored;
        final long audioDelayMs;
        final long subDelayMs;
        final boolean startOverAvailable;
        final int forcedDecoder;
        @Nullable final List<SubtitleCueParser.Cue> externalCues;
        @Nullable final String externalSubtitleName;
        final boolean usingExternalSubtitle;
        @Nullable final PreloadedSubtitles preloadedSubs;

        RestoreContext(long posMs, boolean autoPlay, int ratioMode, float zoomScale, int rotationDeg,
                       boolean mirrored, long audioDelayMs, long subDelayMs, boolean startOverAvailable,
                       int forcedDecoder, @Nullable List<SubtitleCueParser.Cue> externalCues,
                       @Nullable String externalSubtitleName, boolean usingExternalSubtitle,
                       @Nullable PreloadedSubtitles preloadedSubs) {
            this.posMs = posMs;
            this.autoPlay = autoPlay;
            this.ratioMode = ratioMode;
            this.zoomScale = zoomScale;
            this.rotationDeg = rotationDeg;
            this.mirrored = mirrored;
            this.audioDelayMs = audioDelayMs;
            this.subDelayMs = subDelayMs;
            this.startOverAvailable = startOverAvailable;
            this.forcedDecoder = forcedDecoder;
            this.externalCues = externalCues;
            this.externalSubtitleName = externalSubtitleName;
            this.usingExternalSubtitle = usingExternalSubtitle;
            this.preloadedSubs = preloadedSubs;
        }
    }

    private AudioManager.OnAudioFocusChangeListener focusListener;
    @Nullable private AudioFocusRequest audioFocusRequestObj;
    private MediaSession mediaSession;
    private boolean noisyReceiverRegistered = false;
    private boolean pipReceiverRegistered = false;

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent != null ? intent.getAction() : null)) {
                if (prefs != null && prefs.isPauseOnNoisy() && isPlaybackRunning()) {
                    pausePlayback();
                    showHud("Headphones disconnected — Paused");
                }
            }
        }
    };

    private final BroadcastReceiver pipControlReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || !ACTION_PIP_CONTROL.equals(intent.getAction())) return;
            int cmd = intent.getIntExtra(EXTRA_PIP_CMD, 0);
            if (cmd == PIP_CMD_PLAY_PAUSE) {
                if (isPlaybackRunning() || (!isPausedByUser && !isEnded)) pausePlayback();
                else resumePlayback();
            } else if (cmd == PIP_CMD_PREV) {
                switchPrevVideo();
            } else if (cmd == PIP_CMD_NEXT) {
                switchNextVideo();
            }
        }
    };

    private final ExecutorService playerBgExec = Executors.newSingleThreadExecutor();
    private final SeekCoordinator seekCoordinator = new SeekCoordinator();
    private Runnable pendingPlayStartRun = null;
    private Runnable pendingPausedFramePauseRun = null;
    private final Runnable seekFlushRun = this::flushPendingSeek;
    private final Runnable hwFallbackWatchdogRun = this::checkHwFallbackWatchdog;
    private final Runnable audioFallbackWatchdogRun = this::checkAudioFallbackWatchdog;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final NexaPlaybackEngineHolder.AttachedPlayerCallbacks holderCallbacks =
            new NexaPlaybackEngineHolder.AttachedPlayerCallbacks() {
                @Override public void onServicePlayPause() {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed() || !hasActivePlayer()) return;
                        if (isPlaybackRunning() || (!isPausedByUser && !isEnded)) pausePlayback();
                        else resumePlayback();
                    });
                }
                @Override public void onServiceNext() { runOnUiThread(PlayerActivity.this::switchNextVideo); }
                @Override public void onServicePrev() { runOnUiThread(PlayerActivity.this::switchPrevVideo); }
                @Override public void onServiceCloseRequested() {
                    runOnUiThread(() -> {
                        detachedToBgService = false;
                        NexaPlaybackEngineHolder.get().stopAndReleaseAll(PlayerActivity.this);
                        finishAndRemoveTask();
                    });
                }
            };

    private final Runnable extSubtitleTickRun = new Runnable() {
        @Override public void run() {
            if (isFinishing() || isDestroyed() || !hasActivePlayer()) return;
            if (!usingExternalSubtitle || activeExternalCues == null) return;
            long pos = getCurrentPositionMs();
            long now = SystemClock.elapsedRealtime();
            if (!seekCoordinator.shouldIgnoreTimeChanged(pos, now)) {
                updateExternalSubtitleAt(pos);
            }
            if (isPlaybackRunning()) {
                handler.postDelayed(this, 60L);
            }
        }
    };

    private final MPVLib.EventObserver mpvObserver = new MPVLib.EventObserver() {
        @Override public void eventProperty(@NonNull String property) {}

        @Override public void eventProperty(@NonNull String property, long value) {
            handler.post(() -> {
                if (isFinishing() || isDestroyed() || mpv == null || !mpvInitialized) return;
                if ("video-params/w".equals(property) || "video-params/h".equals(property)) {
                    refreshMpvVideoDimensions();
                } else if ("track-list/count".equals(property)) {
                    if (!autoLangApplied && value > 0) {
                        applySavedOrPreferredMpvTracks();
                    }
                }
            });
        }

        @Override public void eventProperty(@NonNull String property, double value) {
            handler.post(() -> {
                if (isFinishing() || isDestroyed() || mpv == null || !mpvInitialized) return;
                if ("time-pos".equals(property)) {
                    long t = Math.max(0L, Math.round(value * 1000.0));
                    lastKnownPosMs = t;
                    long now = SystemClock.elapsedRealtime();
                    if (abStartMs >= 0L && abEndMs > abStartMs + 500L && t >= abEndMs) {
                        requestSeek(abStartMs, true, true, true);
                        t = abStartMs;
                    }
                    if (usingExternalSubtitle && activeExternalCues != null) {
                        updateExternalSubtitleAt(t);
                    }
                    if (!isDraggingSeek && !isSwipeSeeking && !seekCoordinator.shouldIgnoreTimeChanged(t, now)) {
                        if (seekBar != null) seekBar.setProgress((int) t);
                        if (tvCurrentTime != null) tvCurrentTime.setText(fmt(t));
                        if (tvRemainingTime != null) tvRemainingTime.setText(formatEndTime(t, totalLen));
                    }
                } else if ("duration".equals(property)) {
                    long len = Math.max(0L, Math.round(value * 1000.0));
                    if (len > 0L && len != totalLen) {
                        totalLen = len;
                        if (seekBar != null) seekBar.setMax((int) len);
                        if (tvRemainingTime != null) tvRemainingTime.setText(formatEndTime(lastKnownPosMs, totalLen));
                        syncStateToEngineHolder();
                    }
                } else if ("video-params/par".equals(property)) {
                    refreshMpvVideoDimensions();
                }
            });
        }

        @Override public void eventProperty(@NonNull String property, boolean value) {
            handler.post(() -> {
                if (isFinishing() || isDestroyed() || mpv == null || !mpvInitialized) return;
                if ("pause".equals(property)) {
                    if (pendingPausedFrameRefresh) {
                        if (value && btnPlayPause != null) btnPlayPause.setImageResource(R.drawable.ic_play);
                        return;
                    }
                    isPausedByUser = value;
                    if (!value) isEnded = false;
                    if (btnPlayPause != null) btnPlayPause.setImageResource(value ? R.drawable.ic_play : R.drawable.ic_pause);
                    updateMediaSessionState(value ? PlaybackState.STATE_PAUSED : PlaybackState.STATE_PLAYING);
                    if (!value) scheduleExtSubtitleTickIfNeeded();
                    else handler.removeCallbacks(extSubtitleTickRun);
                    syncStateToEngineHolder();
                    if (NexaPlaybackEngineHolder.get().bgServiceActive) {
                        NexaPlaybackService.updateIfRunning(PlayerActivity.this);
                    }
                    updatePipParams();
                } else if ("eof-reached".equals(property)) {
                    if (value && hasStartedPlayback && !isEnded && !expectEndFileFromReplace) {
                        handlePlaybackEnded();
                    }
                }
            });
        }

        @Override public void eventProperty(@NonNull String property, @NonNull String value) {
            handler.post(() -> {
                if (isFinishing() || isDestroyed() || mpv == null || !mpvInitialized) return;
                if ("sub-text".equals(property)) {
                    if (!usingExternalSubtitle && !embeddedBitmapSubActive && subtitleOverlay != null) {
                        subtitleOverlay.setSubtitleText(value);
                    }
                } else if ("hwdec-current".equals(property)) {
                    if (!value.isEmpty()) {
                        voutReceived = true;
                        handler.removeCallbacks(hwFallbackWatchdogRun);
                    }
                }
            });
        }

        @Override public void event(int eventId) {
            handler.post(() -> {
                if (isFinishing() || isDestroyed() || mpv == null || !mpvInitialized) return;
                if (eventId == MPVLib.MpvEvent.MPV_EVENT_START_FILE) {
                    expectEndFileFromReplace = false;
                } else if (eventId == MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED) {
                    expectEndFileFromReplace = false;
                    onMpvFileLoaded();
                } else if (eventId == MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG) {
                    voutReceived = true;
                    handler.removeCallbacks(hwFallbackWatchdogRun);
                    refreshMpvVideoDimensions();
                } else if (eventId == MPVLib.MpvEvent.MPV_EVENT_AUDIO_RECONFIG) {
                    handler.removeCallbacks(audioFallbackWatchdogRun);
                } else if (eventId == MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART) {
                    voutReceived = true;
                    handler.removeCallbacks(hwFallbackWatchdogRun);
                    if (pendingPausedFrameRefresh) {
                        pendingPausedFrameRefresh = false;
                        isPausedByUser = true;
                        try { mpv.setPropertyBoolean("pause", true); } catch (Exception ignored) {}
                        applyMpvVolumeAndMute();
                        if (btnPlayPause != null) btnPlayPause.setImageResource(R.drawable.ic_play);
                        updateMediaSessionState(PlaybackState.STATE_PAUSED);
                    }
                    syncStateToEngineHolder();
                } else if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) {
                    if (expectEndFileFromReplace) {
                        expectEndFileFromReplace = false;
                        return;
                    }
                    handler.removeCallbacks(hwFallbackWatchdogRun);
                    handler.removeCallbacks(audioFallbackWatchdogRun);
                    Boolean eof = safeGetMpvBoolean("eof-reached");
                    if (Boolean.TRUE.equals(eof)) {
                        if (!isEnded) handlePlaybackEnded();
                    } else if (hasStartedPlayback && !voutReceived && !isEnded) {
                        if (!triggerNextDecoderFallback("mpv_end_error")) {
                            Toast.makeText(PlayerActivity.this, "Playback error — format not supported", Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            });
        }
    };

    private final TextureView.SurfaceTextureListener mpvSurfaceListener = new TextureView.SurfaceTextureListener() {
        @Override public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surfaceTexture, int width, int height) {
            if (mpvSurface != null) {
                try { mpvSurface.release(); } catch (Exception ignored) {}
            }
            mpvSurface = new Surface(surfaceTexture);
            surfacesCreated = true;
            attachMpvSurfaceToEngine(width, height);
            resizeMpvTextureView();
            applyVideoTransform();
            if (pendingPlayStartRun != null) {
                pendingPlayStartRun.run();
            } else if (hasStartedPlayback && leftToBackground) {
                handleMpvSurfacesRestoredFromBackground();
            }
        }

        @Override public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surfaceTexture, int width, int height) {
            if (mpv != null && mpvInitialized && mpvSurfaceAttached && width > 0 && height > 0) {
                try { mpv.setPropertyString("android-surface-size", width + "x" + height); } catch (Exception ignored) {}
            }
            resizeMpvTextureView();
            applyVideoTransform();
        }

        @Override public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surfaceTexture) {
            surfacesCreated = false;
            detachMpvSurfaceFromEngine();
            if (mpvSurface != null) {
                try { mpvSurface.release(); } catch (Exception ignored) {}
                mpvSurface = null;
            }
            return true;
        }

        @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surfaceTexture) {}
    };

    private final Runnable hideUnlockRun = () -> {
        if (!isFinishing() && !isDestroyed() && btnUnlock != null && isLocked) {
            btnUnlock.setVisibility(View.GONE);
        }
    };
    private final Runnable hideStartOverRun = () -> hideStartOverPill(true);
    private final Runnable pipDismissCleanupRun = () -> {
        if (isFinishing() || isDestroyed() || isChangingConfigurations()) return;
        boolean pip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode();
        boolean isStarted = getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED);
        if (!pip && !isStarted && (pendingPipExitCheck || pipSessionActive || wasInPipMode)) {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            boolean screenOn = pm == null || pm.isInteractive();
            if (screenOn) {
                terminatePipSessionAndAudio();
            }
        }
    };
    private final Runnable hideRun = () -> {
        if (!isFinishing() && !isDestroyed() && !isModalOpen && controlsOverlay != null && isPlaybackRunning()) {
            hudControlsShowing = false;
            controlsOverlay.animate().cancel();
            controlsOverlay.setAlpha(1f);
            controlsOverlay.setVisibility(View.GONE);
            updateStartOverPosition(true);
            updateSubtitleHudClearanceForState(false, true);
            hideSystemUI();
        }
    };
    private final Runnable hideHudRun = () -> {
        if (!isDestroyed()) {
            topHudPill.setVisibility(View.GONE);
            seekHudContainer.setVisibility(View.GONE);
            tvGestureHud.setVisibility(View.GONE);
            tvLeftSeekHud.setVisibility(View.GONE);
            tvRightSeekHud.setVisibility(View.GONE);
        }
    };
    private final Runnable sleepStopRun = () -> {
        if (isPlaybackRunning()) {
            pausePlayback();
        }
        if (prefs != null && prefs.getSleepTimerAction() == 1) {
            finish();
        } else {
            showHud("Sleep Timer Paused Playback");
            showControls();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = new PrefsManager(this);
        applyInitialLaunchOrientation(getIntent());
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        setContentView(R.layout.activity_player);

        vaultManager = new VaultManager(this);
        decoderMode = prefs.getDecoderMode();
        volumeBoost = Math.min(prefs.getDefaultVolumeBoost(), prefs.getMaxVolumeLimit());
        eqPresetIndex = prefs.getEqPresetIndex();
        isBgPlay = prefs.isBgAudioDefault() || PlaylistHolder.startInBg;
        currentSpeed = prefs.getDefaultSpeed();
        if (prefs.isKidLockDefault()) {
            isLocked = true;
            kidsLock = true;
        }

        videoStageContainer = findViewById(R.id.videoStageContainer);
        mpvTextureView = findViewById(R.id.mpvTextureView);
        if (mpvTextureView != null) {
            mpvTextureView.setSurfaceTextureListener(mpvSurfaceListener);
        }
        nightOverlay = findViewById(R.id.nightOverlay);
        subtitleOverlay = findViewById(R.id.subtitleOverlay);
        controlsOverlay = findViewById(R.id.controlsOverlay);
        lockOverlay = findViewById(R.id.lockOverlay);
        topArea = findViewById(R.id.topArea);
        topHeaderLandscape = findViewById(R.id.topHeaderLandscape);
        topHeaderPortrait = findViewById(R.id.topHeaderPortrait);
        topRightIconsLand = findViewById(R.id.topRightIconsLand);
        topRightIconsPort = findViewById(R.id.topRightIconsPort);
        tvPlayerTitleLand = findViewById(R.id.tvPlayerTitleLand);
        tvPlayerTitlePort = findViewById(R.id.tvPlayerTitlePort);
        btnPlayerBackLand = findViewById(R.id.btnPlayerBackLand);
        btnQueueLand = findViewById(R.id.btnQueueLand);
        btnScreenshotLand = findViewById(R.id.btnScreenshotLand);
        btnMuteLand = findViewById(R.id.btnMuteLand);
        btnRotateLand = findViewById(R.id.btnRotateLand);
        btnPlayerBackPort = findViewById(R.id.btnPlayerBackPort);
        btnQueuePort = findViewById(R.id.btnQueuePort);
        btnRotatePort = findViewById(R.id.btnRotatePort);
        btnMutePort = findViewById(R.id.btnMutePort);
        btnScreenshotPort = findViewById(R.id.btnScreenshotPort);
        topHudPill = findViewById(R.id.topHudPill);
        tvTopHudPercent = findViewById(R.id.tvTopHudPercent);
        ivTopHudIcon = findViewById(R.id.ivTopHudIcon);
        seekHudContainer = findViewById(R.id.seekHudContainer);
        tvSeekTarget = findViewById(R.id.tvSeekTarget);
        tvSeekDelta = findViewById(R.id.tvSeekDelta);
        tvLeftSeekHud = findViewById(R.id.tvLeftSeekHud);
        tvRightSeekHud = findViewById(R.id.tvRightSeekHud);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvRemainingTime = findViewById(R.id.tvRemainingTime);
        timeRow = findViewById(R.id.timeRow);
        tvGestureHud = findViewById(R.id.tvGestureHud);
        tvFastBadge = findViewById(R.id.tvFastBadge);
        tvAbBadge = findViewById(R.id.tvAbBadge);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnLockScreen = findViewById(R.id.btnLockScreen);
        btnUnlock = findViewById(R.id.btnUnlock);
        btnStartOver = findViewById(R.id.btnStartOver);
        btnStartOverMain = findViewById(R.id.btnStartOverMain);
        tvResumeFromTime = findViewById(R.id.tvResumeFromTime);
        btnResumeSettings = findViewById(R.id.btnResumeSettings);
        btnDismissStartOver = findViewById(R.id.btnDismissStartOver);
        bottomControls = findViewById(R.id.bottomControls);
        floatingActionsRow = findViewById(R.id.floatingActionsRow);
        btnFloatAudio = findViewById(R.id.btnFloatAudio);
        btnFloatSub = findViewById(R.id.btnFloatSub);
        btnFloatBgPlay = findViewById(R.id.btnFloatBgPlay);
        btnFloatPip = findViewById(R.id.btnFloatPip);
        btnFloatSpeed = findViewById(R.id.btnFloatSpeed);
        btnFloatTools = findViewById(R.id.btnFloatTools);
        seekBarRow = findViewById(R.id.seekBarRow);
        bottomDockCard = findViewById(R.id.bottomDockCard);
        centerTransportGroup = findViewById(R.id.centerTransportGroup);
        btnRewind10 = findViewById(R.id.btnRewind10);
        btnPrevVideo = findViewById(R.id.btnPrevVideo);
        btnNextVideo = findViewById(R.id.btnNextVideo);
        btnForward10 = findViewById(R.id.btnForward10);
        btnFullscreen = findViewById(R.id.btnFullscreen);
        seekBar = findViewById(R.id.seekBar);

        if (btnStartOver != null) btnStartOver.bringToFront();
        if (videoStageContainer != null) {
            videoStageContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                    resizeMpvTextureView();
                    applyVideoTransform();
                    if (subtitleOverlay != null) {
                        boolean pipNow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode();
                        subtitleOverlay.setDisplayScaleContext(pipNow, r - l, b - t);
                    }
                    updatePipParams();
                }
            });
        }
        if (subtitleOverlay != null) {
            subtitleOverlay.attachPrefs(prefs, new SubtitleOverlayView.Listener() {
                @Override public void onSubtitleSizePinched(int newSizeSp) {
                    showHud("Subtitle Size: " + newSizeSp + "sp");
                }
                @Override public void onSubtitlePositionChanged(float xNorm, float yNorm) {}
                @Override public void onSubtitleTapped() {
                    handleSingleTapSurface();
                }
            });
        }
        if (bottomControls != null) {
            bottomControls.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (hudControlsShowing && controlsOverlay != null && controlsOverlay.getVisibility() == View.VISIBLE
                        && ((b - t) != (ob - ot) || t != ot)) {
                    updateSubtitleHudClearance(false);
                    updateStartOverPosition(false);
                }
            });
        }
        if (seekBar != null) {
            seekBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (hudControlsShowing && controlsOverlay != null && controlsOverlay.getVisibility() == View.VISIBLE
                        && ((b - t) != (ob - ot) || t != ot)) {
                    updateSubtitleHudClearance(false);
                }
            });
        }

        tvFastBadge.setTextColor(ACCENT_LIME);
        if (tvAbBadge != null) tvAbBadge.setVisibility(View.GONE);

        applyTransparentPlayerSystemBars();

        View rootView = controlsOverlay.getParent() instanceof View ? (View) controlsOverlay.getParent() : controlsOverlay;
        ViewCompat.setOnApplyWindowInsetsListener(rootView, (v, insets) -> {
            Insets sys = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            lastTopInset = sys.top;
            lastBottomInset = sys.bottom;
            lastLeftInset = sys.left;
            lastRightInset = sys.right;

            if (topArea != null) {
                topArea.setPadding(sys.left, Math.max(UiHelper.dp(this, 8), sys.top + UiHelper.dp(this, 2)), sys.right, 0);
            }
            int lockMarginStart = sys.left + UiHelper.dp(this, 16);
            int lockMarginBottom = sys.bottom + UiHelper.dp(this, 12);
            if (bottomControls != null) {
                int hPad = UiHelper.dp(this, 16);
                int bPad = lockMarginBottom + getResources().getDimensionPixelSize(R.dimen.player_bottom_controls_padding_bottom);
                bottomControls.setPadding(sys.left + hPad, 0, sys.right + hPad, bPad);
            }
            if (btnUnlock != null && btnUnlock.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams ulp = (RelativeLayout.LayoutParams) btnUnlock.getLayoutParams();
                ulp.setMarginStart(lockMarginStart);
                ulp.bottomMargin = lockMarginBottom;
                btnUnlock.setLayoutParams(ulp);
            }
            if (btnStartOver != null && btnStartOver.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
                RelativeLayout.LayoutParams slp = (RelativeLayout.LayoutParams) btnStartOver.getLayoutParams();
                slp.setMarginStart(sys.left + UiHelper.dp(this, 16));
                slp.bottomMargin = sys.bottom + UiHelper.dp(this, 24);
                btnStartOver.setLayoutParams(slp);
            }
            if (topHudPill != null) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) topHudPill.getLayoutParams();
                int desiredTop = Math.max(UiHelper.dp(this, 16), sys.top + UiHelper.dp(this, 4));
                if (lp.topMargin != desiredTop) {
                    lp.topMargin = desiredTop;
                    topHudPill.setLayoutParams(lp);
                }
            }
            applyOrientationHudLayout();
            applyResponsivePlayerPanelLayout();
            updateSubtitleHudClearance(false);
            return insets;
        });
        hideControlsImmediately();

        boolean reattachIntent = getIntent() != null && getIntent().getBooleanExtra("reattach_bg_session", false);
        handleLaunchIntent(getIntent());
        setupButtons();
        registerNoisyReceiver();
        registerPipControlReceiver();
        setupGestures();

        NexaPlaybackEngineHolder.get().attachedCallbacks = holderCallbacks;

        if (tryAttachExistingBackgroundSession(reattachIntent)) {
            updateBgPlayTint();
            applyControlCustomizations();
            applyOrientationHudLayout();
            applyResponsivePlayerPanelLayout();
            if (isLocked) {
                hideControlsImmediately();
                hideStartOverPill(false);
                showUnlockBtnTemporarily();
            }
            return;
        }

        NexaPlaybackEngineHolder.get().stopAndReleaseAll(this);
        ensureMpvEngineCreated();
        setupMediaSession();
        updateBgPlayTint();
        applyControlCustomizations();
        applyOrientationHudLayout();
        applyResponsivePlayerPanelLayout();

        if (isLocked) {
            hideControlsImmediately();
            hideStartOverPill(false);
            showUnlockBtnTemporarily();
        }

        playCurrentIndex();
    }

    // --- LIBMPV ENGINE LIFECYCLE & PROPERTIES ---

    private boolean ensureMpvEngineCreated() {
        if (mpv != null && mpvInitialized) return true;
        try {
            mpv = MPVLib.create(getApplicationContext());
            mpv.setOptionString("config", "no");
            mpv.setOptionString("vo", "gpu");
            mpv.setOptionString("gpu-context", "android");
            mpv.setOptionString("opengl-es", "yes");
            mpv.setOptionString("hwdec", MediaProbeHelper.hwdecOptionForDecoder(activeDecoder));
            mpv.setOptionString("hwdec-codecs", "all");

            int aout = prefs.getAudioOutputMode();
            mpv.setOptionString("ao", aout == 1 ? "opensles" : "audiotrack");
            mpv.setOptionString("volume-max", "200");
            mpv.setOptionString("keep-open", "yes");
            mpv.setOptionString("save-position-on-quit", "no");
            mpv.setOptionString("ytdl", "no");
            mpv.setOptionString("sub-auto", "no");
            mpv.setOptionString("sub-visibility", "yes");
            String enc = prefs.getSubEncoding();
            if (!enc.isEmpty()) mpv.setOptionString("sub-codepage", enc);
            mpv.setOptionString("video-sync", "audio");
            mpv.setOptionString("hr-seek", "yes");
            mpv.setOptionString("hr-seek-framedrop", "yes");
            mpv.setOptionString("cache", "yes");
            mpv.setOptionString("demuxer-max-bytes", "32MiB");
            mpv.setOptionString("demuxer-max-back-bytes", "16MiB");
            if (prefs.isStereoMono()) {
                mpv.setOptionString("audio-channels", "mono");
            }
            String alang = prefs.getPreferredAudioLang().trim();
            if (!alang.isEmpty()) mpv.setOptionString("alang", alang);
            String slang = prefs.getPreferredSubLang().trim();
            if (!slang.isEmpty()) mpv.setOptionString("slang", slang);

            mpv.init();
            mpvInitialized = true;

            mpv.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE);
            mpv.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE);
            mpv.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG);
            mpv.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG);
            mpv.observeProperty("sub-text", MPVLib.MpvFormat.MPV_FORMAT_STRING);
            mpv.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64);
            mpv.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64);
            mpv.observeProperty("video-params/par", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE);
            mpv.observeProperty("hwdec-current", MPVLib.MpvFormat.MPV_FORMAT_STRING);
            mpv.observeProperty("track-list/count", MPVLib.MpvFormat.MPV_FORMAT_INT64);
            mpv.observeProperty("aid", MPVLib.MpvFormat.MPV_FORMAT_INT64);
            mpv.observeProperty("sid", MPVLib.MpvFormat.MPV_FORMAT_INT64);

            attachMpvObserver();
            attachMpvSurfaceIfAvailable();
            syncStateToEngineHolder();
            return true;
        } catch (Throwable t) {
            Toast.makeText(this, "libmpv error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    private void attachMpvObserver() {
        if (mpv != null && mpvInitialized && !mpvObserverAttached) {
            mpv.addObserver(mpvObserver);
            mpvObserverAttached = true;
        }
    }

    private void detachMpvObserver() {
        if (mpv != null && mpvObserverAttached) {
            try { mpv.removeObserver(mpvObserver); } catch (Exception ignored) {}
            mpvObserverAttached = false;
        }
    }

    private void attachMpvSurfaceIfAvailable() {
        if (mpvTextureView == null) return;
        if (mpvSurface == null && mpvTextureView.isAvailable() && mpvTextureView.getSurfaceTexture() != null) {
            mpvSurface = new Surface(mpvTextureView.getSurfaceTexture());
            surfacesCreated = true;
        }
        int w = mpvTextureView.getWidth();
        int h = mpvTextureView.getHeight();
        attachMpvSurfaceToEngine(w, h);
    }

    private void attachMpvSurfaceToEngine(int width, int height) {
        if (mpv == null || !mpvInitialized || mpvSurface == null) return;
        try {
            if (!mpvSurfaceAttached) {
                mpv.attachSurface(mpvSurface);
                mpvSurfaceAttached = true;
                NexaPlaybackEngineHolder.get().mpvSurfaceAttached = true;
            }
            if (width > 0 && height > 0) {
                mpv.setPropertyString("android-surface-size", width + "x" + height);
            }
            mpv.setPropertyString("vo", videoDisplayEnabled ? "gpu" : "null");
        } catch (Exception ignored) {}
    }

    private void detachMpvSurfaceFromEngine() {
        if (mpv == null || !mpvInitialized || !mpvSurfaceAttached) return;
        try {
            mpv.setPropertyString("vo", "null");
        } catch (Exception ignored) {}
        try {
            mpv.detachSurface();
        } catch (Exception ignored) {}
        mpvSurfaceAttached = false;
        NexaPlaybackEngineHolder.get().mpvSurfaceAttached = false;
    }

    private int safeGetMpvInt(String prop, int def) {
        if (mpv == null || !mpvInitialized) return def;
        try {
            Integer v = mpv.getPropertyInt(prop);
            return v != null ? v : def;
        } catch (Exception ignored) {
            return def;
        }
    }

    private double safeGetMpvDouble(String prop, double def) {
        if (mpv == null || !mpvInitialized) return def;
        try {
            Double v = mpv.getPropertyDouble(prop);
            return v != null ? v : def;
        } catch (Exception ignored) {
            return def;
        }
    }

    @Nullable
    private Boolean safeGetMpvBoolean(String prop) {
        if (mpv == null || !mpvInitialized) return null;
        try {
            return mpv.getPropertyBoolean(prop);
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean safeGetMpvBool(String prop, boolean def) {
        Boolean b = safeGetMpvBoolean(prop);
        return b != null ? b : def;
    }

    private String safeGetMpvString(String prop, String def) {
        if (mpv == null || !mpvInitialized) return def;
        try {
            String s = mpv.getPropertyString(prop);
            return s != null ? s : def;
        } catch (Exception ignored) {
            return def;
        }
    }

    private void refreshMpvVideoDimensions() {
        int vw = safeGetMpvInt("video-params/w", 0);
        int vh = safeGetMpvInt("video-params/h", 0);
        double par = safeGetMpvDouble("video-params/par", 1.0);
        if (vw > 0 && vh > 0) {
            mpvVideoWidth = vw;
            mpvVideoHeight = vh;
            mpvPixelRatio = par > 0.0 ? (float) par : 1.0f;
            updateItemDimensionsFromEngine(vw, vh);
            resizeMpvTextureView();
            applyVideoTransform();
            syncStateToEngineHolder();
            updatePipParams();
        }
    }

    private void onMpvFileLoaded() {
        if (mpv == null || !mpvInitialized) return;
        double durSec = safeGetMpvDouble("duration", 0.0);
        if (durSec > 0.0) {
            long len = Math.round(durSec * 1000.0);
            if (len > 0L && len != totalLen) {
                totalLen = len;
                if (seekBar != null) seekBar.setMax((int) len);
            }
        }
        applySavedOrPreferredMpvTracks();
        applyMpvVideoFilters();
        applyMpvStereoMode();
        applySavedMpvEqualizer();
        applySpeedToActiveEngine();
        applyMpvVolumeAndMute();
        if (audioDelayMs != 0L) {
            try { mpv.setPropertyDouble("audio-delay", audioDelayMs / 1000.0); } catch (Exception ignored) {}
        }
        if (subDelayMs != 0L) {
            try { mpv.setPropertyDouble("sub-delay", subDelayMs / 1000.0); } catch (Exception ignored) {}
        }

        if (!pendingResumeApplied && pendingResumeMs > 0L && (totalLen <= 0L || pendingResumeMs < totalLen - 1000L)) {
            pendingResumeApplied = true;
            resumeSeekPending = false;
            long curP = getCurrentPositionMs();
            if (Math.abs(curP - pendingResumeMs) > 2500L) {
                try {
                    mpv.command(new String[]{"seek", String.format(Locale.US, "%.3f", pendingResumeMs / 1000.0), "absolute"});
                } catch (Exception ignored) {}
            }
        } else {
            pendingResumeApplied = true;
            resumeSeekPending = false;
        }

        refreshMpvVideoDimensions();
        scheduleExtSubtitleTickIfNeeded();
        syncStateToEngineHolder();
        updatePipParams();
    }

    private void applyMpvVideoFilters() {
        if (mpv == null || !mpvInitialized || prefs == null) return;
        int br = clampMpvRange(Math.round((prefs.getVideoBrightness() - 1.0f) * 100f));
        int ct = clampMpvRange(Math.round((prefs.getVideoContrast() - 1.0f) * 100f));
        float stRaw = prefs.getVideoSaturation();
        int st = clampMpvRange(Math.round(stRaw <= 1.0f ? (stRaw - 1.0f) * 100f : (stRaw - 1.0f) * 50f));
        float gmRaw = prefs.getVideoGamma();
        int gm = clampMpvRange(Math.round(gmRaw <= 1.0f ? ((gmRaw - 1.0f) / 0.8f) * 100f : ((gmRaw - 1.0f) / 2.0f) * 100f));
        int hu = clampMpvRange(Math.round(prefs.getVideoHue() * (100f / 180f)));
        int deint = prefs.getDeinterlaceMode();
        String deintVal = deint == 1 ? "auto" : (deint == 2 ? "yes" : "no");
        try {
            mpv.setPropertyInt("brightness", br);
            mpv.setPropertyInt("contrast", ct);
            mpv.setPropertyInt("saturation", st);
            mpv.setPropertyInt("gamma", gm);
            mpv.setPropertyInt("hue", hu);
            mpv.setPropertyString("deinterlace", deintVal);
        } catch (Exception ignored) {}
    }

    private static int clampMpvRange(int val) {
        return Math.max(-100, Math.min(100, val));
    }

    private void applyMpvStereoMode() {
        if (mpv == null || !mpvInitialized || prefs == null) return;
        try {
            mpv.setPropertyString("audio-channels", prefs.isStereoMono() ? "mono" : "auto-safe");
        } catch (Exception ignored) {}
    }

    private void applyMpvVolumeAndMute() {
        if (mpv == null || !mpvInitialized) return;
        boolean silent = isMuted || pendingPausedFrameRefresh || isPausedByUser;
        double targetVol = silent ? 0.0 : Math.max(0, Math.min(200, volumeBoost));
        try {
            mpv.setPropertyDouble("volume", targetVol);
        } catch (Exception ignored) {}
    }

    private void applySavedMpvEqualizer() {
        if (prefs == null) return;
        int preset = prefs.getEqPresetIndex();
        eqPresetIndex = preset;
        if (preset == 0) {
            audioFxHelper.applyEqualizer(0, 0, 12f, null);
            return;
        }
        int bandCount = EqPresetHelper.getBandCount();
        float[] amps = new float[bandCount];
        float pre = 12f;
        if (preset > 0 && preset <= EqPresetHelper.getPresetCount()) {
            EqPresetHelper.Preset peq = EqPresetHelper.getPreset(preset - 1);
            pre = peq.preAmpDb;
            System.arraycopy(peq.bands, 0, amps, 0, Math.min(bandCount, peq.bands.length));
        } else {
            amps = prefs.getEqBandAmps(bandCount);
            pre = prefs.getEqPreAmp();
        }
        audioFxHelper.applyEqualizer(0, preset, pre, amps);
    }

    private boolean isBitmapSubtitleCodec(@Nullable String codec) {
        if (codec == null) return false;
        String c = codec.toLowerCase(Locale.US);
        return c.contains("pgs") || c.contains("dvd") || c.contains("dvb")
                || c.contains("xsub") || c.contains("hdmv");
    }

    private void syncMpvSubtitleRenderingMode() {
        if (mpv == null || !mpvInitialized) return;
        try {
            mpv.setPropertyString("sub-visibility", "yes");
            if (!usingExternalSubtitle && embeddedBitmapSubActive) {
                mpv.setPropertyString("sub-color", "1.0/1.0/1.0/1.0");
                mpv.setPropertyString("sub-border-color", "0.0/0.0/0.0/1.0");
                mpv.setPropertyString("sub-back-color", "0.0/0.0/0.0/0.5");
                mpv.setPropertyString("sub-ass-override", "no");
                if (subtitleOverlay != null) subtitleOverlay.setSubtitleText("");
            } else {
                // Hide libmpv's native text rasterizer so SubtitleOverlayView renders styled text captions cleanly
                mpv.setPropertyString("sub-color", "0.0/0.0/0.0/0.0");
                mpv.setPropertyString("sub-border-color", "0.0/0.0/0.0/0.0");
                mpv.setPropertyString("sub-back-color", "0.0/0.0/0.0/0.0");
                mpv.setPropertyString("sub-ass-override", "force");
            }
        } catch (Exception ignored) {}
    }

    private void applySavedOrPreferredMpvTracks() {
        if (autoLangApplied || mpv == null || !mpvInitialized || prefs == null) return;
        autoLangApplied = true;
        int trackCount = safeGetMpvInt("track-list/count", 0);

        // Audio selection
        String savedAud = activeKeyPath != null ? prefs.getSavedAudioTrackSpec(activeKeyPath) : null;
        if ("DISABLE".equals(savedAud)) {
            try { mpv.setPropertyString("aid", "no"); } catch (Exception ignored) {}
        } else if (savedAud != null && !savedAud.isEmpty()) {
            int matchId = findMatchingMpvTrackId(trackCount, true, savedAud);
            if (matchId >= 0) {
                try { mpv.setPropertyString("aid", String.valueOf(matchId)); } catch (Exception ignored) {}
            }
        } else {
            String alang = prefs.getPreferredAudioLang().trim().toLowerCase(Locale.US);
            if (!alang.isEmpty()) {
                int matchId = findMpvTrackIdByLanguage(trackCount, true, alang);
                if (matchId >= 0) {
                    try { mpv.setPropertyString("aid", String.valueOf(matchId)); } catch (Exception ignored) {}
                }
            }
        }

        // Subtitle selection
        String savedSub = activeKeyPath != null ? prefs.getSavedSubTrackSpec(activeKeyPath) : null;
        if (usingExternalSubtitle || "DISABLE".equals(savedSub)) {
            embeddedBitmapSubActive = false;
            try { mpv.setPropertyString("sid", "no"); } catch (Exception ignored) {}
            syncMpvSubtitleRenderingMode();
            return;
        }
        int chosenSid = -1;
        String chosenCodec = "";
        if (savedSub != null && !savedSub.isEmpty() && !savedSub.startsWith("EXT_")) {
            chosenSid = findMatchingMpvTrackId(trackCount, false, savedSub);
        } else {
            String slang = prefs.getPreferredSubLang().trim().toLowerCase(Locale.US);
            if (!slang.isEmpty()) {
                chosenSid = findMpvTrackIdByLanguage(trackCount, false, slang);
            }
        }
        if (chosenSid >= 0) {
            try { mpv.setPropertyString("sid", String.valueOf(chosenSid)); } catch (Exception ignored) {}
        }
        int activeSid = chosenSid >= 0 ? chosenSid : safeGetMpvInt("sid", -1);
        for (int i = 0; i < trackCount; i++) {
            if ("sub".equals(safeGetMpvString("track-list/" + i + "/type", ""))
                    && safeGetMpvInt("track-list/" + i + "/id", -1) == activeSid) {
                chosenCodec = safeGetMpvString("track-list/" + i + "/codec", "");
                break;
            }
        }
        embeddedBitmapSubActive = isBitmapSubtitleCodec(chosenCodec);
        syncMpvSubtitleRenderingMode();
    }

    private int findMpvTrackIdByLanguage(int trackCount, boolean isAudio, @NonNull String wantLangLower) {
        String wantType = isAudio ? "audio" : "sub";
        for (int i = 0; i < trackCount; i++) {
            if (!wantType.equals(safeGetMpvString("track-list/" + i + "/type", ""))) continue;
            int id = safeGetMpvInt("track-list/" + i + "/id", -1);
            if (id < 0) continue;
            String lang = safeGetMpvString("track-list/" + i + "/lang", "").trim().toLowerCase(Locale.US);
            String title = safeGetMpvString("track-list/" + i + "/title", "").trim().toLowerCase(Locale.US);
            if ((!lang.isEmpty() && lang.contains(wantLangLower))
                    || (!title.isEmpty() && title.contains(wantLangLower))) {
                return id;
            }
        }
        return -1;
    }

    private int findMatchingMpvTrackId(int trackCount, boolean isAudio, @NonNull String spec) {
        String wantType = isAudio ? "audio" : "sub";
        String[] parts = spec.split("\\|", -1);
        String wantLang = "";
        int wantId = -1;
        String wantLabel = "";
        if (spec.startsWith("MPV|") && parts.length >= 4) {
            wantLang = parts[1].trim().toLowerCase(Locale.US);
            try { wantId = Integer.parseInt(parts[2].trim()); } catch (Exception ignored) {}
            wantLabel = parts[3].trim().toLowerCase(Locale.US);
        } else if (spec.startsWith("EXO|") && parts.length >= 6) {
            wantLang = parts[1].trim().toLowerCase(Locale.US);
            wantLabel = parts[2].trim().toLowerCase(Locale.US);
        } else if (spec.startsWith("VLC|") && parts.length >= 3) {
            try { wantId = Integer.parseInt(parts[1].trim()); } catch (Exception ignored) {}
            wantLabel = parts[2].trim().toLowerCase(Locale.US);
        }
        for (int i = 0; i < trackCount; i++) {
            if (!wantType.equals(safeGetMpvString("track-list/" + i + "/type", ""))) continue;
            int id = safeGetMpvInt("track-list/" + i + "/id", -1);
            if (id < 0) continue;
            String lang = safeGetMpvString("track-list/" + i + "/lang", "").trim().toLowerCase(Locale.US);
            String title = safeGetMpvString("track-list/" + i + "/title", "").trim().toLowerCase(Locale.US);
            if (!wantLabel.isEmpty() && (title.equals(wantLabel) || title.contains(wantLabel))) {
                return id;
            }
            if (!wantLang.isEmpty() && lang.equalsIgnoreCase(wantLang)) {
                return id;
            }
        }
        if (wantId >= 0) {
            for (int i = 0; i < trackCount; i++) {
                if (wantType.equals(safeGetMpvString("track-list/" + i + "/type", ""))
                        && safeGetMpvInt("track-list/" + i + "/id", -1) == wantId) {
                    return wantId;
                }
            }
        }
        return -1;
    }

    private void updateExternalSubtitleAt(long mediaTimeMs) {
        if (subtitleOverlay == null || !usingExternalSubtitle || activeExternalCues == null) return;
        long subTimeMs = Math.round((mediaTimeMs - subDelayMs) * (subSpeedPercent / 100.0));
        subtitleOverlay.setSubtitleText(SubtitleCueParser.findActiveText(activeExternalCues, subTimeMs));
    }

    private void scheduleExtSubtitleTickIfNeeded() {
        handler.removeCallbacks(extSubtitleTickRun);
        if (usingExternalSubtitle && activeExternalCues != null && isPlaybackRunning()) {
            handler.postDelayed(extSubtitleTickRun, 60L);
        }
    }

    private void disableEmbeddedSubtitleTrack() {
        embeddedBitmapSubActive = false;
        if (mpv != null && mpvInitialized) {
            try { mpv.setPropertyString("sid", "no"); } catch (Exception ignored) {}
        }
        syncMpvSubtitleRenderingMode();
    }

    // --- AUDIO FOCUS POLICY ---

    private void ensureAudioFocusListener() {
        if (focusListener != null) return;
        focusListener = focusChange -> {
            if (isFinishing() || isDestroyed()) return;
            if (prefs != null && !prefs.isAudioFocus()) return;
            if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
                pausedByTransientFocus = false;
                hasAudioFocus = false;
                if (isPlaybackRunning() || !isPausedByUser) {
                    pausePlayback();
                }
            } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                    || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                if (isPlaybackRunning()) {
                    pausedByTransientFocus = true;
                    pausePlayback();
                }
            } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
                hasAudioFocus = true;
                if (pausedByTransientFocus && isPausedByUser) {
                    pausedByTransientFocus = false;
                    resumePlayback();
                }
            }
        };
    }

    private void requestManualAudioFocusIfEnabled() {
        boolean wantFocus = prefs == null || prefs.isAudioFocus();
        if (!wantFocus) {
            abandonManualAudioFocus();
            return;
        }
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        ensureAudioFocusListener();
        int res;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (audioFocusRequestObj == null) {
                android.media.AudioAttributes sysAttrs = new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build();
                audioFocusRequestObj = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(sysAttrs)
                        .setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(false)
                        .setOnAudioFocusChangeListener(focusListener, handler)
                        .build();
            }
            res = am.requestAudioFocus(audioFocusRequestObj);
        } else {
            res = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
        hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
        NexaPlaybackEngineHolder.get().focusListener = focusListener;
        NexaPlaybackEngineHolder.get().audioFocusRequestObj = audioFocusRequestObj;
        NexaPlaybackEngineHolder.get().hasAudioFocus = hasAudioFocus;
    }

    private void abandonManualAudioFocus() {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequestObj != null) {
                    am.abandonAudioFocusRequest(audioFocusRequestObj);
                } else if (focusListener != null) {
                    am.abandonAudioFocus(focusListener);
                }
            } catch (Exception ignored) {}
        }
        hasAudioFocus = false;
        NexaPlaybackEngineHolder.get().hasAudioFocus = false;
    }

    private void syncAudioFocusPolicy(boolean currentlyStartingOrPlaying) {
        boolean wantFocus = prefs == null || prefs.isAudioFocus();
        if (wantFocus && currentlyStartingOrPlaying) {
            requestManualAudioFocusIfEnabled();
        } else if (!wantFocus) {
            abandonManualAudioFocus();
        }
    }

    // --- PLAY / PAUSE / RESUME ---

    private boolean isPlaybackRunning() {
        if (mpv == null || !mpvInitialized || isEnded) return false;
        Boolean p = safeGetMpvBoolean("pause");
        return p != null && !p;
    }

    private void pausePlayback() {
        isPausedByUser = true;
        pendingPausedFrameRefresh = false;
        handler.removeCallbacks(pendingPausedFramePauseRun);
        handler.removeCallbacks(extSubtitleTickRun);
        handler.removeCallbacks(hideRun);
        if (btnPlayPause != null) btnPlayPause.setImageResource(R.drawable.ic_play);
        updateMediaSessionState(PlaybackState.STATE_PAUSED);
        if (mpv != null && mpvInitialized) {
            try { mpv.setPropertyBoolean("pause", true); } catch (Exception ignored) {}
            if (!pausedByTransientFocus) {
                abandonManualAudioFocus();
            }
        }
        syncStateToEngineHolder();
        if (NexaPlaybackEngineHolder.get().bgServiceActive) {
            NexaPlaybackService.updateIfRunning(this);
        }
        updatePipParams();
    }

    private void resumePlayback() {
        if (isEnded) {
            isEnded = false;
            if (mpv != null && mpvInitialized) {
                syncAudioFocusPolicy(true);
                isPausedByUser = false;
                try {
                    mpv.command(new String[]{"seek", "0", "absolute"});
                    mpv.setPropertyBoolean("pause", false);
                } catch (Exception ignored) {}
                applyMpvVolumeAndMute();
                if (btnPlayPause != null) btnPlayPause.setImageResource(R.drawable.ic_pause);
                updateMediaSessionState(PlaybackState.STATE_PLAYING);
                scheduleExtSubtitleTickIfNeeded();
                syncStateToEngineHolder();
                updatePipParams();
                return;
            }
            playCurrentIndex();
            return;
        }
        isPausedByUser = false;
        pausedByTransientFocus = false;
        pendingPausedFrameRefresh = false;
        handler.removeCallbacks(pendingPausedFramePauseRun);
        syncAudioFocusPolicy(true);
        if (mpv != null && mpvInitialized) {
            applySavedMpvEqualizer();
            applyMpvVolumeAndMute();
            try { mpv.setPropertyBoolean("pause", false); } catch (Exception ignored) {}
        }
        if (btnPlayPause != null) btnPlayPause.setImageResource(R.drawable.ic_pause);
        updateMediaSessionState(PlaybackState.STATE_PLAYING);
        scheduleExtSubtitleTickIfNeeded();
        syncStateToEngineHolder();
        if (NexaPlaybackEngineHolder.get().bgServiceActive) {
            NexaPlaybackService.updateIfRunning(this);
        }
        updatePipParams();
    }

    private void applyMuteState() {
        applyMpvVolumeAndMute();
        syncMuteUiOnly();
        syncStateToEngineHolder();
    }

    private void applyInitialLaunchOrientation(@Nullable Intent intent) {
        if (prefs == null) return;
        VideoItem item = null;
        if (PlaylistHolder.currentList != null && PlaylistHolder.currentIndex >= 0
                && PlaylistHolder.currentIndex < PlaylistHolder.currentList.size()) {
            item = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
        }
        if (item == null && intent != null) {
            int kw = intent.getIntExtra("known_width", 0);
            int kh = intent.getIntExtra("known_height", 0);
            if (kw > 0 && kh > 0) {
                VideoItem temp = new VideoItem();
                temp.width = kw;
                temp.height = kh;
                item = temp;
            }
        } else if (item != null && (item.width <= 0 || item.height <= 0) && intent != null) {
            int kw = intent.getIntExtra("known_width", 0);
            int kh = intent.getIntExtra("known_height", 0);
            if (kw > 0 && kh > 0) {
                item.width = kw;
                item.height = kh;
            }
        }
        applyResolvedOrientation(item);
    }

    private String resolveFolderName(VideoItem item) {
        if (item == null) return null;
        if (item.folderName != null && !item.folderName.isEmpty()) return item.folderName;
        if (item.path == null || item.path.startsWith("content://")) return null;
        File parent = new File(item.path).getParentFile();
        return parent != null ? parent.getName() : null;
    }

    private Boolean applyResolvedOrientation(VideoItem item) {
        int om = prefs.getOrientationMode();
        if (om == 1) {
            if (getRequestedOrientation() != ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }
            return Boolean.FALSE;
        }
        if (om == 2) {
            if (getRequestedOrientation() != ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
            }
            return Boolean.TRUE;
        }
        if (om == 3) {
            if (getRequestedOrientation() != ActivityInfo.SCREEN_ORIENTATION_SENSOR) {
                setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
            }
            return null;
        }
        if (item != null && item.width > 0 && item.height > 0) {
            boolean portrait = item.height > item.width;
            int targetOrient = portrait
                    ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
            if (getRequestedOrientation() != targetOrient) {
                setRequestedOrientation(targetOrient);
            }
            return portrait;
        }
        return null;
    }

    private void updateItemDimensionsFromEngine(int vw, int vh) {
        if (vw <= 0 || vh <= 0) return;
        if (prefs.getOrientationMode() == 0 && PlaylistHolder.currentList != null
                && PlaylistHolder.currentIndex >= 0 && PlaylistHolder.currentIndex < PlaylistHolder.currentList.size()) {
            VideoItem cur = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
            if (cur.width <= 0 || cur.height <= 0) {
                cur.width = vw;
                cur.height = vh;
                cur.orientationVerified = true;
                int targetOrient = vh > vw
                        ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                        : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
                if (getRequestedOrientation() != targetOrient) {
                    setRequestedOrientation(targetOrient);
                }
            }
        }
    }

    // --- HUD & LAYOUT HELPERS ---

    private void applyOrientationHudLayout() {
        boolean isPortrait = getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        if (topHeaderPortrait != null) topHeaderPortrait.setVisibility(isPortrait ? View.VISIBLE : View.GONE);
        if (topHeaderLandscape != null) topHeaderLandscape.setVisibility(isPortrait ? View.GONE : View.VISIBLE);
        if (floatingActionsRow != null) {
            floatingActionsRow.setVisibility(shortcutsEnabled ? View.VISIBLE : View.GONE);
            int iconSz = UiHelper.dp(this, isPortrait ? 36 : 40);
            int gap = UiHelper.dp(this, isPortrait ? 11 : 16);
            for (int i = 0; i < floatingActionsRow.getChildCount(); i++) {
                View c = floatingActionsRow.getChildAt(i);
                if (c.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) c.getLayoutParams();
                    lp.width = iconSz;
                    lp.height = iconSz;
                    lp.setMarginStart(i == 0 ? 0 : gap);
                    c.setLayoutParams(lp);
                }
            }
        }
        applyTransportButtonSpacing(isPortrait);
        updateBgPlayTint();
        syncMuteUiOnly();
    }

    private void applyTransportButtonSpacing(boolean isPortrait) {
        if (btnRewind10 != null) btnRewind10.setVisibility(isPortrait ? View.GONE : View.VISIBLE);
        if (btnForward10 != null) btnForward10.setVisibility(isPortrait ? View.GONE : View.VISIBLE);

        if (bottomDockCard != null && bottomDockCard.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams dlp = (FrameLayout.LayoutParams) bottomDockCard.getLayoutParams();
            int screenW = Math.max(1, getResources().getDisplayMetrics().widthPixels - lastLeftInset - lastRightInset - UiHelper.dp(this, 32));
            dlp.width = isPortrait ? Math.min(UiHelper.dp(this, 350), screenW) : ViewGroup.LayoutParams.WRAP_CONTENT;
            dlp.height = UiHelper.dp(this, 56);
            dlp.gravity = Gravity.CENTER_HORIZONTAL;
            bottomDockCard.setLayoutParams(dlp);
        }
        if (centerTransportGroup != null && centerTransportGroup.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams clp = (LinearLayout.LayoutParams) centerTransportGroup.getLayoutParams();
            clp.width = isPortrait ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT;
            clp.weight = isPortrait ? 1f : 0f;
            centerTransportGroup.setLayoutParams(clp);
            int hPad = UiHelper.dp(this, isPortrait ? 8 : 14);
            centerTransportGroup.setPadding(hPad, 0, hPad, 0);
        }

        int playGap = UiHelper.dp(this, isPortrait ? 20 : 14);
        int outerGap = UiHelper.dp(this, isPortrait ? 0 : 12);
        if (btnPlayPause != null && btnPlayPause.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) btnPlayPause.getLayoutParams();
            lp.setMarginStart(playGap);
            lp.setMarginEnd(playGap);
            btnPlayPause.setLayoutParams(lp);
        }
        if (btnPrevVideo != null && btnPrevVideo.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) btnPrevVideo.getLayoutParams();
            lp.setMarginStart(outerGap);
            btnPrevVideo.setLayoutParams(lp);
        }
        if (btnNextVideo != null && btnNextVideo.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) btnNextVideo.getLayoutParams();
            lp.setMarginEnd(outerGap);
            btnNextVideo.setLayoutParams(lp);
        }
    }

    private void applyResponsivePlayerPanelLayout() { updateStartOverPosition(false); }

    private void cancelStartOverAlphaAnim() {
        if (startOverAlphaAnim != null) {
            startOverAlphaAnim.cancel();
            startOverAlphaAnim = null;
        }
    }

    private void cancelStartOverTransYAnim() {
        if (startOverTransYAnim != null) {
            startOverTransYAnim.cancel();
            startOverTransYAnim = null;
        }
    }

    private void showStartOverPillIfNeeded() {
        handler.removeCallbacks(hideStartOverRun);
        if (btnStartOver == null) return;
        if (!startOverAvailable || isLocked || isModalOpen
                || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode())) {
            cancelStartOverAlphaAnim();
            cancelStartOverTransYAnim();
            btnStartOver.setVisibility(View.GONE);
            btnStartOver.setTranslationY(0f);
            return;
        }
        if (tvResumeFromTime != null) {
            boolean isLand = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            if (pendingResumeMs > 0L) {
                tvResumeFromTime.setText(isLand ? ("from " + fmt(pendingResumeMs)) : fmt(pendingResumeMs));
                tvResumeFromTime.setVisibility(View.VISIBLE);
            } else {
                tvResumeFromTime.setVisibility(View.GONE);
            }
        }
        cancelStartOverAlphaAnim();
        cancelStartOverTransYAnim();
        btnStartOver.setTranslationY(0f);
        btnStartOver.setAlpha(0f);
        btnStartOver.setVisibility(View.VISIBLE);
        btnStartOver.bringToFront();
        startOverAlphaAnim = android.animation.ObjectAnimator.ofFloat(btnStartOver, View.ALPHA, 0f, 1f);
        startOverAlphaAnim.setDuration(180L);
        startOverAlphaAnim.start();
        updateStartOverPosition(false);
        handler.postDelayed(hideStartOverRun, 5000L);
    }

    private void hideStartOverPill(boolean animate) {
        handler.removeCallbacks(hideStartOverRun);
        if (btnStartOver == null || btnStartOver.getVisibility() != View.VISIBLE) return;
        cancelStartOverAlphaAnim();
        if (animate) {
            startOverAlphaAnim = android.animation.ObjectAnimator.ofFloat(btnStartOver, View.ALPHA, btnStartOver.getAlpha(), 0f);
            startOverAlphaAnim.setDuration(180L);
            startOverAlphaAnim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    if (btnStartOver != null && btnStartOver.getAlpha() <= 0.05f) {
                        btnStartOver.setVisibility(View.GONE);
                        btnStartOver.setAlpha(1f);
                        btnStartOver.setTranslationY(0f);
                    }
                }
            });
            startOverAlphaAnim.start();
        } else {
            cancelStartOverTransYAnim();
            btnStartOver.setVisibility(View.GONE);
            btnStartOver.setAlpha(1f);
            btnStartOver.setTranslationY(0f);
        }
    }

    private void updateStartOverPosition(boolean animate) {
        if (btnStartOver == null || btnStartOver.getVisibility() != View.VISIBLE) return;
        if (!hudControlsShowing || controlsOverlay == null || controlsOverlay.getVisibility() != View.VISIBLE) {
            cancelStartOverTransYAnim();
            if (animate && Math.abs(btnStartOver.getTranslationY()) > 0.5f) {
                startOverTransYAnim = android.animation.ObjectAnimator.ofFloat(btnStartOver, View.TRANSLATION_Y, btnStartOver.getTranslationY(), 0f);
                startOverTransYAnim.setDuration(130L);
                startOverTransYAnim.start();
            } else {
                btnStartOver.setTranslationY(0f);
            }
            return;
        }
        btnStartOver.post(() -> {
            if (isFinishing() || isDestroyed() || btnStartOver == null || btnStartOver.getVisibility() != View.VISIBLE) return;
            if (!hudControlsShowing || controlsOverlay == null || controlsOverlay.getVisibility() != View.VISIBLE) {
                cancelStartOverTransYAnim();
                btnStartOver.setTranslationY(0f);
                return;
            }
            int[] startLoc = new int[2];
            btnStartOver.getLocationInWindow(startLoc);
            float restingBottomY = (startLoc[1] - btnStartOver.getTranslationY()) + btnStartOver.getHeight();
            int gap = UiHelper.dp(this, 10);
            float targetBottomY = restingBottomY;

            boolean needClearFloat = floatingActionsRow != null
                    && floatingActionsRow.getVisibility() == View.VISIBLE
                    && floatingActionsRow.getHeight() > 0
                    && (btnStartOver.getWidth() + floatingActionsRow.getWidth() + UiHelper.dp(this, 44) > controlsOverlay.getWidth());

            if (needClearFloat) {
                int[] fLoc = new int[2];
                floatingActionsRow.getLocationInWindow(fLoc);
                targetBottomY = fLoc[1] - gap;
            } else if (seekBarRow != null && seekBarRow.getHeight() > 0) {
                int[] seekLoc = new int[2];
                seekBarRow.getLocationInWindow(seekLoc);
                targetBottomY = seekLoc[1] - gap;
            }
            float desiredTransY = Math.min(0f, targetBottomY - restingBottomY);
            cancelStartOverTransYAnim();
            if (animate) {
                startOverTransYAnim = android.animation.ObjectAnimator.ofFloat(btnStartOver, View.TRANSLATION_Y, btnStartOver.getTranslationY(), desiredTransY);
                startOverTransYAnim.setDuration(180L);
                startOverTransYAnim.start();
            } else {
                btnStartOver.setTranslationY(desiredTransY);
            }
        });
    }

    private void updateSubtitleHudClearance(boolean animate) {
        updateSubtitleHudClearanceForState(hudControlsShowing, animate);
    }

    private void updateSubtitleHudClearanceForState(boolean hudShown, boolean animate) {
        if (subtitleOverlay == null) return;
        if (hudShown && seekBar != null && subtitleOverlay.getParent() instanceof View) {
            View parent = (View) subtitleOverlay.getParent();
            int pw = parent.getWidth();
            int ph = parent.getHeight();
            boolean layoutValid = seekBar.getHeight() > 0 && ph > 0 && seekBar.isLaidOut()
                    && bottomControls != null && bottomControls.isShown() && !bottomControls.isLayoutRequested();
            if (layoutValid) {
                int[] pLoc = new int[2];
                int[] sLoc = new int[2];
                parent.getLocationInWindow(pLoc);
                seekBar.getLocationInWindow(sLoc);
                int topObstacle = sLoc[1] - pLoc[1];
                if (seekBarRow != null && seekBarRow.getHeight() > 0) {
                    int[] rLoc = new int[2];
                    seekBarRow.getLocationInWindow(rLoc);
                    topObstacle = Math.min(topObstacle, rLoc[1] - pLoc[1]);
                }
                if (floatingActionsRow != null && floatingActionsRow.getVisibility() == View.VISIBLE && floatingActionsRow.getHeight() > 0) {
                    int[] fLoc = new int[2];
                    floatingActionsRow.getLocationInWindow(fLoc);
                    topObstacle = Math.min(topObstacle, fLoc[1] - pLoc[1]);
                }
                if (topObstacle > ph * 0.25f && topObstacle < ph) {
                    subtitleOverlay.updateHudClearance(topObstacle, true, animate);
                    return;
                }
            }
            if (pw > 0 && ph > 0 && bottomControls != null) {
                bottomControls.measure(
                        View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.AT_MOST));
                int measuredBottomH = bottomControls.getMeasuredHeight();
                int predictedTop = Math.max(0, ph - measuredBottomH + bottomControls.getPaddingTop());
                subtitleOverlay.updateHudClearance(predictedTop, true, animate);
            }
            seekBar.post(() -> {
                if (isFinishing() || isDestroyed() || subtitleOverlay == null) return;
                if (!hudControlsShowing || controlsOverlay == null || controlsOverlay.getVisibility() != View.VISIBLE) {
                    subtitleOverlay.updateHudClearance(-1, false, true);
                    return;
                }
                View p = (View) subtitleOverlay.getParent();
                if (p != null && seekBar.getHeight() > 0) {
                    int[] pLoc = new int[2];
                    int[] sLoc = new int[2];
                    p.getLocationInWindow(pLoc);
                    seekBar.getLocationInWindow(sLoc);
                    int topObstacle = sLoc[1] - pLoc[1];
                    if (seekBarRow != null && seekBarRow.getHeight() > 0) {
                        int[] rLoc = new int[2];
                        seekBarRow.getLocationInWindow(rLoc);
                        topObstacle = Math.min(topObstacle, rLoc[1] - pLoc[1]);
                    }
                    if (floatingActionsRow != null && floatingActionsRow.getVisibility() == View.VISIBLE && floatingActionsRow.getHeight() > 0) {
                        int[] fLoc = new int[2];
                        floatingActionsRow.getLocationInWindow(fLoc);
                        topObstacle = Math.min(topObstacle, fLoc[1] - pLoc[1]);
                    }
                    if (topObstacle > p.getHeight() * 0.25f && topObstacle < p.getHeight()) {
                        subtitleOverlay.updateHudClearance(topObstacle, true, false);
                    }
                }
            });
        } else {
            subtitleOverlay.updateHudClearance(-1, false, animate);
        }
    }

    private void hideControlsImmediately() {
        handler.removeCallbacks(hideRun);
        hudControlsShowing = false;
        if (controlsOverlay != null) {
            controlsOverlay.animate().cancel();
            controlsOverlay.setAlpha(1f);
            controlsOverlay.setVisibility(View.GONE);
        }
        updateStartOverPosition(false);
        updateSubtitleHudClearanceForState(false, true);
        hideSystemUI();
    }

    private void hideControlsOnTap() {
        handler.removeCallbacks(hideRun);
        hudControlsShowing = false;
        updateSubtitleHudClearanceForState(false, true);
        updateStartOverPosition(true);
        if (controlsOverlay != null && controlsOverlay.getVisibility() == View.VISIBLE) {
            controlsOverlay.animate().cancel();
            controlsOverlay.animate()
                    .alpha(0f)
                    .setDuration(130L)
                    .withEndAction(() -> {
                        if (!isFinishing() && !isDestroyed() && controlsOverlay != null) {
                            if (!hudControlsShowing) {
                                controlsOverlay.setVisibility(View.GONE);
                                controlsOverlay.setAlpha(1f);
                                updateSubtitleHudClearanceForState(false, false);
                                updateStartOverPosition(false);
                            }
                        }
                    })
                    .start();
        }
        hideSystemUI();
    }

    private void applyTransparentPlayerSystemBars() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
            getWindow().setStatusBarContrastEnforced(false);
        }
        WindowInsetsControllerCompat ic = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (ic != null) {
            ic.setAppearanceLightStatusBars(false);
            ic.setAppearanceLightNavigationBars(false);
        }
    }

    private void hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    private void showSystemBars() {
        applyTransparentPlayerSystemBars();
        boolean showClock = prefs == null || prefs.isShowPlayerClock();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                if (showClock) c.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                else {
                    c.hide(WindowInsets.Type.statusBars());
                    c.show(WindowInsets.Type.navigationBars());
                }
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            if (!showClock) flags |= View.SYSTEM_UI_FLAG_FULLSCREEN;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
    }

    @Override
    public int beginModal() {
        handler.removeCallbacks(hideRun);
        handler.removeCallbacks(hideHudRun);
        isModalOpen = true;
        hudControlsShowing = false;
        if (controlsOverlay != null) {
            controlsOverlay.animate().cancel();
            controlsOverlay.setAlpha(1f);
            controlsOverlay.setVisibility(View.GONE);
        }
        hideStartOverPill(false);
        updateSubtitleHudClearanceForState(false, false);
        if (topHudPill != null) topHudPill.setVisibility(View.GONE);
        if (seekHudContainer != null) seekHudContainer.setVisibility(View.GONE);
        if (tvGestureHud != null) tvGestureHud.setVisibility(View.GONE);
        if (tvLeftSeekHud != null) tvLeftSeekHud.setVisibility(View.GONE);
        if (tvRightSeekHud != null) tvRightSeekHud.setVisibility(View.GONE);
        hideSystemUI();
        return ++modalToken;
    }

    @Override
    public void endModal(int token) {
        if (token != modalToken) return;
        isModalOpen = false;
        if (isFinishing() || isDestroyed()) return;
        if (!isPlaybackRunning() && !isLocked) showControls();
        else {
            hudControlsShowing = false;
            if (controlsOverlay != null) {
                controlsOverlay.animate().cancel();
                controlsOverlay.setAlpha(1f);
                controlsOverlay.setVisibility(View.GONE);
            }
            updateSubtitleHudClearanceForState(false, true);
            hideSystemUI();
        }
    }

    @Override
    public void registerActiveDialog(Dialog dialog) {
        if (dialog == null) return;
        for (int i = activeDialogs.size() - 1; i >= 0; i--) {
            Dialog existing = activeDialogs.get(i).get();
            if (existing == null || !existing.isShowing()) {
                activeDialogs.remove(i);
            }
        }
        activeDialogs.add(new WeakReference<>(dialog));
    }

    private void dismissAllActiveDialogs() {
        modalToken++;
        isModalOpen = false;
        PlayerOverlayHelper.dismissAllOverlays(this, this);
        for (int i = activeDialogs.size() - 1; i >= 0; i--) {
            Dialog d = activeDialogs.get(i).get();
            if (d != null && d.isShowing()) {
                try {
                    d.dismiss();
                } catch (Exception ignored) {}
            }
        }
        activeDialogs.clear();
    }

    // --- MEDIA LOADING & PLAYBACK START ---

    private PreloadedSubtitles preloadSubtitlesForPath(@Nullable String playPath) {
        if (prefs == null || !prefs.isSubAutoLoad() || playPath == null || playPath.startsWith("content://")) return null;
        try {
            ArrayList<File> subs = MediaProbeHelper.findMatchingSubtitles(playPath);
            if (subs.isEmpty()) return null;
            File primarySub = subs.get(0);
            List<SubtitleCueParser.Cue> parsed = SubtitleCueParser.parse(primarySub, prefs.getSubEncoding());
            return new PreloadedSubtitles(subs, primarySub, parsed);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void playCurrentIndex() {
        if (PlaylistHolder.currentList == null || PlaylistHolder.currentList.isEmpty()) { finish(); return; }
        if (PlaylistHolder.currentIndex < 0) PlaylistHolder.currentIndex = 0;
        if (PlaylistHolder.currentIndex >= PlaylistHolder.currentList.size()) PlaylistHolder.currentIndex = 0;

        dismissAllActiveDialogs();
        if (isLocked) hideControlsImmediately();

        final int seq = ++playbackSeq;
        pendingPlayStartRun = null;
        handler.removeCallbacks(seekFlushRun);
        handler.removeCallbacks(hwFallbackWatchdogRun);
        handler.removeCallbacks(audioFallbackWatchdogRun);
        handler.removeCallbacks(pendingPausedFramePauseRun);
        handler.removeCallbacks(extSubtitleTickRun);
        seekCoordinator.reset();

        abStartMs = -1L;
        abEndMs = -1L;
        updateAbBadgeUi();

        volumeBoost = prefs != null ? Math.min(prefs.getDefaultVolumeBoost(), prefs.getMaxVolumeLimit()) : 100;
        isEnded = false;
        pausedByTransientFocus = false;
        voutReceived = false;
        fallbackAttempted = false;
        activeEngineSlot = MediaProbeHelper.SLOT_MPV_HW;
        triedDecoderSlotsMask = 0;
        autoLangApplied = false;
        embeddedBitmapSubActive = false;
        currentProbe = null;
        lastPreloadedSubs = null;
        activeExternalCues = null;
        externalSubtitleName = null;
        usingExternalSubtitle = false;
        mpvVideoWidth = 0;
        mpvVideoHeight = 0;
        mpvPixelRatio = 1.0f;
        lastKnownPosMs = 0L;
        if (subtitleOverlay != null) subtitleOverlay.setSubtitleText("");

        if (mpv != null && mpvInitialized && hasStartedPlayback) {
            try {
                expectEndFileFromReplace = true;
                mpv.setPropertyDouble("volume", 0.0);
                mpv.command(new String[]{"stop"});
            } catch (Exception ignored) {}
        }

        videoRotationDeg = 0;
        isMirrored = false;
        zoomScale = 1.0f;
        applyVideoTransform();

        VideoItem item = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
        PlaylistHolder.lastPlayedPath = item.path;
        updateTitleUi(item.title);
        dblTapExpireAt = 0;
        seekHudContainer.setVisibility(View.GONE);
        seekBar.setProgress(0);
        seekBar.setMax((int) Math.max(1000L, item.duration));
        totalLen = Math.max(0L, item.duration);
        tvCurrentTime.setText("00:00");
        tvRemainingTime.setText(formatEndTime(0, totalLen));
        cleanupVaultPlay();

        if (!item.isVaultItem && item.path != null) {
            prefs.addHistory(item.path, item.title);
            String folderKey = resolveFolderName(item);
            if (folderKey != null) prefs.setFolderLastVideo(folderKey, item.path);
            prefs.markWatched(item.path);
        }

        if (item.isVaultItem) {
            LinearLayout waitBox = new LinearLayout(this);
            waitBox.setOrientation(LinearLayout.HORIZONTAL);
            waitBox.setGravity(Gravity.CENTER_VERTICAL);
            int pad = UiHelper.dp(this, 20);
            waitBox.setPadding(pad, pad, pad, pad);
            ProgressBar pb = new ProgressBar(this);
            waitBox.addView(pb, new LinearLayout.LayoutParams(UiHelper.dp(this, 28), UiHelper.dp(this, 28)));
            TextView msg = new TextView(this);
            msg.setText("Preparing private video...");
            msg.setTextColor(0xFFF5F7FA);
            msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            msg.setPadding(UiHelper.dp(this, 16), 0, 0, 0);
            waitBox.addView(msg);
            AlertDialog waitDlg = UiHelper.showDialog(
                    UiHelper.dialogBuilder(this).setTitle("Opening Vault Item").setView(waitBox).setCancelable(false));
            registerActiveDialog(waitDlg);
            playerBgExec.execute(() -> {
                File f = vaultManager.getPlayableFile(item);
                MediaProbeHelper.ProbeInfo probe = (f != null && f.exists())
                        ? MediaProbeHelper.probeMedia(this, f.getAbsolutePath()) : null;
                applyProbeToItem(item, probe);
                PreloadedSubtitles preSubs = (f != null && f.exists())
                        ? preloadSubtitlesForPath(f.getAbsolutePath()) : null;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || seq != playbackSeq) {
                        if (waitDlg.isShowing()) waitDlg.dismiss();
                        return;
                    }
                    if (waitDlg.isShowing()) waitDlg.dismiss();
                    if (f != null && f.exists()) {
                        activeVaultItem = item;
                        if (f.getAbsolutePath().contains("/cache/")) tempVaultFile = f;
                        currentProbe = probe;
                        lastPreloadedSubs = preSubs;
                        Boolean desiredPortrait = applyResolvedOrientation(item);
                        startMediaInternal(f.getAbsolutePath(), item.path, item, probe, seq, desiredPortrait, null, preSubs, null);
                    } else {
                        Toast.makeText(this, "Decryption failed", Toast.LENGTH_SHORT).show();
                        finish();
                    }
                });
            });
        } else if (item.path != null) {
            long rawSavedFast = prefs.getPosition(item.path);
            long backstepFast = PrefsManager.computeResumeBackstepMs(rawSavedFast, item.duration);
            boolean mightAskResume = prefs.getResumeBehavior() == PrefsManager.RESUME_ASK
                    && !launchedFromResume
                    && backstepFast >= 3000L
                    && (item.duration <= 0L || backstepFast < item.duration - 1500L);

            if (!mightAskResume) {
                updateMediaSessionMetadata(item);
                Boolean desiredPortrait = applyResolvedOrientation(item);
                startMediaInternal(item.path, item.path, item, null, seq, desiredPortrait, null, null, null);
                playerBgExec.execute(() -> {
                    MediaProbeHelper.ProbeInfo probe = MediaProbeHelper.probeMedia(this, item.path);
                    applyProbeToItem(item, probe);
                    PreloadedSubtitles preSubs = preloadSubtitlesForPath(item.path);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed() || seq != playbackSeq) return;
                        currentProbe = probe;
                        lastPreloadedSubs = preSubs;
                        if (item.duration > 0L && item.duration != totalLen) {
                            totalLen = item.duration;
                            seekBar.setMax((int) Math.max(1000L, item.duration));
                            tvRemainingTime.setText(formatEndTime(getCurrentPositionMs(), totalLen));
                        }
                        updateMediaSessionMetadata(item);
                        if (mpvVideoWidth <= 0 || mpvVideoHeight <= 0) {
                            applyResolvedOrientation(item);
                        }
                        applyPreloadedSubtitlesIfNeeded(item.path, preSubs, seq);
                    });
                });
            } else {
                playerBgExec.execute(() -> {
                    MediaProbeHelper.ProbeInfo probe = MediaProbeHelper.probeMedia(this, item.path);
                    applyProbeToItem(item, probe);
                    PreloadedSubtitles preSubs = preloadSubtitlesForPath(item.path);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed() || seq != playbackSeq) return;
                        currentProbe = probe;
                        lastPreloadedSubs = preSubs;
                        if (item.duration > 0L) {
                            totalLen = item.duration;
                            seekBar.setMax((int) Math.max(1000L, item.duration));
                            tvRemainingTime.setText(formatEndTime(0, totalLen));
                        }
                        updateMediaSessionMetadata(item);
                        Boolean desiredPortrait = applyResolvedOrientation(item);
                        long itemDur = item.duration > 0L ? item.duration : (probe != null ? probe.durationMs : 0L);
                        long rawSaved = prefs.getPosition(item.path);
                        long backstep = PrefsManager.computeResumeBackstepMs(rawSaved, itemDur);
                        if (prefs.getResumeBehavior() == PrefsManager.RESUME_ASK
                                && !launchedFromResume
                                && backstep >= 3000L
                                && (itemDur <= 0L || backstep < itemDur - 1500L)) {
                            promptResumeDecision(item, probe, seq, desiredPortrait, preSubs, backstep);
                        } else {
                            startMediaInternal(item.path, item.path, item, probe, seq, desiredPortrait, null, preSubs, null);
                        }
                    });
                });
            }
        } else {
            finish();
        }
    }

    private void applyPreloadedSubtitlesIfNeeded(String keyPath, @Nullable PreloadedSubtitles preSubs, int seq) {
        if (preSubs == null || preSubs.files == null || preSubs.files.isEmpty()) return;
        if (usingExternalSubtitle || isFinishing() || isDestroyed() || seq != playbackSeq) return;
        String savedSubSpec = keyPath != null ? prefs.getSavedSubTrackSpec(keyPath) : null;
        if (savedSubSpec != null && !savedSubSpec.startsWith("EXT_PRE:")) return;
        File chosenFile = null;
        if (savedSubSpec != null && savedSubSpec.startsWith("EXT_PRE:")) {
            String wantName = savedSubSpec.substring("EXT_PRE:".length());
            for (File pf : preSubs.files) {
                if (wantName.equals(pf.getName())) { chosenFile = pf; break; }
            }
        }
        if (chosenFile != null && chosenFile != preSubs.primaryFile) {
            final File targetPre = chosenFile;
            playerBgExec.execute(() -> {
                List<SubtitleCueParser.Cue> parsed = SubtitleCueParser.parse(targetPre, prefs.getSubEncoding());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || seq != playbackSeq || usingExternalSubtitle) return;
                    if (!parsed.isEmpty()) {
                        activeExternalCues = parsed;
                        externalSubtitleName = targetPre.getName();
                        usingExternalSubtitle = true;
                        disableEmbeddedSubtitleTrack();
                        updateExternalSubtitleAt(getCurrentPositionMs());
                        scheduleExtSubtitleTickIfNeeded();
                    }
                });
            });
        } else if (preSubs.primaryCues != null && !preSubs.primaryCues.isEmpty() && preSubs.primaryFile != null) {
            activeExternalCues = preSubs.primaryCues;
            externalSubtitleName = preSubs.primaryFile.getName();
            usingExternalSubtitle = true;
            disableEmbeddedSubtitleTrack();
            updateExternalSubtitleAt(getCurrentPositionMs());
            scheduleExtSubtitleTickIfNeeded();
        }
    }

    private void promptResumeDecision(
            VideoItem item,
            @Nullable MediaProbeHelper.ProbeInfo probe,
            int seq,
            Boolean desiredPortrait,
            @Nullable PreloadedSubtitles preSubs,
            long savedPosMs) {
        final int token = beginModal();
        final boolean[] decided = {false};
        AlertDialog dlg = UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Resume playback?")
                .setMessage("Continue \"" + (item.title != null ? item.title : "Video") + "\" from " + fmt(savedPosMs) + "?")
                .setPositiveButton("Resume", (d, w) -> {
                    decided[0] = true;
                    if (seq != playbackSeq || isFinishing() || isDestroyed()) return;
                    RestoreContext ctx = new RestoreContext(
                            savedPosMs, true, ratioMode, zoomScale, videoRotationDeg, isMirrored,
                            audioDelayMs, subDelayMs, true, -1, null, null, false, preSubs);
                    startMediaInternal(item.path, item.path, item, probe, seq, desiredPortrait, null, preSubs, ctx);
                    showStartOverPillIfNeeded();
                })
                .setNegativeButton("Start over", (d, w) -> {
                    decided[0] = true;
                    if (seq != playbackSeq || isFinishing() || isDestroyed()) return;
                    prefs.savePosition(item.path, 0L);
                    RestoreContext ctx = new RestoreContext(
                            0L, true, ratioMode, zoomScale, videoRotationDeg, isMirrored,
                            audioDelayMs, subDelayMs, false, -1, null, null, false, preSubs);
                    startMediaInternal(item.path, item.path, item, probe, seq, desiredPortrait, null, preSubs, ctx);
                })
                .setOnCancelListener(d -> {
                    if (!decided[0] && seq == playbackSeq && !isFinishing() && !isDestroyed()) {
                        RestoreContext ctx = new RestoreContext(
                                savedPosMs, true, ratioMode, zoomScale, videoRotationDeg, isMirrored,
                                audioDelayMs, subDelayMs, true, -1, null, null, false, preSubs);
                        startMediaInternal(item.path, item.path, item, probe, seq, desiredPortrait, null, preSubs, ctx);
                        showStartOverPillIfNeeded();
                    }
                }));
        registerActiveDialog(dlg);
        dlg.setOnDismissListener(d -> endModal(token));
    }

    private static void applyProbeToItem(VideoItem item, @Nullable MediaProbeHelper.ProbeInfo probe) {
        if (item == null || probe == null) return;
        if (probe.width > 0 && probe.height > 0) {
            item.width = probe.width;
            item.height = probe.height;
        }
        if (probe.durationMs > 0L && item.duration <= 0L) item.duration = probe.durationMs;
        if (!probe.videoCodec.isEmpty()) item.videoCodec = probe.videoCodec;
        if (!probe.audioCodec.isEmpty()) item.audioCodec = probe.audioCodec;
        if (probe.frameRate > 0f) item.frameRate = probe.frameRate;
        if (probe.bitrate > 0) item.bitrate = probe.bitrate;
        if (probe.audioChannels > 0) item.audioChannels = probe.audioChannels;
        if (probe.audioSampleRate > 0) item.audioSampleRate = probe.audioSampleRate;
        item.orientationVerified = true;
    }

    private RestoreContext captureCurrentRestoreContext(long posMs, boolean autoPlay, int forcedDecoder) {
        return new RestoreContext(
                posMs, autoPlay, ratioMode, zoomScale, videoRotationDeg, isMirrored,
                audioDelayMs, subDelayMs, startOverAvailable, forcedDecoder,
                activeExternalCues, externalSubtitleName, usingExternalSubtitle, lastPreloadedSubs);
    }

    private boolean isCurrentMediaAudioOnly() {
        VideoItem cur = getCurrentItem();
        if (cur != null && cur.isAudioOnly) return true;
        return currentProbe != null && currentProbe.isAudioOnly();
    }

    private void startDecoderSlot(int slot, VideoItem cur, String playPath, @Nullable RestoreContext ctx) {
        Boolean dp = applyResolvedOrientation(cur);
        int mpvDec = MediaProbeHelper.decoderForSlot(slot);
        activeDecoder = mpvDec;
        startMediaInternal(playPath, cur.path, cur, currentProbe, ++playbackSeq, dp, mpvDec, lastPreloadedSubs, ctx);
    }

    private boolean triggerNextDecoderFallback(String reason) {
        if (isFinishing() || isDestroyed()) return false;
        VideoItem cur = getCurrentItem();
        if (cur == null) return false;
        String playPath = (cur.isVaultItem && tempVaultFile != null && tempVaultFile.exists())
                ? tempVaultFile.getAbsolutePath() : cur.path;
        if (playPath == null || playPath.isEmpty()) return false;

        int nextSlot = MediaProbeHelper.nextFallbackSlot(activeEngineSlot, triedDecoderSlotsMask);
        if (nextSlot < 0) {
            fallbackAttempted = true;
            return false;
        }
        triedDecoderSlotsMask |= (1 << activeEngineSlot);
        fallbackAttempted = true;

        long pos = getCurrentPositionMs();
        if (pos <= 0L && !pendingResumeApplied && pendingResumeMs > 0L) {
            pos = pendingResumeMs;
        }
        boolean wantPlay = !isPausedByUser && !isEnded;
        RestoreContext ctx = captureCurrentRestoreContext(pos, wantPlay, MediaProbeHelper.decoderForSlot(nextSlot));
        startDecoderSlot(nextSlot, cur, playPath, ctx);
        showHud("Switched to " + MediaProbeHelper.slotLabel(nextSlot));
        return true;
    }

    private void startMediaInternal(
            String playPath,
            String keyPath,
            VideoItem item,
            @Nullable MediaProbeHelper.ProbeInfo probe,
            int seq,
            Boolean desiredPortrait,
            @Nullable Integer forcedDecoderOverride,
            @Nullable PreloadedSubtitles preSubs,
            @Nullable RestoreContext restoreCtx) {
        activePlayPath = playPath;
        long itemDuration = item != null ? item.duration : (probe != null ? probe.durationMs : 0L);
        int fileOverride = keyPath != null ? prefs.getFileDecoderMode(keyPath) : -1;
        int userMode = fileOverride >= 0 ? fileOverride : decoderMode;
        int resolvedDecoder;
        if (forcedDecoderOverride != null) resolvedDecoder = forcedDecoderOverride;
        else if (restoreCtx != null && restoreCtx.forcedDecoder > 0) resolvedDecoder = restoreCtx.forcedDecoder;
        else resolvedDecoder = MediaProbeHelper.resolveAutoDecoderDecision(userMode, probe, itemDuration, prefs.hasActiveVideoFilters());
        activeDecoder = resolvedDecoder;

        activeEngineSlot = MediaProbeHelper.slotForDecoder(resolvedDecoder);
        triedDecoderSlotsMask |= (1 << activeEngineSlot);

        if (!ensureMpvEngineCreated() || mpv == null || !mpvInitialized) {
            if (!triggerNextDecoderFallback("mpv_init_failed")) {
                Toast.makeText(this, "Cannot open media", Toast.LENGTH_SHORT).show();
            }
            return;
        }

        try {
            handler.removeCallbacks(pendingPausedFramePauseRun);
            handler.removeCallbacks(seekFlushRun);
            handler.removeCallbacks(hwFallbackWatchdogRun);
            handler.removeCallbacks(audioFallbackWatchdogRun);
            handler.removeCallbacks(extSubtitleTickRun);
            seekCoordinator.reset();
            isEnded = false;
            leftToBackground = false;
            resumeAfterBackground = false;
            resumeSeekPending = false;
            activeKeyPath = keyPath;
            voutReceived = false;
            autoLangApplied = false;
            embeddedBitmapSubActive = false;

            if (restoreCtx != null) {
                isPausedByUser = !restoreCtx.autoPlay;
                pendingPausedFrameRefresh = !restoreCtx.autoPlay;
                ratioMode = restoreCtx.ratioMode;
                zoomScale = restoreCtx.zoomScale;
                videoRotationDeg = restoreCtx.rotationDeg;
                isMirrored = restoreCtx.mirrored;
                audioDelayMs = restoreCtx.audioDelayMs;
                subDelayMs = restoreCtx.subDelayMs;
                startOverAvailable = restoreCtx.startOverAvailable;
                activeExternalCues = restoreCtx.externalCues;
                externalSubtitleName = restoreCtx.externalSubtitleName;
                usingExternalSubtitle = restoreCtx.usingExternalSubtitle;
                if (preSubs == null) preSubs = restoreCtx.preloadedSubs;
            } else {
                isPausedByUser = false;
                pendingPausedFrameRefresh = false;
                activeExternalCues = null;
                externalSubtitleName = null;
                usingExternalSubtitle = false;
                if (subtitleOverlay != null) subtitleOverlay.setSubtitleText("");
            }

            if (restoreCtx == null) {
                String savedSubSpec = keyPath != null ? prefs.getSavedSubTrackSpec(keyPath) : null;
                if (savedSubSpec != null && savedSubSpec.startsWith("EXT_FILE:")) {
                    restoreSavedExternalSubFileAsync(savedSubSpec.substring("EXT_FILE:".length()), seq);
                } else if (preSubs != null && preSubs.files != null && !preSubs.files.isEmpty()) {
                    boolean allowAutoPreSub = savedSubSpec == null || savedSubSpec.startsWith("EXT_PRE:");
                    if (allowAutoPreSub) {
                        File chosenFile = null;
                        if (savedSubSpec != null && savedSubSpec.startsWith("EXT_PRE:")) {
                            String wantName = savedSubSpec.substring("EXT_PRE:".length());
                            for (File pf : preSubs.files) {
                                if (wantName.equals(pf.getName())) { chosenFile = pf; break; }
                            }
                        }
                        if (chosenFile != null && chosenFile != preSubs.primaryFile) {
                            final File targetPre = chosenFile;
                            playerBgExec.execute(() -> {
                                List<SubtitleCueParser.Cue> parsed = SubtitleCueParser.parse(targetPre, prefs.getSubEncoding());
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed() || seq != playbackSeq) return;
                                    if (!parsed.isEmpty()) {
                                        activeExternalCues = parsed;
                                        externalSubtitleName = targetPre.getName();
                                        usingExternalSubtitle = true;
                                        disableEmbeddedSubtitleTrack();
                                        updateExternalSubtitleAt(getCurrentPositionMs());
                                        scheduleExtSubtitleTickIfNeeded();
                                    }
                                });
                            });
                        } else if (preSubs.primaryCues != null && !preSubs.primaryCues.isEmpty() && preSubs.primaryFile != null) {
                            activeExternalCues = preSubs.primaryCues;
                            externalSubtitleName = preSubs.primaryFile.getName();
                            usingExternalSubtitle = true;
                        }
                    }
                }
            }

            if (restoreCtx != null) {
                pendingResumeApplied = false;
                pendingResumeMs = Math.max(0L, restoreCtx.posMs);
                resumeSeekPending = pendingResumeMs > 0L && (itemDuration <= 0L || pendingResumeMs < itemDuration - 1000L);
            } else {
                boolean allowResume = prefs.getResumeBehavior() != PrefsManager.RESUME_START_OVER;
                long rawSaved = (allowResume && keyPath != null) ? prefs.getPosition(keyPath) : 0L;
                pendingResumeApplied = false;
                pendingResumeMs = PrefsManager.computeResumeBackstepMs(rawSaved, itemDuration);
                resumeSeekPending = pendingResumeMs > 0L && (itemDuration <= 0L || pendingResumeMs < itemDuration - 1500L);
                startOverAvailable = resumeSeekPending;
            }

            if (item != null && item.width > 0 && item.height > 0) {
                mpvVideoWidth = item.width;
                mpvVideoHeight = item.height;
                mpvPixelRatio = 1.0f;
            }

            mpv.setPropertyString("hwdec", MediaProbeHelper.hwdecOptionForDecoder(activeDecoder));
            if (resumeSeekPending && pendingResumeMs >= 2000L) {
                mpv.setPropertyString("start", String.format(Locale.US, "%.3f", pendingResumeMs / 1000.0));
                pendingResumeApplied = true;
                resumeSeekPending = false;
                updateSeekUi(pendingResumeMs, Math.max(totalLen, itemDuration));
            } else {
                mpv.setPropertyString("start", "none");
            }

            applyMpvVideoFilters();
            applyMpvStereoMode();
            applySavedMpvEqualizer();
            applyRatioMode();
            applyVideoTransform();
            applySpeedToActiveEngine();
            applyMpvVolumeAndMute();
            syncMuteUiOnly();
            syncMpvSubtitleRenderingMode();

            hasStartedPlayback = true;
            syncStateToEngineHolder();

            final String resolvedUri = NexaPlaybackEngineHolder.resolveMpvMediaUri(this, playPath);
            scheduleMpvLoadWhenSurfaceReady(seq, desiredPortrait, resolvedUri);

            if (restoreCtx == null) {
                if (!isModalOpen) hideControlsImmediately();
                showStartOverPillIfNeeded();
            }
        } catch (Exception e) {
            if (!triggerNextDecoderFallback("mpv_open_error")) {
                Toast.makeText(this, "Cannot open media", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void scheduleMpvLoadWhenSurfaceReady(final int seq, final Boolean desiredPortrait, final String resolvedUri) {
        final long startedWaitingAt = SystemClock.elapsedRealtime();
        final boolean[] started = {false};
        pendingPlayStartRun = new Runnable() {
            @Override public void run() {
                if (started[0] || isFinishing() || isDestroyed() || mpv == null || !mpvInitialized || seq != playbackSeq) return;
                attachMpvSurfaceIfAvailable();
                int lw = mpvTextureView != null ? mpvTextureView.getWidth() : 0;
                int lh = mpvTextureView != null ? mpvTextureView.getHeight() : 0;
                long waited = SystemClock.elapsedRealtime() - startedWaitingAt;
                boolean orientationMatches = desiredPortrait == null
                        || (desiredPortrait ? lh >= lw : lw >= lh)
                        || waited >= 120L;
                if ((mpvSurfaceAttached && surfacesCreated && lw > 0 && lh > 0 && orientationMatches) || waited >= 240L) {
                    started[0] = true;
                    if (pendingPlayStartRun == this) pendingPlayStartRun = null;
                    if (!pendingPausedFrameRefresh && !isPausedByUser) {
                        syncAudioFocusPolicy(true);
                    }
                    try {
                        expectEndFileFromReplace = hasStartedPlayback;
                        mpv.setPropertyBoolean("pause", isPausedByUser && !pendingPausedFrameRefresh);
                        mpv.command(new String[]{"loadfile", resolvedUri, "replace"});
                    } catch (Exception ignored) {}
                    if (btnPlayPause != null) {
                        btnPlayPause.setImageResource(isPausedByUser ? R.drawable.ic_play : R.drawable.ic_pause);
                    }
                    updateMediaSessionState(isPausedByUser ? PlaybackState.STATE_PAUSED : PlaybackState.STATE_PLAYING);
                    if (!isPausedByUser && !pendingPausedFrameRefresh) {
                        if (!isCurrentMediaAudioOnly()) {
                            handler.removeCallbacks(hwFallbackWatchdogRun);
                            handler.postDelayed(hwFallbackWatchdogRun, 2400L);
                        }
                        handler.removeCallbacks(audioFallbackWatchdogRun);
                        handler.postDelayed(audioFallbackWatchdogRun, 2600L);
                    }
                } else {
                    handler.postDelayed(this, 16L);
                }
            }
        };
        if (mpvTextureView != null) mpvTextureView.post(pendingPlayStartRun);
        else pendingPlayStartRun.run();
    }

    private boolean hasMpvVideoTrack() {
        int count = safeGetMpvInt("track-list/count", 0);
        for (int i = 0; i < count; i++) {
            if ("video".equals(safeGetMpvString("track-list/" + i + "/type", ""))) return true;
        }
        return false;
    }

    private boolean hasMpvAudioTrack() {
        int count = safeGetMpvInt("track-list/count", 0);
        for (int i = 0; i < count; i++) {
            if ("audio".equals(safeGetMpvString("track-list/" + i + "/type", ""))) return true;
        }
        return false;
    }

    private void checkHwFallbackWatchdog() {
        if (isFinishing() || isDestroyed() || voutReceived || isPausedByUser || isEnded) return;
        if (isCurrentMediaAudioOnly()) return;
        if (mpv == null || !mpvInitialized) return;
        if (!hasMpvVideoTrack() && (currentProbe == null || !currentProbe.hasVideo)) return;
        triggerNextDecoderFallback("mpv_no_vout");
    }

    private void checkAudioFallbackWatchdog() {
        if (isFinishing() || isDestroyed() || isPausedByUser || isEnded || isMuted) return;
        if (mpv == null || !mpvInitialized) return;
        String savedAud = activeKeyPath != null ? prefs.getSavedAudioTrackSpec(activeKeyPath) : null;
        if ("DISABLE".equals(savedAud)) return;
        boolean expectedAudio = currentProbe != null && currentProbe.hasAudio;
        if (expectedAudio && !hasMpvAudioTrack()) {
            triggerNextDecoderFallback("mpv_no_audio");
        }
    }

    private void restoreSavedExternalSubFileAsync(@NonNull String filePath, int seq) {
        File saved = new File(filePath);
        if (!saved.exists() || !saved.canRead()) return;
        playerBgExec.execute(() -> {
            List<SubtitleCueParser.Cue> parsed = SubtitleCueParser.parse(saved, prefs.getSubEncoding());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !hasActivePlayer() || seq != playbackSeq) return;
                if (!parsed.isEmpty()) {
                    activeExternalCues = parsed;
                    externalSubtitleName = saved.getName();
                    usingExternalSubtitle = true;
                    disableEmbeddedSubtitleTrack();
                    updateExternalSubtitleAt(getCurrentPositionMs());
                    scheduleExtSubtitleTickIfNeeded();
                }
            });
        });
    }

    private void handlePlaybackEnded() {
        isPausedByUser = true;
        handler.removeCallbacks(extSubtitleTickRun);
        if (btnPlayPause != null) btnPlayPause.setImageResource(R.drawable.ic_play);
        updateMediaSessionState(PlaybackState.STATE_STOPPED);
        if (PlaylistHolder.currentList != null && PlaylistHolder.currentIndex >= 0 && PlaylistHolder.currentIndex < PlaylistHolder.currentList.size()) {
            VideoItem fin = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
            if (!fin.isVaultItem && fin.path != null) {
                prefs.savePosition(fin.path, 0L);
                prefs.setCompleted(fin.path, true);
            }
        }
        if (sleepAtEnd) {
            sleepAtEnd = false;
            isEnded = true;
            sleepStopRun.run();
            return;
        }
        boolean hasNext = PlaylistHolder.currentIndex + 1 < PlaylistHolder.currentList.size();
        if (repeatMode == 1) {
            playCurrentIndex();
        } else if (hasNext && (prefs.isAutoNext() || repeatMode == 2)) {
            PlaylistHolder.currentIndex++;
            playCurrentIndex();
        } else if (repeatMode == 2) {
            PlaylistHolder.currentIndex = 0;
            playCurrentIndex();
        } else if (sleepAtQueueEnd) {
            sleepAtQueueEnd = false;
            isEnded = true;
            sleepStopRun.run();
        } else {
            isEnded = true;
            updatePipParams();
        }
    }

    // --- MEDIA SESSION & RECEIVERS ---

    private void setupMediaSession() {
        try {
            mediaSession = new MediaSession(this, "ArchPlayerSession");
            mediaSession.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { resumePlayback(); }
                @Override public void onPause() { pausePlayback(); }
                @Override public void onSkipToNext() { switchNextVideo(); }
                @Override public void onSkipToPrevious() { switchPrevVideo(); }
                @Override public void onFastForward() { stepSeekBy(prefs.getSeekSec() * 1000L); }
                @Override public void onRewind() { stepSeekBy(-prefs.getSeekSec() * 1000L); }
                @Override public void onSeekTo(long pos) { seekToPosition(pos); }
            });
            mediaSession.setActive(true);
            NexaPlaybackEngineHolder.get().mediaSession = mediaSession;
        } catch (Exception ignored) {}
    }

    private void updateMediaSessionState(int state) {
        if (mediaSession == null) return;
        try {
            long pos = getCurrentPositionMs();
            PlaybackState ps = new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_SEEK_TO)
                    .setState(state, pos, currentSpeed)
                    .build();
            mediaSession.setPlaybackState(ps);
        } catch (Exception ignored) {}
    }

    private void updateMediaSessionMetadata(VideoItem item) {
        if (mediaSession == null || item == null) return;
        try {
            MediaMetadata md = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, item.title != null ? item.title : "Media")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, item.folderName != null ? item.folderName : "Arch Player")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, Math.max(totalLen, item.duration))
                    .build();
            mediaSession.setMetadata(md);
        } catch (Exception ignored) {}
    }

    private void registerNoisyReceiver() {
        if (noisyReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(noisyReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(noisyReceiver, f);
            }
            noisyReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    private void registerPipControlReceiver() {
        if (pipReceiverRegistered) return;
        try {
            IntentFilter f = new IntentFilter(ACTION_PIP_CONTROL);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(pipControlReceiver, f, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(pipControlReceiver, f);
            }
            pipReceiverRegistered = true;
        } catch (Exception ignored) {}
    }

    // --- LAUNCH & ORIENTATION ---

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        boolean reattachIntent = intent != null && intent.getBooleanExtra("reattach_bg_session", false);
        handleLaunchIntent(intent);
        if (tryAttachExistingBackgroundSession(reattachIntent)) {
            updateBgPlayTint();
            applyControlCustomizations();
            applyOrientationHudLayout();
            applyResponsivePlayerPanelLayout();
            return;
        }
        playCurrentIndex();
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) return;
        launchedFromResume = intent.getBooleanExtra("from_resume", false);
        Uri data = intent.getData();
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && data != null) {
            VideoItem ext = new VideoItem();
            ext.title = resolveDisplayName(data);
            if ("content".equalsIgnoreCase(data.getScheme())) {
                File copied = copyUriToCache(data, "ext_media_" + System.currentTimeMillis() + "_" + ext.title);
                if (copied != null) {
                    if (tempIntentVideoFile != null && tempIntentVideoFile.exists()) tempIntentVideoFile.delete();
                    tempIntentVideoFile = copied;
                    ext.path = copied.getAbsolutePath();
                } else {
                    ext.path = data.toString();
                }
            } else if ("file".equalsIgnoreCase(data.getScheme()) && data.getPath() != null) {
                ext.path = data.getPath();
            } else {
                ext.path = data.toString();
            }
            PlaylistHolder.currentList = new ArrayList<>();
            PlaylistHolder.currentList.add(ext);
            PlaylistHolder.currentIndex = 0;
        } else if (PlaylistHolder.currentList.isEmpty() && intent.hasExtra("fallback_path")) {
            VideoItem fb = new VideoItem();
            fb.path = intent.getStringExtra("fallback_path");
            fb.title = intent.getStringExtra("fallback_title");
            PlaylistHolder.currentList.add(fb);
            PlaylistHolder.currentIndex = 0;
        }
    }

    private String resolveDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null && !n.isEmpty()) return n;
            }
        } catch (Exception ignored) {}
        String last = uri.getLastPathSegment();
        return last != null && !last.isEmpty() ? last : "Media";
    }

    private File copyUriToCache(Uri uri, String fileName) {
        File out = new File(getCacheDir(), fileName.replaceAll("[^a-zA-Z0-9._-]", "_"));
        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream fos = new FileOutputStream(out)) {
            if (in == null) return null;
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) fos.write(buf, 0, n);
            return out;
        } catch (Exception e) {
            out.delete();
            return null;
        }
    }

    private void updateTitleUi(@Nullable String title) {
        String safe = (title != null && !title.isEmpty()) ? title : "Media";
        if (tvPlayerTitleLand != null) tvPlayerTitleLand.setText(safe);
        if (tvPlayerTitlePort != null) tvPlayerTitlePort.setText(safe);
    }

    private void updateBgPlayTint() {
        int color = isBgPlay ? ACCENT_LIME : Color.WHITE;
        if (btnFloatBgPlay != null) {
            btnFloatBgPlay.setImageTintList(ColorStateList.valueOf(color));
        }
    }

    private void syncMuteUiOnly() {
        int res = isMuted ? R.drawable.ic_mute : R.drawable.ic_volume;
        int tint = isMuted ? ACCENT_LIME : Color.WHITE;
        if (btnMuteLand != null) {
            btnMuteLand.setImageResource(res);
            btnMuteLand.setImageTintList(ColorStateList.valueOf(tint));
        }
        if (btnMutePort != null) {
            btnMutePort.setImageResource(res);
            btnMutePort.setImageTintList(ColorStateList.valueOf(tint));
        }
    }

    private void syncStateToEngineHolder() {
        NexaPlaybackEngineHolder h = NexaPlaybackEngineHolder.get();
        h.mpv = mpv;
        h.mpvInitialized = mpvInitialized;
        h.mpvSurfaceAttached = mpvSurfaceAttached;
        if (mediaSession != null) h.mediaSession = mediaSession;
        h.focusListener = focusListener;
        h.audioFocusRequestObj = audioFocusRequestObj;
        h.hasAudioFocus = hasAudioFocus;
        h.hasActiveSession = hasActivePlayer();
        h.isPausedByUser = isPausedByUser;
        h.isMuted = isMuted;
        h.isEnded = isEnded;
        h.volumeBoost = volumeBoost;
        h.eqPresetIndex = eqPresetIndex;
        h.activeDecoder = activeDecoder;
        h.repeatMode = repeatMode;
        h.ratioMode = ratioMode;
        h.videoRotationDeg = videoRotationDeg;
        h.isMirrored = isMirrored;
        h.zoomScale = zoomScale;
        h.currentSpeed = currentSpeed;
        h.audioDelayMs = audioDelayMs;
        h.subDelayMs = subDelayMs;
        h.subSpeedPercent = subSpeedPercent;
        h.totalLen = totalLen;
        h.videoWidth = mpvVideoWidth;
        h.videoHeight = mpvVideoHeight;
        h.pixelRatio = mpvPixelRatio;
        h.activePlayPath = activePlayPath;
        h.usingExternalSubtitle = usingExternalSubtitle;
        h.externalSubtitleName = externalSubtitleName;
        h.activeExternalCues = activeExternalCues;
        VideoItem cur = getCurrentItem();
        if (cur != null) {
            h.activeKeyPath = cur.path;
            h.activeTitle = cur.title;
            h.activeFolderName = resolveFolderName(cur);
        }
    }

    private boolean tryAttachExistingBackgroundSession(boolean fromNotifIntent) {
        NexaPlaybackEngineHolder h = NexaPlaybackEngineHolder.get();
        if (!h.hasActiveSession || h.mpv == null || !h.mpvInitialized) return false;
        VideoItem cur = getCurrentItem();
        String keyPath = cur != null ? cur.path : h.activeKeyPath;
        if (!fromNotifIntent && !h.isSessionAliveFor(keyPath)) return false;

        mpv = h.mpv;
        mpvInitialized = h.mpvInitialized;
        mpvSurfaceAttached = h.mpvSurfaceAttached;
        mediaSession = h.mediaSession;
        focusListener = h.focusListener;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && h.audioFocusRequestObj instanceof AudioFocusRequest) {
            audioFocusRequestObj = (AudioFocusRequest) h.audioFocusRequestObj;
        }
        hasAudioFocus = h.hasAudioFocus;
        isPausedByUser = h.isPausedByUser;
        isMuted = h.isMuted;
        isEnded = h.isEnded;
        volumeBoost = h.volumeBoost;
        eqPresetIndex = h.eqPresetIndex;
        activeDecoder = h.activeDecoder;
        activeEngineSlot = MediaProbeHelper.slotForDecoder(activeDecoder);
        repeatMode = h.repeatMode;
        ratioMode = h.ratioMode;
        videoRotationDeg = h.videoRotationDeg;
        isMirrored = h.isMirrored;
        zoomScale = h.zoomScale;
        currentSpeed = h.currentSpeed;
        audioDelayMs = h.audioDelayMs;
        subDelayMs = h.subDelayMs;
        subSpeedPercent = h.subSpeedPercent;
        totalLen = Math.max(h.totalLen, h.getTotalDurationMs());
        mpvVideoWidth = h.videoWidth;
        mpvVideoHeight = h.videoHeight;
        mpvPixelRatio = h.pixelRatio;
        activePlayPath = h.activePlayPath;
        activeKeyPath = h.activeKeyPath;
        usingExternalSubtitle = h.usingExternalSubtitle;
        externalSubtitleName = h.externalSubtitleName;
        activeExternalCues = h.activeExternalCues;
        hasStartedPlayback = true;
        detachedToBgService = false;
        isBgPlay = true;

        if (mediaSession == null) setupMediaSession();
        String displayTitle = cur != null && cur.title != null ? cur.title : h.activeTitle;
        updateTitleUi(displayTitle);
        if (cur != null) applyResolvedOrientation(cur);

        attachMpvObserver();
        if (mpvTextureView != null) {
            mpvTextureView.setVisibility(videoDisplayEnabled ? View.VISIBLE : View.INVISIBLE);
            attachMpvSurfaceIfAvailable();
        }
        refreshMpvVideoDimensions();
        applyRatioMode();
        applyVideoTransform();
        long pos = h.getCurrentPositionMs();
        lastKnownPosMs = pos;
        long dur = getTotalLengthMs();
        totalLen = dur;
        if (seekBar != null) {
            seekBar.setMax((int) Math.max(1000L, dur));
            seekBar.setProgress((int) pos);
        }
        if (tvCurrentTime != null) tvCurrentTime.setText(fmt(pos));
        if (tvRemainingTime != null) tvRemainingTime.setText(formatEndTime(pos, dur));
        boolean playing = isPlaybackRunning();
        isPausedByUser = !playing;
        if (btnPlayPause != null) btnPlayPause.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        scheduleExtSubtitleTickIfNeeded();
        syncAudioFocusPolicy(playing);
        syncMuteUiOnly();
        updateBgPlayTint();
        updatePipParams();
        return true;
    }

    // --- FAST SEEKING ---

    private String formatEndTime(long posMs, long totalMs) {
        if (prefs != null && !prefs.isShowRemainingTime()) return fmt(Math.max(0, totalMs));
        return "-" + fmt(Math.max(0, totalMs - posMs));
    }

    private void updateSeekUi(long targetMs, long lengthMs) {
        if (!isDraggingSeek && seekBar != null) seekBar.setProgress((int) targetMs);
        if (tvCurrentTime != null) tvCurrentTime.setText(fmt(targetMs));
        if (tvRemainingTime != null) tvRemainingTime.setText(formatEndTime(targetMs, lengthMs));
    }

    private void dispatchSeekDirect(long targetMs) {
        isEnded = false;
        lastKnownPosMs = targetMs;
        if (mpv != null && mpvInitialized) {
            try {
                mpv.command(new String[]{"seek", String.format(Locale.US, "%.3f", targetMs / 1000.0), "absolute"});
            } catch (Exception ignored) {}
            updateExternalSubtitleAt(targetMs);
        }
    }

    private void requestSeek(long positionMs, boolean updateUi, boolean fastSeek, boolean fromRelease) {
        if (!hasActivePlayer()) return;
        long length = getTotalLengthMs();
        long now = SystemClock.elapsedRealtime();
        SeekCoordinator.SeekAction action = seekCoordinator.requestSeek(positionMs, length, now, fromRelease);
        if (updateUi) updateSeekUi(action.targetMs, length);
        if (action.dispatchNow) {
            handler.removeCallbacks(seekFlushRun);
            dispatchSeekDirect(action.targetMs);
        } else if (action.scheduleFlushDelayMs > 0L) {
            handler.removeCallbacks(seekFlushRun);
            handler.postDelayed(seekFlushRun, action.scheduleFlushDelayMs);
        }
    }

    private void flushPendingSeek() {
        if (isFinishing() || isDestroyed() || !hasActivePlayer()) return;
        SeekCoordinator.SeekAction action = seekCoordinator.popPendingFlush(SystemClock.elapsedRealtime());
        if (action.dispatchNow && action.targetMs >= 0L) {
            updateSeekUi(action.targetMs, getTotalLengthMs());
            dispatchSeekDirect(action.targetMs);
        }
    }

    private void seekToPosition(long positionMs) {
        requestSeek(positionMs, true, true, false);
    }

    private void stepSeekBy(long deltaMs) {
        if (!hasActivePlayer()) return;
        long max = getTotalLengthMs();
        long cur = getCurrentPositionMs();
        long t = max > 0 ? Math.max(0L, Math.min(max, cur + deltaMs)) : Math.max(0L, cur + deltaMs);
        seekToPosition(t);
        showSeekHud(t, deltaMs);
    }

    private void switchPrevVideo() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastSwitchAtMs < 160L) return;
        lastSwitchAtMs = now;
        if (PlaylistHolder.currentIndex > 0) {
            launchedFromResume = false;
            saveCurrentPos();
            PlaylistHolder.currentIndex--;
            playCurrentIndex();
        } else {
            showHud("First item in queue");
        }
    }

    private void switchNextVideo() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastSwitchAtMs < 160L) return;
        lastSwitchAtMs = now;
        if (PlaylistHolder.currentIndex + 1 < PlaylistHolder.currentList.size()) {
            launchedFromResume = false;
            saveCurrentPos();
            PlaylistHolder.currentIndex++;
            playCurrentIndex();
        } else {
            showHud("Last item in queue");
        }
    }

    // --- BUTTONS & CONTROLS ---

    private void setupButtons() {
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                if (u) {
                    tvCurrentTime.setText(fmt(p));
                    tvRemainingTime.setText(formatEndTime(p, totalLen));
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastDragSeekDispatchMs >= 75L) {
                        lastDragSeekDispatchMs = now;
                        requestSeek(p, false, true, false);
                    }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {
                isDraggingSeek = true;
                lastDragSeekDispatchMs = 0L;
                handler.removeCallbacks(hideRun);
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                isDraggingSeek = false;
                requestSeek(sb.getProgress(), true, true, true);
                scheduleHide();
            }
        });

        View.OnClickListener backClick = v -> handleBackNavigation();
        if (btnPlayerBackLand != null) btnPlayerBackLand.setOnClickListener(backClick);
        if (btnPlayerBackPort != null) btnPlayerBackPort.setOnClickListener(backClick);

        View.OnClickListener queueClick = v -> PlayerOverlayHelper.showPlayingQueueSheet(this, this);
        if (btnQueueLand != null) btnQueueLand.setOnClickListener(queueClick);
        if (btnQueuePort != null) btnQueuePort.setOnClickListener(queueClick);

        View.OnClickListener shotClick = v -> onScreenshotClicked();
        if (btnScreenshotLand != null) btnScreenshotLand.setOnClickListener(shotClick);
        if (btnScreenshotPort != null) btnScreenshotPort.setOnClickListener(shotClick);

        View.OnClickListener muteClick = v -> onMuteClicked();
        if (btnMuteLand != null) btnMuteLand.setOnClickListener(muteClick);
        if (btnMutePort != null) btnMutePort.setOnClickListener(muteClick);

        View.OnClickListener rotateClick = v -> onRotateClicked();
        if (btnRotateLand != null) btnRotateLand.setOnClickListener(rotateClick);
        if (btnRotatePort != null) btnRotatePort.setOnClickListener(rotateClick);

        if (btnFloatAudio != null) btnFloatAudio.setOnClickListener(v -> PlayerOverlayHelper.showAudioSheet(this, this));
        if (btnFloatSub != null) btnFloatSub.setOnClickListener(v -> PlayerOverlayHelper.showSubtitleSheet(this, this));
        if (btnFloatBgPlay != null) btnFloatBgPlay.setOnClickListener(v -> onBgPlayClicked());
        if (btnFloatPip != null) btnFloatPip.setOnClickListener(v -> enterPipSmoothly());
        if (btnFloatSpeed != null) btnFloatSpeed.setOnClickListener(v -> PlayerOverlayHelper.showSpeedSheet(this, this));
        if (btnFloatTools != null) btnFloatTools.setOnClickListener(v -> PlayerOverlayHelper.showPlaybackToolsSheet(this, this));

        btnPlayPause.setOnClickListener(v -> {
            if (hasActivePlayer()) {
                if (!isPausedByUser) pausePlayback();
                else {
                    resumePlayback();
                    scheduleHide();
                }
            }
        });

        if (btnRewind10 != null) {
            btnRewind10.setOnClickListener(v -> {
                stepSeekBy(-10_000L);
                scheduleHide();
            });
        }
        if (btnForward10 != null) {
            btnForward10.setOnClickListener(v -> {
                stepSeekBy(10_000L);
                scheduleHide();
            });
        }

        btnFullscreen.setOnClickListener(v -> {
            cycleAspectRatio();
            scheduleHide();
        });
        btnFullscreen.setOnLongClickListener(v -> {
            toggleOrientation();
            scheduleHide();
            return true;
        });

        btnPrevVideo.setOnClickListener(v -> { switchPrevVideo(); scheduleHide(); });
        btnNextVideo.setOnClickListener(v -> { switchNextVideo(); scheduleHide(); });

        View.OnClickListener toggleTimeMode = v -> {
            boolean showRem = !prefs.isShowRemainingTime();
            prefs.setShowRemainingTime(showRem);
            long cur = getCurrentPositionMs();
            long len = getTotalLengthMs();
            tvRemainingTime.setText(formatEndTime(cur, len));
            showHud(showRem ? "Showing remaining time" : "Showing total duration");
            scheduleHide();
        };
        tvCurrentTime.setOnClickListener(toggleTimeMode);
        tvRemainingTime.setOnClickListener(toggleTimeMode);

        View.OnClickListener startOverAction = v -> {
            startOverAvailable = false;
            pendingResumeMs = 0L;
            pendingResumeApplied = true;
            resumeSeekPending = false;
            hideStartOverPill(true);
            requestSeek(0L, true, true, true);
            showHud("Started from beginning");
            if (controlsOverlay.getVisibility() == View.VISIBLE) scheduleHide();
        };
        if (btnStartOverMain != null) btnStartOverMain.setOnClickListener(startOverAction);
        if (btnResumeSettings != null) {
            btnResumeSettings.setOnClickListener(v -> {
                hideStartOverPill(true);
                PlayerOverlayHelper.showResumeModeSheet(this, this);
            });
        }
        if (btnDismissStartOver != null) {
            btnDismissStartOver.setOnClickListener(v -> {
                startOverAvailable = false;
                hideStartOverPill(true);
            });
        }
        View.OnTouchListener holdPillTouch = (v, ev) -> {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                handler.removeCallbacks(hideStartOverRun);
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                handler.removeCallbacks(hideStartOverRun);
                handler.postDelayed(hideStartOverRun, 5000L);
            }
            return false;
        };
        if (btnStartOver != null) btnStartOver.setOnTouchListener(holdPillTouch);
        if (btnStartOverMain != null) btnStartOverMain.setOnTouchListener(holdPillTouch);
        if (btnResumeSettings != null) btnResumeSettings.setOnTouchListener(holdPillTouch);
        if (btnDismissStartOver != null) btnDismissStartOver.setOnTouchListener(holdPillTouch);

        btnLockScreen.setOnClickListener(v -> {
            isLocked = true;
            kidsLock = false;
            hideControlsImmediately();
            hideStartOverPill(false);
            showUnlockBtnTemporarily();
        });
        btnLockScreen.setOnLongClickListener(v -> {
            isLocked = true;
            kidsLock = true;
            hideControlsImmediately();
            hideStartOverPill(false);
            showUnlockBtnTemporarily();
            showHud("Kids Lock Active (Long-press to unlock)");
            return true;
        });

        btnUnlock.setOnClickListener(v -> {
            if (!kidsLock) {
                isLocked = false;
                handler.removeCallbacks(hideUnlockRun);
                btnUnlock.setVisibility(View.GONE);
                showControls();
            } else {
                showHud("Long-press lock to exit");
                showUnlockBtnTemporarily();
            }
        });
        btnUnlock.setOnLongClickListener(v -> {
            isLocked = false;
            kidsLock = false;
            handler.removeCallbacks(hideUnlockRun);
            btnUnlock.setVisibility(View.GONE);
            showControls();
            return true;
        });
    }

    // --- PICTURE IN PICTURE ---

    private PictureInPictureParams buildPipParams() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null;
        PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
        int w = 16, h = 9;
        if (mpvVideoWidth > 0 && mpvVideoHeight > 0) {
            w = mpvVideoWidth;
            h = mpvVideoHeight;
        } else {
            VideoItem cur = getCurrentItem();
            if (cur != null && cur.width > 0 && cur.height > 0) {
                w = cur.width;
                h = cur.height;
            }
        }
        if (videoRotationDeg == 90 || videoRotationDeg == 270) {
            int tmp = w; w = h; h = tmp;
        }
        float ratio = w / (float) Math.max(1, h);
        if (ratio < 0.4184f) builder.setAspectRatio(new Rational(4184, 10000));
        else if (ratio > 2.39f) builder.setAspectRatio(new Rational(239, 100));
        else builder.setAspectRatio(new Rational(w, h));

        if (videoStageContainer != null && videoStageContainer.isLaidOut()) {
            Rect sourceRect = new Rect();
            videoStageContainer.getGlobalVisibleRect(sourceRect);
            if (!sourceRect.isEmpty()) builder.setSourceRectHint(sourceRect);
        }

        ArrayList<RemoteAction> actions = new ArrayList<>();
        actions.add(makePipAction(R.drawable.ic_prev, "Previous", PIP_CMD_PREV));
        boolean playing = isPlaybackRunning() || (!isPausedByUser && !isEnded);
        actions.add(makePipAction(playing ? R.drawable.ic_pause : R.drawable.ic_play, playing ? "Pause" : "Play", PIP_CMD_PLAY_PAUSE));
        actions.add(makePipAction(R.drawable.ic_next, "Next", PIP_CMD_NEXT));
        builder.setActions(actions);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setSeamlessResizeEnabled(true);
            builder.setAutoEnterEnabled(!isBgPlay && playing && !isLocked && hasStartedPlayback);
        }
        return builder.build();
    }

    private RemoteAction makePipAction(int iconRes, String title, int cmd) {
        Intent i = new Intent(ACTION_PIP_CONTROL).setPackage(getPackageName());
        i.putExtra(EXTRA_PIP_CMD, cmd);
        PendingIntent pi = PendingIntent.getBroadcast(
                this, cmd, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new RemoteAction(Icon.createWithResource(this, iconRes), title, title, pi);
    }

    private void updatePipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
                && !isFinishing() && !isDestroyed()) {
            try {
                PictureInPictureParams params = buildPipParams();
                if (params != null) setPictureInPictureParams(params);
            } catch (Exception ignored) {}
        }
    }

    private void enterPipSmoothly() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            try {
                isBgPlay = false;
                updateBgPlayTint();
                pipSessionActive = true;
                handler.removeCallbacks(pipDismissCleanupRun);
                hidePipIncompatibleOverlays();
                PictureInPictureParams params = buildPipParams();
                if (params != null) enterPictureInPictureMode(params);
            } catch (Exception e) {
                pipSessionActive = false;
                showHud("PiP unavailable");
            }
        } else {
            showHud("PiP not supported");
        }
    }

    private void hidePipIncompatibleOverlays() {
        dismissAllActiveDialogs();
        hudControlsShowing = false;
        if (controlsOverlay != null) {
            controlsOverlay.animate().cancel();
            controlsOverlay.setVisibility(View.GONE);
        }
        hideStartOverPill(false);
        updateSubtitleHudClearanceForState(false, false);
        if (topHudPill != null) topHudPill.setVisibility(View.GONE);
        if (seekHudContainer != null) seekHudContainer.setVisibility(View.GONE);
        if (tvGestureHud != null) tvGestureHud.setVisibility(View.GONE);
        if (tvFastBadge != null) tvFastBadge.setVisibility(View.GONE);
        if (tvAbBadge != null) tvAbBadge.setVisibility(View.GONE);
        if (tvLeftSeekHud != null) tvLeftSeekHud.setVisibility(View.GONE);
        if (tvRightSeekHud != null) tvRightSeekHud.setVisibility(View.GONE);
        if (btnUnlock != null) btnUnlock.setVisibility(View.GONE);
    }

    private void terminatePipSessionAndAudio() {
        handler.removeCallbacks(pipDismissCleanupRun);
        pipSessionActive = false;
        wasInPipMode = false;
        pendingPipExitCheck = false;
        showControlsAfterPipExpand = false;
        isBgPlay = false;
        resumeAfterBackground = false;
        detachedToBgService = false;
        isPausedByUser = true;
        try {
            if (mpv != null && mpvInitialized) {
                mpv.setPropertyDouble("volume", 0.0);
                mpv.setPropertyBoolean("pause", true);
                mpv.command(new String[]{"stop"});
            }
        } catch (Exception ignored) {}
        NexaPlaybackEngineHolder.get().mpv = mpv;
        NexaPlaybackEngineHolder.get().mpvInitialized = mpvInitialized;
        NexaPlaybackEngineHolder.get().mpvSurfaceAttached = mpvSurfaceAttached;
        NexaPlaybackEngineHolder.get().stopAndReleaseAll(this);
        mpv = null;
        mpvInitialized = false;
        mpvSurfaceAttached = false;
        finishAndRemoveTask();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            if (!isBgPlay && !isLocked && !isPausedByUser && isPlaybackRunning() && !isModalOpen && !isFinishing()) {
                enterPipSmoothly();
            }
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        wasInPipMode = isInPictureInPictureMode;
        pendingPipExitCheck = !isInPictureInPictureMode;
        if (isInPictureInPictureMode) {
            handler.removeCallbacks(pipDismissCleanupRun);
            pipSessionActive = true;
            showControlsAfterPipExpand = false;
            isBgPlay = false;
            updateBgPlayTint();
            hidePipIncompatibleOverlays();
            applyVideoTransformForPip(true);
            if (subtitleOverlay != null) {
                int sw = videoStageContainer != null ? videoStageContainer.getWidth() : 0;
                int sh = videoStageContainer != null ? videoStageContainer.getHeight() : 0;
                subtitleOverlay.setDisplayScaleContext(true, sw, sh);
            }
        } else {
            showControlsAfterPipExpand = !isLocked;
            if (subtitleOverlay != null) {
                int sw = videoStageContainer != null ? videoStageContainer.getWidth() : 0;
                int sh = videoStageContainer != null ? videoStageContainer.getHeight() : 0;
                subtitleOverlay.setDisplayScaleContext(false, sw, sh);
            }
            applyOrientationHudLayout();
            applyResponsivePlayerPanelLayout();
            resizeMpvTextureView();
            applyVideoTransform();
            handler.removeCallbacks(pipDismissCleanupRun);
            if (!getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                boolean screenOn = pm == null || pm.isInteractive();
                if (screenOn && !isChangingConfigurations()) {
                    terminatePipSessionAndAudio();
                }
            }
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyOrientationHudLayout();
        applyResponsivePlayerPanelLayout();
        applyControlCustomizations();
        if (videoStageContainer != null) {
            videoStageContainer.post(() -> {
                resizeMpvTextureView();
                applyVideoTransform();
            });
        }
        applyVideoTransform();
        updatePipParams();
    }

    // --- CUSTOMIZATION & SHEETS ---

    private void applyControlCustomizations() {
        float s = 1.0f;
        View[] centerBottom = {bottomDockCard, seekBarRow, timeRow};
        for (View v : centerBottom) {
            if (v == null) continue;
            v.setPivotX(v.getWidth() * 0.5f);
            v.setPivotY(v.getHeight());
            v.setScaleX(s);
            v.setScaleY(s);
        }
        if (floatingActionsRow != null) {
            floatingActionsRow.setPivotX(floatingActionsRow.getWidth());
            floatingActionsRow.setPivotY(floatingActionsRow.getHeight());
            floatingActionsRow.setScaleX(s);
            floatingActionsRow.setScaleY(s);
        }
        if (topHeaderLandscape != null) {
            topHeaderLandscape.setPivotX(topHeaderLandscape.getWidth() * 0.5f);
            topHeaderLandscape.setPivotY(0f);
            topHeaderLandscape.setScaleX(s);
            topHeaderLandscape.setScaleY(s);
        }
        if (topHeaderPortrait != null) {
            topHeaderPortrait.setPivotX(topHeaderPortrait.getWidth() * 0.5f);
            topHeaderPortrait.setPivotY(0f);
            topHeaderPortrait.setScaleX(s);
            topHeaderPortrait.setScaleY(s);
        }
        if (btnUnlock != null) {
            btnUnlock.setScaleX(s);
            btnUnlock.setScaleY(s);
        }

        updateStartOverPosition(false);
        updateSubtitleHudClearance(false);
    }

    private void showQueueDialog() {
        if (PlaylistHolder.currentList.isEmpty()) return;
        final int token = beginModal();
        BottomSheetDialog bs = new BottomSheetDialog(this);
        registerActiveDialog(bs);
        View root = getLayoutInflater().inflate(R.layout.sheet_queue, null);
        bs.setContentView(root);
        UiHelper.setupCompactPlayerSheet(bs);
        MaxHeightScrollView queueScroll = root.findViewById(R.id.queueScroll);
        UiHelper.capScrollHeight(queueScroll, 0.40f);

        TextView tvQTitle = root.findViewById(R.id.tvQueueTitle);
        ImageView btnQShuffle = root.findViewById(R.id.btnQueueShuffle);
        ImageView btnQLoop = root.findViewById(R.id.btnQueueLoop);
        TextView btnQClear = root.findViewById(R.id.btnQueueClear);
        LinearLayout container = root.findViewById(R.id.queueListContainer);

        int accent = ACCENT_LIME;
        GradientDrawable activeChipBg = new GradientDrawable();
        activeChipBg.setColor(ACCENT_LIME_SOFT);
        activeChipBg.setStroke(UiHelper.dp(this, 1), accent);
        activeChipBg.setCornerRadius(UiHelper.dp(this, 14));

        tvQTitle.setText("Playing Queue (" + (PlaylistHolder.currentIndex + 1) + "/" + PlaylistHolder.currentList.size() + ")");
        btnQLoop.setImageTintList(repeatMode > 0 ? ColorStateList.valueOf(accent) : null);

        TypedValue tvSel = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tvSel, true);
        int rowPadH = UiHelper.dp(this, 8), rowPadV = UiHelper.dp(this, 6);
        int numW = UiHelper.dp(this, 24), rowGap = UiHelper.dp(this, 3);
        int thumbW = UiHelper.dp(this, 60), thumbH = UiHelper.dp(this, 36), thumbGap = UiHelper.dp(this, 10);
        final float thumbRadius = UiHelper.dp(this, 6);

        final View[] activeRowHolder = new View[1];
        final Runnable[] rebuildHolder = new Runnable[1];
        rebuildHolder[0] = () -> {
            container.removeAllViews();
            activeRowHolder[0] = null;
            tvQTitle.setText("Playing Queue (" + (PlaylistHolder.currentIndex + 1) + "/" + PlaylistHolder.currentList.size() + ")");
            for (int i = 0; i < PlaylistHolder.currentList.size(); i++) {
                final int idx = i;
                VideoItem vi = PlaylistHolder.currentList.get(i);
                boolean active = (i == PlaylistHolder.currentIndex);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(UiHelper.dp(this, 52));
                row.setPadding(rowPadH, rowPadV, rowPadH, rowPadV);
                if (active) {
                    row.setBackground(activeChipBg.getConstantState().newDrawable());
                    activeRowHolder[0] = row;
                } else {
                    row.setBackgroundResource(tvSel.resourceId);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, rowGap, 0, rowGap);
                row.setLayoutParams(lp);

                TextView num = new TextView(this);
                num.setText(active ? "▶" : String.valueOf(i + 1));
                num.setTextColor(active ? accent : 0xFF8E94A3);
                num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                num.setTypeface(Typeface.DEFAULT_BOLD);
                num.setGravity(Gravity.CENTER);
                row.addView(num, new LinearLayout.LayoutParams(numW, ViewGroup.LayoutParams.WRAP_CONTENT));

                FrameLayout thumbBox = new FrameLayout(this);
                thumbBox.setBackgroundColor(0xFF171A22);
                thumbBox.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), thumbRadius);
                    }
                });
                thumbBox.setClipToOutline(true);
                ImageView ivThumb = new ImageView(this);
                ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                ivThumb.setContentDescription(null);
                thumbBox.addView(ivThumb, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(thumbW, thumbH);
                tlp.setMargins(UiHelper.dp(this, 4), 0, thumbGap, 0);
                row.addView(thumbBox, tlp);
                VideoAdapter.loadThumbnail(this, vi, ivThumb);

                LinearLayout textCol = new LinearLayout(this);
                textCol.setOrientation(LinearLayout.VERTICAL);
                TextView title = new TextView(this);
                title.setText(vi.title != null ? vi.title : "Video");
                title.setTextColor(active ? accent : 0xFFF5F7FA);
                title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                title.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                title.setMaxLines(1);
                title.setEllipsize(android.text.TextUtils.TruncateAt.END);
                textCol.addView(title);
                if (vi.duration > 0) {
                    TextView dur = new TextView(this);
                    dur.setText(fmt(vi.duration));
                    dur.setTextColor(active ? accent : 0xFF8E94A3);
                    dur.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    textCol.addView(dur);
                }
                row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (PlaylistHolder.currentList.size() > 1) {
                    TextView btnUp = makeQueueMiniBtn("▲", active ? accent : 0xFFA1A4AC);
                    btnUp.setEnabled(i > 0);
                    btnUp.setAlpha(i > 0 ? 1f : 0.3f);
                    btnUp.setOnClickListener(v -> {
                        if (PlaylistHolder.moveItem(idx, idx - 1)) rebuildHolder[0].run();
                    });
                    row.addView(btnUp);

                    TextView btnDown = makeQueueMiniBtn("▼", active ? accent : 0xFFA1A4AC);
                    btnDown.setEnabled(i < PlaylistHolder.currentList.size() - 1);
                    btnDown.setAlpha(i < PlaylistHolder.currentList.size() - 1 ? 1f : 0.3f);
                    btnDown.setOnClickListener(v -> {
                        if (PlaylistHolder.moveItem(idx, idx + 1)) rebuildHolder[0].run();
                    });
                    row.addView(btnDown);

                    if (!active) {
                        TextView btnRem = makeQueueMiniBtn("✕", CORAL_RED);
                        btnRem.setOnClickListener(v -> {
                            if (PlaylistHolder.removeItem(idx)) rebuildHolder[0].run();
                        });
                        row.addView(btnRem);
                    }
                }

                row.setOnClickListener(v -> {
                    bs.dismiss();
                    if (idx != PlaylistHolder.currentIndex) {
                        saveCurrentPos();
                        PlaylistHolder.currentIndex = idx;
                        playCurrentIndex();
                    }
                });
                container.addView(row);
            }
        };
        rebuildHolder[0].run();

        if (queueScroll != null) {
            queueScroll.post(() -> {
                if (activeRowHolder[0] != null) {
                    int y = Math.max(0, activeRowHolder[0].getTop() - UiHelper.dp(this, 48));
                    queueScroll.scrollTo(0, y);
                }
            });
        }

        btnQShuffle.setOnClickListener(v -> {
            if (PlaylistHolder.currentList.size() > 1) {
                VideoItem cur = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
                Collections.shuffle(PlaylistHolder.currentList);
                PlaylistHolder.currentIndex = Math.max(0, PlaylistHolder.currentList.indexOf(cur));
                rebuildHolder[0].run();
                showHud("Queue Shuffled");
            }
        });
        btnQLoop.setOnClickListener(v -> {
            repeatMode = (repeatMode + 1) % 3;
            btnQLoop.setImageTintList(repeatMode > 0 ? ColorStateList.valueOf(accent) : null);
            showHud("Loop: " + new String[]{"Off", "One", "All"}[repeatMode]);
        });
        if (btnQClear != null) {
            btnQClear.setOnClickListener(v -> {
                if (PlaylistHolder.currentList.size() > 1) {
                    VideoItem cur = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
                    PlaylistHolder.currentList.clear();
                    PlaylistHolder.currentList.add(cur);
                    PlaylistHolder.currentIndex = 0;
                    rebuildHolder[0].run();
                    showHud("Cleared Upcoming Queue");
                }
            });
        }

        bs.setOnDismissListener(d -> endModal(token));
        bs.show();
    }

    private TextView makeQueueMiniBtn(String txt, int color) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setGravity(Gravity.CENTER);
        tv.setMinimumWidth(UiHelper.dp(this, 30));
        tv.setMinimumHeight(UiHelper.dp(this, 36));
        return tv;
    }

    private void applyDecoderMode(int mode, boolean onlyThisFile) {
        if (!hasActivePlayer() || PlaylistHolder.currentList.isEmpty()) return;
        VideoItem it = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
        if (onlyThisFile && it.path != null) {
            prefs.setFileDecoderMode(it.path, mode);
        } else {
            decoderMode = mode;
            prefs.setDecoderMode(mode);
            if (it.path != null) prefs.setFileDecoderMode(it.path, -1);
        }
        triedDecoderSlotsMask = 0;
        fallbackAttempted = false;
        long pos = getCurrentPositionMs();
        String p = (it.isVaultItem && tempVaultFile != null) ? tempVaultFile.getAbsolutePath() : it.path;
        Boolean desiredPortrait = applyResolvedOrientation(it);
        RestoreContext ctx = captureCurrentRestoreContext(pos, !isPausedByUser, -1);
        startMediaInternal(p, it.path, it, currentProbe, ++playbackSeq, desiredPortrait, null, lastPreloadedSubs, ctx);
        showHud((onlyThisFile ? "File Decoder: " : "Decoder: ") + new String[]{"Auto", "HW", "HW+", "SW"}[mode]);
    }

    private void toggleOrientation() {
        setRequestedOrientation(getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private CheckBox makeDialogCheck(String text, boolean checked, View.OnClickListener click) {
        CheckBox cb = new CheckBox(this);
        cb.setText(text);
        cb.setTextColor(0xFFF5F7FA);
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        cb.setButtonTintList(ColorStateList.valueOf(ACCENT_LIME));
        cb.setChecked(checked);
        cb.setMinimumHeight(UiHelper.dp(this, 44));
        int pH = UiHelper.dp(this, 8), pV = UiHelper.dp(this, 8);
        cb.setPadding(pH, pV, pH, pV);
        cb.setOnClickListener(click);
        return cb;
    }

    private void showAudioEffectDialog() {
        final int token = beginModal();
        BottomSheetDialog bs = new BottomSheetDialog(this);
        registerActiveDialog(bs);
        View root = getLayoutInflater().inflate(R.layout.dialog_tracks, null);
        bs.setContentView(root);
        UiHelper.setupCompactPlayerSheet(bs);
        UiHelper.capScrollHeight(root.findViewById(R.id.trackScrollView), 0.55f);

        ((TextView) root.findViewById(R.id.tvDialogTitle)).setText("Audio Boost & Sync");
        root.findViewById(R.id.rowOpenExternal).setVisibility(View.GONE);
        LinearLayout list = root.findViewById(R.id.trackListContainer);

        int maxLimit = prefs.getMaxVolumeLimit();
        int[] boosts = {100, 125, 150, 175, 200};
        String[] bNames = {"Volume 100% (Normal)", "Volume Boost 125%", "Volume Boost 150%", "Volume Boost 175%", "Volume Boost 200% (Max)"};
        for (int i = 0; i < boosts.length; i++) {
            final int bv = boosts[i];
            boolean allowed = bv <= maxLimit;
            String label = allowed ? bNames[i] : (bNames[i] + " — Locked in Settings");
            CheckBox cb = makeDialogCheck(label, volumeBoost == bv, v -> {
                if (!allowed) {
                    showHud("Max Volume locked at " + maxLimit + "% (Raise in Settings)");
                    return;
                }
                setVolumeBoost(bv);
                bs.dismiss();
                showHud("Volume: " + volumeBoost + "%");
            });
            if (!allowed) {
                cb.setAlpha(0.45f);
                cb.setChecked(false);
            }
            list.addView(cb);
        }

        TextView syncLabel = root.findViewById(R.id.tvTrackSyncLabel);
        View btnMinus = root.findViewById(R.id.btnTrackSyncMinus);
        View btnPlus = root.findViewById(R.id.btnTrackSyncPlus);
        syncLabel.setText("Audio Sync: " + audioDelayMs + " ms");
        btnMinus.setOnClickListener(v -> {
            setAudioDelayMs(audioDelayMs - 100L);
            syncLabel.setText("Audio Sync: " + audioDelayMs + " ms");
            showHud("Audio Delay: " + audioDelayMs + " ms");
        });
        btnPlus.setOnClickListener(v -> {
            setAudioDelayMs(audioDelayMs + 100L);
            syncLabel.setText("Audio Sync: " + audioDelayMs + " ms");
            showHud("Audio Delay: " + audioDelayMs + " ms");
        });
        syncLabel.setOnClickListener(v -> {
            setAudioDelayMs(0L);
            syncLabel.setText("Audio Sync: 0 ms");
            showHud("Audio Sync Reset");
        });

        ((TextView) root.findViewById(R.id.tvTrackSettings)).setText("Equalizer & Volume Limit Settings");
        root.findViewById(R.id.rowTrackSettings).setOnClickListener(v -> {
            bs.dismiss();
            PlayerDialogsHelper.showEqualizerSheet(this, this);
        });
        bs.setOnDismissListener(d -> endModal(token));
        bs.show();
    }

    private void showSpeedDialog() {
        final int token = beginModal();
        BottomSheetDialog bs = new BottomSheetDialog(this);
        registerActiveDialog(bs);
        View root = getLayoutInflater().inflate(R.layout.sheet_speed, null);
        bs.setContentView(root);
        UiHelper.setupCompactPlayerSheet(bs);

        int accent = ACCENT_LIME;
        GradientDrawable activeChipBg = new GradientDrawable();
        activeChipBg.setColor(accent);
        activeChipBg.setCornerRadius(UiHelper.dp(this, 14));

        TextView tvVal = root.findViewById(R.id.tvSpeedValue);
        SeekBar sb = root.findViewById(R.id.speedSeekBar);
        LinearLayout presetsRow = root.findViewById(R.id.speedPresetsRow);
        Switch swPitch = root.findViewById(R.id.swSpeedPitch);
        View btnMinus = root.findViewById(R.id.btnSpeedMinus);
        View btnPlus = root.findViewById(R.id.btnSpeedPlus);
        View btnClose = root.findViewById(R.id.btnSpeedClose);

        tvVal.setTextColor(accent);
        if (btnClose != null) btnClose.setOnClickListener(v -> bs.dismiss());

        if (swPitch != null) {
            boolean pOn = prefs.isPitchPreserveSpeed();
            swPitch.setChecked(pOn);
            swPitch.setThumbTintList(ColorStateList.valueOf(pOn ? 0xFFFFFFFF : 0xFF9AA1B0));
            swPitch.setTrackTintList(ColorStateList.valueOf(pOn ? accent : 0xFF262A36));
            swPitch.setOnCheckedChangeListener((b, chk) -> {
                swPitch.setThumbTintList(ColorStateList.valueOf(chk ? 0xFFFFFFFF : 0xFF9AA1B0));
                swPitch.setTrackTintList(ColorStateList.valueOf(chk ? accent : 0xFF262A36));
                prefs.raw().edit().putBoolean("pitch_preserve", chk).apply();
                applySpeedToActiveEngine();
                showHud(chk ? "Pitch Preservation: ON" : "Pitch Preservation: OFF");
            });
        }

        final float[] presetVals = {0.5f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f};
        final TextView[] chips = new TextView[presetVals.length];
        Runnable syncSpeedUi = () -> {
            sb.setProgress(Math.max(0, Math.min(75, Math.round((currentSpeed - 0.25f) / 0.05f))));
            tvVal.setText(String.format(Locale.US, "%.2fx", currentSpeed));
            for (int i = 0; i < chips.length; i++) {
                if (chips[i] == null) continue;
                boolean isCur = Math.abs(currentSpeed - presetVals[i]) < 0.03f;
                chips[i].setTextColor(isCur ? INK_ON_LIME : 0xFFF5F7FA);
                if (isCur) chips[i].setBackground(activeChipBg.getConstantState().newDrawable());
                else chips[i].setBackgroundResource(R.drawable.bg_chip_pill);
            }
        };

        for (int i = 0; i < presetVals.length; i++) {
            float pv = presetVals[i];
            TextView chip = new TextView(this);
            chip.setText(String.format(Locale.US, "%.2gx", pv));
            chip.setTextColor(0xFFF5F7FA);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiHelper.dp(this, 32), 1f);
            int marginH = UiHelper.dp(this, 2);
            lp.setMargins(marginH, 0, marginH, 0);
            chip.setOnClickListener(v -> {
                currentSpeed = pv;
                applySpeedToActiveEngine();
                prefs.setDefaultSpeed(pv);
                syncSpeedUi.run();
            });
            chips[i] = chip;
            presetsRow.addView(chip, lp);
        }
        syncSpeedUi.run();

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                currentSpeed = 0.25f + (progress * 0.05f);
                tvVal.setText(String.format(Locale.US, "%.2fx", currentSpeed));
                if (fromUser) applySpeedToActiveEngine();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                prefs.setDefaultSpeed(currentSpeed);
                syncSpeedUi.run();
            }
        });

        if (btnMinus != null) {
            btnMinus.setOnClickListener(v -> {
                currentSpeed = Math.max(0.25f, Math.round((currentSpeed - 0.05f) * 20f) / 20f);
                applySpeedToActiveEngine();
                prefs.setDefaultSpeed(currentSpeed);
                syncSpeedUi.run();
            });
        }
        if (btnPlus != null) {
            btnPlus.setOnClickListener(v -> {
                currentSpeed = Math.min(4.0f, Math.round((currentSpeed + 0.05f) * 20f) / 20f);
                applySpeedToActiveEngine();
                prefs.setDefaultSpeed(currentSpeed);
                syncSpeedUi.run();
            });
        }

        root.findViewById(R.id.btnSpeedReset).setOnClickListener(v -> {
            currentSpeed = 1.0f;
            applySpeedToActiveEngine();
            prefs.setDefaultSpeed(1.0f);
            syncSpeedUi.run();
        });

        bs.setOnDismissListener(d2 -> endModal(token));
        bs.show();
    }

    private void applySpeedToActiveEngine() {
        applySpecificSpeedToActiveEngine(currentSpeed);
    }

    private void applySpecificSpeedToActiveEngine(float speed) {
        if (mpv != null && mpvInitialized) {
            try {
                mpv.setPropertyDouble("speed", speed);
                mpv.setPropertyString("audio-pitch-correction",
                        (prefs == null || prefs.isPitchPreserveSpeed()) ? "yes" : "no");
            } catch (Exception ignored) {}
        }
    }

    @Override
    protected void onActivityResult(int req, int res, @Nullable Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null || !hasActivePlayer()) return;
        Uri uri = data.getData();
        String name = resolveDisplayName(uri);
        if (req == 202) {
            if (!name.contains(".")) name += ".srt";
            final String finalName = name;
            File copied = copyUriToCache(uri, "ext_sub_" + System.currentTimeMillis() + "_" + name);
            if (copied != null) {
                if (tempSubFile != null && tempSubFile.exists()) tempSubFile.delete();
                tempSubFile = copied;
                final int seq = playbackSeq;
                playerBgExec.execute(() -> {
                    List<SubtitleCueParser.Cue> parsed = SubtitleCueParser.parse(copied, prefs.getSubEncoding());
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed() || !hasActivePlayer() || seq != playbackSeq) return;
                        if (!parsed.isEmpty()) {
                            activeExternalCues = parsed;
                            externalSubtitleName = finalName;
                            usingExternalSubtitle = true;
                            disableEmbeddedSubtitleTrack();
                            savePersistentExternalSubtitle(copied, finalName);
                            updateExternalSubtitleAt(getCurrentPositionMs());
                            scheduleExtSubtitleTickIfNeeded();
                            showHud("Subtitle loaded");
                        } else if (mpv != null && mpvInitialized) {
                            activeExternalCues = null;
                            externalSubtitleName = null;
                            usingExternalSubtitle = false;
                            embeddedBitmapSubActive = false;
                            if (subtitleOverlay != null) subtitleOverlay.setSubtitleText("");
                            try {
                                mpv.command(new String[]{"sub-add", copied.getAbsolutePath(), "select"});
                                syncMpvSubtitleRenderingMode();
                                showHud("Subtitle loaded");
                            } catch (Exception ignored) {
                                showHud("Unsupported subtitle file");
                            }
                        } else {
                            showHud("Unsupported subtitle file");
                        }
                    });
                });
            }
        } else if (req == 203) {
            File copied = copyUriToCache(uri, "ext_aud_" + System.currentTimeMillis() + "_" + name);
            if (mpv != null && mpvInitialized) {
                String addPath;
                if (copied != null) {
                    if (tempAudioFile != null && tempAudioFile.exists()) tempAudioFile.delete();
                    tempAudioFile = copied;
                    addPath = copied.getAbsolutePath();
                } else {
                    addPath = NexaPlaybackEngineHolder.resolveMpvMediaUri(this, uri.toString());
                }
                try {
                    mpv.command(new String[]{"audio-add", addPath, "select"});
                    showHud("Audio track loaded");
                } catch (Exception ignored) {
                    showHud("Unsupported audio file");
                }
            }
        }
    }

    // --- ASPECT RATIO, TRANSFORM & SCREENSHOT ---

    private static final String[] ASPECT_NAMES = {"Best Fit", "16:9", "4:3", "1:1", "21:9 Cinema", "18:9", "Crop (Fill)", "Stretch"};

    private void resizeMpvTextureView() {
        if (mpvTextureView == null || videoStageContainer == null) return;
        int cw = videoStageContainer.getWidth();
        int ch = videoStageContainer.getHeight();
        if (cw <= 0 || ch <= 0) return;

        float intrinsicRatio = (mpvVideoWidth > 0 && mpvVideoHeight > 0)
                ? ((mpvVideoWidth * mpvPixelRatio) / (float) mpvVideoHeight)
                : (cw / (float) ch);

        int tw = cw;
        int th = ch;
        if (ratioMode == 7) {
            tw = cw;
            th = ch;
        } else if (ratioMode == 6) {
            if (cw / (float) ch < intrinsicRatio) {
                th = ch;
                tw = Math.round(ch * intrinsicRatio);
            } else {
                tw = cw;
                th = Math.round(cw / intrinsicRatio);
            }
        } else {
            float targetRatio = intrinsicRatio;
            switch (ratioMode) {
                case 1: targetRatio = 16f / 9f; break;
                case 2: targetRatio = 4f / 3f; break;
                case 3: targetRatio = 1f; break;
                case 4: targetRatio = 21f / 9f; break;
                case 5: targetRatio = 18f / 9f; break;
                default: break;
            }
            if (cw / (float) ch > targetRatio) {
                th = ch;
                tw = Math.round(ch * targetRatio);
            } else {
                tw = cw;
                th = Math.round(cw / targetRatio);
            }
        }

        if (mpv != null && mpvInitialized) {
            try { mpv.setPropertyString("keepaspect", ratioMode == 7 ? "no" : "yes"); } catch (Exception ignored) {}
        }

        ViewGroup.LayoutParams rawLp = mpvTextureView.getLayoutParams();
        FrameLayout.LayoutParams lp = rawLp instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) rawLp
                : new FrameLayout.LayoutParams(tw, th, Gravity.CENTER);
        lp.gravity = Gravity.CENTER;
        if (lp.width != tw || lp.height != th) {
            lp.width = tw;
            lp.height = th;
            mpvTextureView.setLayoutParams(lp);
        }
    }

    private void applyRatioMode() {
        resizeMpvTextureView();
        applyVideoTransform();
    }

    private void cycleAspectRatio() {
        if (!hasActivePlayer()) return;
        ratioMode = (ratioMode + 1) % ASPECT_NAMES.length;
        zoomScale = 1.0f;
        applyRatioMode();
        showHud("Ratio: " + ASPECT_NAMES[ratioMode]);
    }

    private void applyVideoTransform() {
        applyVideoTransformForPip(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode());
    }

    private void applyVideoTransformForPip(boolean inPip) {
        if (mpvTextureView == null) return;
        if (mpvTextureView.getWidth() > 0 && mpvTextureView.getHeight() > 0) {
            mpvTextureView.setPivotX(mpvTextureView.getWidth() * 0.5f);
            mpvTextureView.setPivotY(mpvTextureView.getHeight() * 0.5f);
        }
        mpvTextureView.setRotation(inPip ? 0f : videoRotationDeg);
        float fitFactor = 1.0f;
        int w = videoStageContainer != null && videoStageContainer.getWidth() > 0
                ? videoStageContainer.getWidth() : mpvTextureView.getWidth();
        int h = videoStageContainer != null && videoStageContainer.getHeight() > 0
                ? videoStageContainer.getHeight() : mpvTextureView.getHeight();
        if (!inPip && (videoRotationDeg == 90 || videoRotationDeg == 270) && w > 0 && h > 0) {
            fitFactor = Math.min(w / (float) h, h / (float) w);
        }
        float effectiveZoom = inPip ? 1.0f : zoomScale;
        mpvTextureView.setScaleX((isMirrored && !inPip ? -1f : 1f) * fitFactor * effectiveZoom);
        mpvTextureView.setScaleY(fitFactor * effectiveZoom);
    }

    private void saveScreenshotBitmap(Bitmap bmp) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Images.Media.DISPLAY_NAME, "ArchPlayer_" + System.currentTimeMillis() + ".jpg");
            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ArchPlayer");
            }
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
            if (uri != null) {
                try (OutputStream os = getContentResolver().openOutputStream(uri)) {
                    if (os != null) {
                        bmp.compress(Bitmap.CompressFormat.JPEG, 95, os);
                        Toast.makeText(this, "Saved to Pictures/ArchPlayer", Toast.LENGTH_SHORT).show();
                    }
                }
            }
        } catch (Exception ignored) {
            Toast.makeText(this, "Screenshot failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void takeScreenshot() {
        try {
            if (mpvTextureView != null && mpvTextureView.isAvailable()) {
                Bitmap bmp = mpvTextureView.getBitmap();
                if (bmp != null) {
                    saveScreenshotBitmap(bmp);
                    return;
                }
            }
            Toast.makeText(this, "Screenshot unavailable", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Screenshot failed", Toast.LENGTH_SHORT).show();
        }
    }

    // --- TOUCH GESTURES (WITH MAX VOLUME LIMIT ENFORCED) ---

    private void setupGestures() {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        ScaleGestureDetector sgd = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                if (!prefs.isGesturePinch() || isLocked || !hasActivePlayer()) return false;
                float sens = prefs.getPinchSensitivity();
                float adjFactor = Math.max(0.5f, 1.0f + (d.getScaleFactor() - 1.0f) * sens);
                zoomScale = Math.max(0.5f, Math.min(4.0f, zoomScale * adjFactor));
                applyVideoTransform();
                showHud("Zoom: " + Math.round(zoomScale * 100f) + "%");
                return true;
            }
        });
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                handleSingleTapSurface();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (isLocked || !prefs.isGestureDblTap() || !hasActivePlayer()) return true;
                float x = e.getX(), w = Math.max(1, findViewById(R.id.touchOverlay).getWidth());
                long step = prefs.getSeekSec() * 1000L;
                long now = SystemClock.elapsedRealtime();
                long basePos = getCurrentPositionMs();
                if (x < w * 0.35f) {
                    if (now < dblTapExpireAt && dblTapDir == -1) dblTapAccumMs += step;
                    else { dblTapDir = -1; dblTapAccumMs = step; }
                    dblTapExpireAt = now + 750L;
                    long tgt = Math.max(0, basePos - step);
                    seekToPosition(tgt);
                    showSideSeekHud(false, "-" + (dblTapAccumMs / 1000L) + "s");
                } else if (x > w * 0.65f) {
                    if (now < dblTapExpireAt && dblTapDir == 1) dblTapAccumMs += step;
                    else { dblTapDir = 1; dblTapAccumMs = step; }
                    dblTapExpireAt = now + 750L;
                    long maxL = getTotalLengthMs();
                    long tgt = maxL > 0 ? Math.min(maxL, basePos + step) : basePos + step;
                    seekToPosition(tgt);
                    showSideSeekHud(true, "+" + (dblTapAccumMs / 1000L) + "s");
                } else {
                    if (!isPausedByUser) {
                        pausePlayback();
                        showHud("Pause");
                    } else {
                        resumePlayback();
                        showHud("Play");
                    }
                }
                return true;
            }
            @Override public void onLongPress(MotionEvent e) {
                if (!isLocked && prefs.isGestureLongPress() && hasActivePlayer()) {
                    isLongPressing = true;
                    float lpSpeed = prefs.getLongPressSpeed();
                    applySpecificSpeedToActiveEngine(lpSpeed);
                    tvFastBadge.setText(String.format(Locale.US, "%.2gx Fast Play", lpSpeed));
                    tvFastBadge.setVisibility(View.VISIBLE);
                }
            }
        });

        findViewById(R.id.touchOverlay).setOnTouchListener(new View.OnTouchListener() {
            float sx, sy, sb, startVolPct;
            int mode = 0;
            long startTimePos = 0, lastSwipeTarget = 0;
            boolean wasPinching = false;

            @Override public boolean onTouch(View v, MotionEvent e) {
                sgd.onTouchEvent(e);
                if (e.getPointerCount() > 1 || sgd.isInProgress()) {
                    wasPinching = true;
                    mode = 0;
                    if (isLongPressing) {
                        isLongPressing = false;
                        applySpeedToActiveEngine();
                        tvFastBadge.setVisibility(View.GONE);
                    }
                    return true;
                }
                gd.onTouchEvent(e);
                if (e.getAction() == MotionEvent.ACTION_UP && isLongPressing) {
                    isLongPressing = false;
                    applySpeedToActiveEngine();
                    tvFastBadge.setVisibility(View.GONE);
                }
                if (isLocked || !hasActivePlayer()) return true;
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    wasPinching = false;
                    sx = e.getX(); sy = e.getY(); mode = 0;
                    int maxLimit = prefs != null ? prefs.getMaxVolumeLimit() : 100;
                    int mv = am != null ? Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) : 15;
                    int sv = am != null ? am.getStreamVolume(AudioManager.STREAM_MUSIC) : 0;
                    startVolPct = Math.min(maxLimit, Math.round((sv / (float) mv) * 100f) + Math.max(0, volumeBoost - 100));
                    float b = getWindow().getAttributes().screenBrightness;
                    if (b < 0f) {
                        try {
                            int sysB = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
                            sb = Math.max(0.01f, Math.min(1f, sysB / 255f));
                        } catch (Exception ignored) { sb = 0.5f; }
                    } else sb = b;
                    startTimePos = getCurrentPositionMs();
                    lastSwipeTarget = startTimePos;
                    return true;
                }
                if (wasPinching) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) wasPinching = false;
                    return true;
                }
                int w = Math.max(1, v.getWidth()), h = Math.max(1, v.getHeight());
                long spanMs = prefs.getSwipeSeekSpanSec() * 1000L;
                float sens = prefs.getVerticalSensitivity();
                if (action == MotionEvent.ACTION_MOVE) {
                    float dx = e.getX() - sx, dy = sy - e.getY();
                    if (mode == 0 && (Math.abs(dx) > 28 || Math.abs(dy) > 22)) {
                        if (Math.abs(dy) > Math.abs(dx)) {
                            int touchSide = sx < w / 2f ? 0 : 1;
                            if (prefs.isGestureVol() && touchSide == prefs.getVolumeSide()) mode = 2;
                            else if (prefs.isGestureBright() && touchSide == prefs.getBrightSide()) mode = 1;
                        } else if (prefs.isGestureSwipeSeek()) {
                            mode = 3;
                            isSwipeSeeking = true;
                            lastDragSeekDispatchMs = 0L;
                        }
                    }
                    if (mode == 1) {
                        float nb = Math.max(0.01f, Math.min(1f, sb + (dy / h) * sens));
                        WindowManager.LayoutParams lp = getWindow().getAttributes();
                        lp.screenBrightness = nb;
                        getWindow().setAttributes(lp);
                        showTopHud(false, Math.round(nb * 100));
                    } else if (mode == 2 && am != null) {
                        if (isMuted) {
                            isMuted = false;
                            applyMuteState();
                        }
                        int maxLimit = prefs != null ? prefs.getMaxVolumeLimit() : 100;
                        int mv = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                        int effPct = Math.max(0, Math.min(maxLimit, Math.round(startVolPct + (dy / h) * sens * 140f)));
                        if (effPct <= 100) {
                            int nv = Math.max(0, Math.min(mv, Math.round((effPct / 100f) * mv)));
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                            if (volumeBoost != 100) {
                                volumeBoost = 100;
                                applyMuteState();
                            }
                        } else {
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, mv, 0);
                            if (volumeBoost != effPct) {
                                volumeBoost = effPct;
                                applyMpvVolumeAndMute();
                            }
                        }
                        showTopHud(true, effPct);
                    } else if (mode == 3) {
                        long maxL = getTotalLengthMs();
                        long dt = (long) ((dx / w) * spanMs);
                        lastSwipeTarget = maxL > 0 ? Math.max(0, Math.min(maxL, startTimePos + dt)) : Math.max(0, startTimePos + dt);
                        showSeekHud(lastSwipeTarget, lastSwipeTarget - startTimePos);
                        updateSeekUi(lastSwipeTarget, maxL);
                        long now = SystemClock.elapsedRealtime();
                        if (now - lastDragSeekDispatchMs >= 75L) {
                            lastDragSeekDispatchMs = now;
                            requestSeek(lastSwipeTarget, false, true, false);
                        }
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (mode == 3) {
                        isSwipeSeeking = false;
                        requestSeek(lastSwipeTarget, true, true, true);
                    }
                    if (mode != 0) {
                        handler.removeCallbacks(hideHudRun);
                        handler.postDelayed(hideHudRun, 450);
                        if (controlsOverlay != null && controlsOverlay.getVisibility() == View.VISIBLE) scheduleHide();
                    }
                }
                return true;
            }
        });
    }

    private void showSideSeekHud(boolean right, String text) {
        handler.removeCallbacks(hideHudRun);
        topHudPill.setVisibility(View.GONE);
        seekHudContainer.setVisibility(View.GONE);
        tvGestureHud.setVisibility(View.GONE);
        if (right) {
            tvLeftSeekHud.setVisibility(View.GONE);
            tvRightSeekHud.setText(text);
            tvRightSeekHud.setVisibility(View.VISIBLE);
        } else {
            tvRightSeekHud.setVisibility(View.GONE);
            tvLeftSeekHud.setText(text);
            tvLeftSeekHud.setVisibility(View.VISIBLE);
        }
        handler.postDelayed(hideHudRun, 750);
    }

    private void showTopHud(boolean isVol, int pct) {
        handler.removeCallbacks(hideHudRun);
        int maxPct = isVol ? (prefs != null ? prefs.getMaxVolumeLimit() : 100) : 100;
        int clamped = Math.max(0, Math.min(maxPct, pct));
        topHudPill.setVisibility(View.VISIBLE);
        seekHudContainer.setVisibility(View.GONE);
        tvGestureHud.setVisibility(View.GONE);
        tvLeftSeekHud.setVisibility(View.GONE);
        tvRightSeekHud.setVisibility(View.GONE);
        tvTopHudPercent.setText(clamped + "%");
        ivTopHudIcon.setImageResource(isVol ? (clamped == 0 ? R.drawable.ic_mute : R.drawable.ic_volume) : R.drawable.ic_brightness);
        handler.postDelayed(hideHudRun, 700);
    }

    private void showSeekHud(long targetMs, long deltaMs) {
        handler.removeCallbacks(hideHudRun);
        seekHudContainer.setVisibility(View.VISIBLE);
        topHudPill.setVisibility(View.GONE);
        tvGestureHud.setVisibility(View.GONE);
        tvLeftSeekHud.setVisibility(View.GONE);
        tvRightSeekHud.setVisibility(View.GONE);
        tvSeekTarget.setText(fmt(targetMs));
        tvSeekDelta.setText("[" + (deltaMs >= 0 ? "+" : "-") + fmt(Math.abs(deltaMs)) + "]");
        handler.postDelayed(hideHudRun, 800);
    }

    private void handleSingleTapSurface() {
        if (PlayerOverlayHelper.isAnyOverlayOpen(this)) {
            PlayerOverlayHelper.dismissAllOverlays(this, this);
            return;
        }
        if (isLocked) {
            if (btnUnlock.getVisibility() == View.VISIBLE) {
                handler.removeCallbacks(hideUnlockRun);
                btnUnlock.setVisibility(View.GONE);
            } else showUnlockBtnTemporarily();
            return;
        }
        if (!prefs.isGestureTap()) return;
        if (controlsOverlay.getVisibility() == View.VISIBLE) hideControlsOnTap();
        else showControls();
    }

    private void showUnlockBtnTemporarily() {
        handler.removeCallbacks(hideUnlockRun);
        btnUnlock.setVisibility(View.VISIBLE);
        handler.postDelayed(hideUnlockRun, 3000L);
    }

    private void showControls() {
        if (isModalOpen || isLocked || PlayerOverlayHelper.isAnyOverlayOpen(this)) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) return;
        handler.removeCallbacks(hideRun);
        hudControlsShowing = true;
        showSystemBars();
        if (controlsOverlay != null) {
            controlsOverlay.animate().cancel();
            controlsOverlay.setAlpha(0f);
            controlsOverlay.setVisibility(View.VISIBLE);
        }
        updateSubtitleHudClearanceForState(true, true);
        updateStartOverPosition(true);
        if (controlsOverlay != null) {
            controlsOverlay.animate().alpha(1f).setDuration(130L).setStartDelay(90L).start();
        }
        scheduleHide();
    }

    @Override
    public void showHud(String t) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode()) return;
        handler.removeCallbacks(hideHudRun);
        tvGestureHud.setText(t);
        tvGestureHud.setVisibility(View.VISIBLE);
        topHudPill.setVisibility(View.GONE);
        seekHudContainer.setVisibility(View.GONE);
        tvLeftSeekHud.setVisibility(View.GONE);
        tvRightSeekHud.setVisibility(View.GONE);
        handler.postDelayed(hideHudRun, 800);
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideRun);
        handler.postDelayed(hideRun, prefs.getAutoHideMs());
    }

    private final StringBuilder fmtBuf = new StringBuilder(12);

    private String fmt(long ms) {
        if (ms <= 0) return "00:00";
        long s = ms / 1000, hr = s / 3600, m = (s % 3600) / 60, sc = s % 60;
        StringBuilder sb = fmtBuf;
        sb.setLength(0);
        if (hr > 0) {
            sb.append(hr).append(':');
        }
        if (m < 10) sb.append('0');
        sb.append(m).append(':');
        if (sc < 10) sb.append('0');
        sb.append(sc);
        return sb.toString();
    }

    private void saveCurrentPos() {
        if (!hasActivePlayer() || PlaylistHolder.currentList == null || PlaylistHolder.currentIndex < 0
                || PlaylistHolder.currentIndex >= PlaylistHolder.currentList.size()) return;
        VideoItem vi = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
        if (!vi.isVaultItem && vi.path != null) {
            long t = getCurrentPositionMs();
            long len = Math.max(getTotalLengthMs(), vi.duration);
            if (len > 3000 && t >= len - 1500) {
                prefs.savePosition(vi.path, 0L);
                prefs.setCompleted(vi.path, true);
            } else if (t > 0L) {
                prefs.savePosition(vi.path, t);
            }
        }
    }

    private void cleanupVaultPlay() {
        if (activeVaultItem != null) { vaultManager.reLockIfNeeded(activeVaultItem); activeVaultItem = null; }
        if (tempVaultFile != null && tempVaultFile.exists()) tempVaultFile.delete();
        tempVaultFile = null;
    }

    // --- PlayerDialogsHelper.Host implementation ---

    @Override public PrefsManager getPrefs() { return prefs; }
    @Override public boolean hasActivePlayer() { return mpv != null && mpvInitialized; }

    @Override public List<PlayerDialogsHelper.TrackEntry> getTrackEntries(boolean isAudio) {
        ArrayList<PlayerDialogsHelper.TrackEntry> entries = new ArrayList<>();
        if (mpv != null && mpvInitialized) {
            String wantType = isAudio ? "audio" : "sub";
            int count = safeGetMpvInt("track-list/count", 0);
            for (int i = 0; i < count; i++) {
                if (!wantType.equals(safeGetMpvString("track-list/" + i + "/type", ""))) continue;
                int id = safeGetMpvInt("track-list/" + i + "/id", -1);
                if (id < 0) continue;
                String title = safeGetMpvString("track-list/" + i + "/title", "").trim();
                String lang = safeGetMpvString("track-list/" + i + "/lang", "").trim();
                String codec = safeGetMpvString("track-list/" + i + "/codec", "").trim();
                int ch = isAudio ? safeGetMpvInt("track-list/" + i + "/demux-channel-count", 0) : 0;
                boolean sel = safeGetMpvBool("track-list/" + i + "/selected", false);
                if (!isAudio && usingExternalSubtitle) sel = false;

                StringBuilder lbl = new StringBuilder();
                if (!title.isEmpty()) lbl.append(title);
                if (!lang.isEmpty() && !"und".equalsIgnoreCase(lang)) {
                    String langDisplay = new Locale(lang).getDisplayLanguage();
                    if (langDisplay.isEmpty()) langDisplay = lang.toUpperCase(Locale.US);
                    if (lbl.length() > 0) lbl.append(" (").append(lang.toUpperCase(Locale.US)).append(')');
                    else lbl.append(langDisplay);
                }
                if (lbl.length() == 0) lbl.append(isAudio ? "Audio Track " : "Subtitle Track ").append(id);
                if (isAudio && ch > 0) lbl.append(" • ").append(ch).append("ch");
                if (!codec.isEmpty()) lbl.append(" • ").append(codec.toUpperCase(Locale.US));

                entries.add(new PlayerDialogsHelper.TrackEntry(id, i, id, lbl.toString(), sel));
            }
        }
        if (!isAudio && lastPreloadedSubs != null && lastPreloadedSubs.files != null) {
            for (int i = 0; i < lastPreloadedSubs.files.size(); i++) {
                File pf = lastPreloadedSubs.files.get(i);
                boolean sel = usingExternalSubtitle && pf.getName().equals(externalSubtitleName);
                entries.add(new PlayerDialogsHelper.TrackEntry(1000 + i, -2, i, pf.getName(), sel));
            }
        }
        return entries;
    }

    @Override public void selectTrackEntry(boolean isAudio, @Nullable PlayerDialogsHelper.TrackEntry entry) {
        if (!isAudio && entry != null && entry.groupIndex == -2
                && lastPreloadedSubs != null && lastPreloadedSubs.files != null
                && entry.trackIndex >= 0 && entry.trackIndex < lastPreloadedSubs.files.size()) {
            final File target = lastPreloadedSubs.files.get(entry.trackIndex);
            final int seq = playbackSeq;
            playerBgExec.execute(() -> {
                List<SubtitleCueParser.Cue> parsed = SubtitleCueParser.parse(target, prefs.getSubEncoding());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !hasActivePlayer() || seq != playbackSeq) return;
                    if (!parsed.isEmpty()) {
                        activeExternalCues = parsed;
                        externalSubtitleName = target.getName();
                        usingExternalSubtitle = true;
                        disableEmbeddedSubtitleTrack();
                        if (activeKeyPath != null && prefs != null) {
                            prefs.saveSubTrackSpec(activeKeyPath, "EXT_PRE:" + target.getName());
                        }
                        updateExternalSubtitleAt(getCurrentPositionMs());
                        scheduleExtSubtitleTickIfNeeded();
                    }
                });
            });
            return;
        }

        if (!isAudio) {
            usingExternalSubtitle = false;
            embeddedBitmapSubActive = false;
            if (subtitleOverlay != null) subtitleOverlay.setSubtitleText("");
        }

        String savedSpec = "DISABLE";
        if (mpv != null && mpvInitialized) {
            if (entry == null || entry.id < 0) {
                try { mpv.setPropertyString(isAudio ? "aid" : "sid", "no"); } catch (Exception ignored) {}
                if (!isAudio) syncMpvSubtitleRenderingMode();
                savedSpec = "DISABLE";
            } else {
                String lang = entry.groupIndex >= 0
                        ? safeGetMpvString("track-list/" + entry.groupIndex + "/lang", "") : "";
                String codec = (!isAudio && entry.groupIndex >= 0)
                        ? safeGetMpvString("track-list/" + entry.groupIndex + "/codec", "") : "";
                try { mpv.setPropertyString(isAudio ? "aid" : "sid", String.valueOf(entry.id)); } catch (Exception ignored) {}
                if (!isAudio) {
                    embeddedBitmapSubActive = isBitmapSubtitleCodec(codec);
                    syncMpvSubtitleRenderingMode();
                }
                savedSpec = "MPV|" + lang + "|" + entry.id + "|" + (entry.label != null ? entry.label.trim() : "");
            }
        }
        if (activeKeyPath != null && prefs != null) {
            if (isAudio) prefs.saveAudioTrackSpec(activeKeyPath, savedSpec);
            else prefs.saveSubTrackSpec(activeKeyPath, savedSpec);
        }
    }

    private void savePersistentExternalSubtitle(@NonNull File srcFile, @NonNull String displayName) {
        if (activeKeyPath == null || prefs == null) return;
        try {
            File dir = new File(getFilesDir(), "saved_subs");
            if (!dir.exists()) dir.mkdirs();
            String safeName = displayName.replaceAll("[^A-Za-z0-9._-]", "_");
            File dst = new File(dir, "sub_" + activeKeyPath.hashCode() + "_" + safeName);
            try (InputStream in = new java.io.FileInputStream(srcFile);
                 OutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            prefs.saveSubTrackSpec(activeKeyPath, "EXT_FILE:" + dst.getAbsolutePath());
        } catch (Exception ignored) {}
    }

    @Override public long getCurrentPositionMs() {
        long raw = Math.round(safeGetMpvDouble("time-pos", lastKnownPosMs / 1000.0) * 1000.0);
        return seekCoordinator.getAnchorTime(Math.max(0L, raw), SystemClock.elapsedRealtime());
    }

    @Override public long getTotalLengthMs() {
        long raw = Math.round(safeGetMpvDouble("duration", 0.0) * 1000.0);
        return Math.max(totalLen, raw > 0L ? raw : 0L);
    }

    @Override public VideoItem getCurrentItem() {
        if (PlaylistHolder.currentList == null || PlaylistHolder.currentIndex < 0
                || PlaylistHolder.currentIndex >= PlaylistHolder.currentList.size()) return null;
        return PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
    }

    @Override public void seekImmediate(long posMs) {
        requestSeek(posMs, true, true, true);
        showHud("Jumped to " + fmt(posMs));
    }

    @Override public void applyEqualizerConfig(int presetIdx, float preAmp, float[] bandAmps) {
        eqPresetIndex = presetIdx;
        audioFxHelper.applyEqualizer(0, presetIdx, preAmp, bandAmps);
    }

    @Override public void onSubtitleStyleChanged() {
        if (subtitleOverlay != null) subtitleOverlay.applyAppearance();
        showHud("Subtitle Style Applied");
    }

    @Override public void onSubtitlePreviewChanged() {
        if (subtitleOverlay != null) subtitleOverlay.applyAppearance();
    }

    @Override public void onVideoFilterChanged() {
        applyMpvVideoFilters();
        showHud("Picture Filters Updated");
    }

    @Override public void onVideoRotationChanged(int degrees) {
        videoRotationDeg = degrees % 360;
        applyVideoTransform();
        updatePipParams();
    }

    @Override public void scheduleSleepTimer(long delayMs, boolean atEndOfVideo, boolean atEndOfQueue) {
        handler.removeCallbacks(sleepStopRun);
        sleepAtEnd = atEndOfVideo;
        sleepAtQueueEnd = atEndOfQueue;
        if (!atEndOfVideo && !atEndOfQueue && delayMs > 0L) handler.postDelayed(sleepStopRun, delayMs);
    }

    @Override public void cancelSleepTimer() {
        handler.removeCallbacks(sleepStopRun);
        sleepAtEnd = false;
        sleepAtQueueEnd = false;
    }

    @Override public boolean isSleepAtEnd() { return sleepAtEnd; }
    @Override public boolean isSleepAtQueueEnd() { return sleepAtQueueEnd; }
    @Override public int getVideoRotationDeg() { return videoRotationDeg; }

    @Override public String buildDiagnosticsText() {
        MediaProbeHelper.MpvDiagnostics stats = new MediaProbeHelper.MpvDiagnostics();
        if (mpv != null && mpvInitialized) {
            stats.videoCodec = safeGetMpvString("video-codec", "");
            stats.audioCodec = safeGetMpvString("audio-codec-name", "");
            stats.hwdecCurrent = safeGetMpvString("hwdec-current", "");
            stats.videoWidth = safeGetMpvInt("video-params/w", mpvVideoWidth);
            stats.videoHeight = safeGetMpvInt("video-params/h", mpvVideoHeight);
            stats.fps = safeGetMpvDouble("estimated-vf-fps", safeGetMpvDouble("container-fps", 0.0));
            stats.droppedFrames = safeGetMpvInt("frame-drop-count", 0);
            stats.videoBitrateBps = Math.round(safeGetMpvDouble("video-bitrate", 0.0));
            stats.audioBitrateBps = Math.round(safeGetMpvDouble("audio-bitrate", 0.0));
            stats.voCurrent = safeGetMpvString("current-vo", "gpu");
            stats.aoCurrent = safeGetMpvString("current-ao", "");
        }
        return MediaProbeHelper.buildDiagnosticsText(
                getCurrentItem(), currentProbe, stats,
                activeDecoder, decoderMode, prefs.getAudioOutputMode(), currentSpeed);
    }

    @Override public String formatTime(long ms) { return fmt(ms); }
    @Override public long getAudioDelayMs() { return audioDelayMs; }
    @Override public void setAudioDelayMs(long ms) {
        audioDelayMs = ms;
        if (mpv != null && mpvInitialized) {
            try { mpv.setPropertyDouble("audio-delay", audioDelayMs / 1000.0); } catch (Exception ignored) {}
        }
    }
    @Override public long getSubDelayMs() { return subDelayMs; }
    @Override public void setSubDelayMs(long ms) {
        subDelayMs = ms;
        if (mpv != null && mpvInitialized && !usingExternalSubtitle) {
            try { mpv.setPropertyDouble("sub-delay", subDelayMs / 1000.0); } catch (Exception ignored) {}
        }
        updateExternalSubtitleAt(getCurrentPositionMs());
    }
    @Override public int getRatioMode() { return ratioMode; }
    @Override public float getZoomScale() { return zoomScale; }
    @Override public void applyRatioAndZoom(int newRatioMode, float newZoomScale) {
        ratioMode = Math.max(0, Math.min(ASPECT_NAMES.length - 1, newRatioMode));
        zoomScale = Math.max(0.5f, Math.min(3.0f, newZoomScale));
        applyRatioMode();
    }
    @Override public String[] getAspectNames() { return ASPECT_NAMES; }
    @Override public void openExternalSubtitlePicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, 202);
    }
    @Override public void openAudioEffectDialog() { showAudioEffectDialog(); }

    // --- PlayerOverlayHelper.Host implementation ---

    @Override public void onOverlayDrawerOpened() {
        handler.removeCallbacks(hideRun);
        hudControlsShowing = false;
        if (controlsOverlay != null) {
            controlsOverlay.animate().cancel();
            controlsOverlay.setAlpha(1f);
            controlsOverlay.setVisibility(View.GONE);
        }
        hideStartOverPill(false);
        updateSubtitleHudClearanceForState(false, false);
        hideSystemUI();
    }
    @Override public void onOverlayDrawerClosed() { hideControlsImmediately(); }
    @Override public void onSpeedClicked() { PlayerOverlayHelper.showSpeedSheet(this, this); }
    @Override public void onPlaybackSpeedSelected(float speed) {
        currentSpeed = Math.max(0.25f, Math.min(4.0f, speed));
        applySpeedToActiveEngine();
        prefs.setDefaultSpeed(currentSpeed);
        syncStateToEngineHolder();
    }
    @Override public void onBgPlayClicked() {
        isBgPlay = !isBgPlay;
        updateBgPlayTint();
        showHud(isBgPlay ? "Background Play: ON" : "Background Play: OFF");
        scheduleHide();
    }
    @Override public void onMuteClicked() {
        isMuted = !isMuted;
        applyMuteState();
        showHud(isMuted ? "Muted" : "Unmuted");
        scheduleHide();
    }
    @Override public void onRotateClicked() { toggleOrientation(); scheduleHide(); }
    @Override public void onScreenshotClicked() { scheduleHide(); takeScreenshot(); }
    @Override public void onNightModeClicked() {
        isNightMode = !isNightMode;
        nightOverlay.setVisibility(isNightMode ? View.VISIBLE : View.GONE);
        showHud(isNightMode ? "Night Mode: ON" : "Night Mode: OFF");
        scheduleHide();
    }
    @Override public void onMirrorClicked() {
        isMirrored = !isMirrored;
        applyVideoTransform();
        syncStateToEngineHolder();
        showHud(isMirrored ? "Mirror Flip: ON" : "Mirror Flip: OFF");
        scheduleHide();
    }
    @Override public void onQueueClicked() { PlayerOverlayHelper.showPlayingQueueSheet(this, this); }
    @Override public int getRepeatMode() { return repeatMode; }
    @Override public void onToggleRepeatMode() {
        repeatMode = (repeatMode + 1) % 3;
        syncStateToEngineHolder();
        showHud("Loop: " + new String[]{"Off", "One", "All"}[repeatMode]);
    }
    @Override public void onShuffleQueueClicked() {
        if (PlaylistHolder.currentList != null && PlaylistHolder.currentList.size() > 1) {
            VideoItem cur = PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
            Collections.shuffle(PlaylistHolder.currentList);
            PlaylistHolder.currentIndex = Math.max(0, PlaylistHolder.currentList.indexOf(cur));
            showHud("Queue Shuffled");
        }
    }
    @Override public void onQueueItemSelected(int index) {
        if (PlaylistHolder.currentList == null || index < 0 || index >= PlaylistHolder.currentList.size()) return;
        saveCurrentPos();
        PlaylistHolder.currentIndex = index;
        playCurrentIndex();
    }
    @Override public void onOpenAbRepeat() { showAbRepeatSheet(); }
    @Override public void onOpenBookmarks() { showBookmarksSheet(); }
    @Override public void onOpenSubtitleAppearance() { PlayerDialogsHelper.showSubtitleAppearanceSheet(this, this); }
    @Override public void onShareClicked() {
        VideoItem item = getCurrentItem();
        if (item == null || item.path == null || item.isVaultItem) {
            showHud("Cannot share this item");
            return;
        }
        try {
            Uri uri = item.path.startsWith("content://")
                    ? Uri.parse(item.path)
                    : FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(item.path));
            Intent sh = new Intent(Intent.ACTION_SEND);
            sh.setType("video/*");
            sh.putExtra(Intent.EXTRA_STREAM, uri);
            sh.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(sh, "Share Video"));
        } catch (Exception e) { showHud("Unable to share video"); }
    }
    @Override public void onAddToPlaylistClicked() {
        VideoItem item = getCurrentItem();
        if (item == null || item.path == null) return;
        final int token = beginModal();
        ArrayList<VideoItem> single = new ArrayList<>();
        single.add(item);
        ArrayList<String> existing = prefs.getPlaylistNames();
        if (!existing.isEmpty()) {
            String[] opts = new String[existing.size() + 1];
            for (int i = 0; i < existing.size(); i++) opts[i] = existing.get(i);
            opts[existing.size()] = "+ Create new playlist";
            AlertDialog dlg = UiHelper.showDialog(UiHelper.dialogBuilder(this)
                    .setTitle("Add to Playlist")
                    .setItems(opts, (d, w) -> {
                        if (w < existing.size()) {
                            prefs.addToPlaylist(existing.get(w), single);
                            showHud("Added to " + existing.get(w));
                        } else promptNewPlaylistForCurrent(single);
                    }));
            registerActiveDialog(dlg);
            dlg.setOnDismissListener(d -> endModal(token));
        } else {
            endModal(token);
            promptNewPlaylistForCurrent(single);
        }
    }
    private void promptNewPlaylistForCurrent(ArrayList<VideoItem> single) {
        final int token = beginModal();
        android.widget.EditText et = UiHelper.styledInput(this, "Playlist name", null);
        AlertDialog dlg = UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("New Playlist")
                .setView(UiHelper.wrapDialogInput(this, et))
                .setPositiveButton("Add", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (!n.isEmpty()) {
                        prefs.addToPlaylist(n, single);
                        showHud("Added to " + n);
                    }
                })
                .setNegativeButton("Cancel", null));
        registerActiveDialog(dlg);
        dlg.setOnDismissListener(d -> endModal(token));
    }
    @Override public void onToggleFavouriteClicked() {
        VideoItem item = getCurrentItem();
        if (item == null || item.path == null) return;
        prefs.toggleFavorite(item.path);
        boolean fav = prefs.isFavorite(item.path);
        showHud(fav ? "Added to Favourites" : "Removed from Favourites");
    }
    @Override public void onRefreshQuickTools() {
        updateBgPlayTint();
        syncMuteUiOnly();
    }
    @Override public boolean isBgPlayActive() { return isBgPlay; }
    @Override public boolean isMutedActive() { return isMuted; }
    @Override public boolean isNightModeActive() { return isNightMode; }
    @Override public boolean isMirroredActive() { return isMirrored; }
    @Override public int getActiveDecoderMode() { return activeDecoder > 0 ? activeDecoder : decoderMode; }
    @Override public void onDecoderSelected(int mode, boolean fileOnly) { applyDecoderMode(mode, fileOnly); }
    @Override public boolean isVideoDisplayEnabled() { return videoDisplayEnabled; }
    @Override public void setVideoDisplayEnabled(boolean enabled) {
        videoDisplayEnabled = enabled;
        if (mpvTextureView != null) {
            mpvTextureView.setVisibility(enabled ? View.VISIBLE : View.INVISIBLE);
        }
        if (mpv != null && mpvInitialized) {
            try { mpv.setPropertyString("vo", (enabled && mpvSurfaceAttached) ? "gpu" : "null"); } catch (Exception ignored) {}
        }
        showHud(enabled ? "Video Display: ON" : "Video Display: OFF (Audio Only)");
    }
    @Override public boolean areShortcutsEnabled() { return shortcutsEnabled; }
    @Override public void setShortcutsEnabled(boolean enabled) {
        shortcutsEnabled = enabled;
        if (floatingActionsRow != null) floatingActionsRow.setVisibility(enabled ? View.VISIBLE : View.GONE);
        updateSubtitleHudClearance(false);
        showHud(enabled ? "Shortcuts: ON" : "Shortcuts: OFF");
    }
    @Override public float getCurrentSpeed() { return currentSpeed; }
    @Override public int getVolumeBoost() { return volumeBoost; }
    @Override public void setVolumeBoost(int boost) {
        int limit = prefs != null ? prefs.getMaxVolumeLimit() : 100;
        volumeBoost = Math.max(100, Math.min(limit, boost));
        isMuted = false;
        applyMuteState();
    }
    @Override public void onToggleSwAudioDecoder(boolean enabled) {
        prefs.setSwAudioDecoder(enabled);
        showHud(enabled ? "SW Audio Decoder: ON (libmpv)" : "SW Audio Decoder: OFF");
    }
    @Override public void onToggleStereoMono() {
        boolean next = !prefs.isStereoMono();
        prefs.raw().edit().putBoolean("mono_audio", next).apply();
        applyMpvStereoMode();
        showHud(next ? "Stereo Mode: Mono" : "Stereo Mode: Stereo");
    }
    @Override public void openExternalAudioPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        startActivityForResult(i, 203);
    }
    @Override public @Nullable String getExternalSubtitleName() { return externalSubtitleName; }
    @Override public boolean isUsingExternalSubtitle() { return usingExternalSubtitle; }
    @Override public void selectExternalSubtitle() {
        usingExternalSubtitle = true;
        disableEmbeddedSubtitleTrack();
        if (activeKeyPath != null && prefs != null && externalSubtitleName != null) {
            prefs.saveSubTrackSpec(activeKeyPath, "EXT_PRE:" + externalSubtitleName);
        }
        updateExternalSubtitleAt(getCurrentPositionMs());
        scheduleExtSubtitleTickIfNeeded();
    }
    @Override public int getSubSpeedPercent() { return subSpeedPercent; }
    @Override public void setSubSpeedPercent(int pct) {
        subSpeedPercent = Math.max(50, Math.min(200, pct));
        updateExternalSubtitleAt(getCurrentPositionMs());
    }
    @Override public void resetSubtitlePosition() { if (subtitleOverlay != null) subtitleOverlay.resetPosition(); }

    private void updateAbBadgeUi() {
        if (tvAbBadge == null) return;
        if (abStartMs >= 0L && abEndMs > abStartMs + 500L) {
            tvAbBadge.setText("A-B Loop: " + fmt(abStartMs) + " – " + fmt(abEndMs));
            tvAbBadge.setVisibility(View.VISIBLE);
        } else if (abStartMs >= 0L) {
            tvAbBadge.setText("A-B Point A: " + fmt(abStartMs));
            tvAbBadge.setVisibility(View.VISIBLE);
        } else {
            tvAbBadge.setVisibility(View.GONE);
        }
    }

    private void showAbRepeatSheet() {
        if (!hasActivePlayer()) return;
        final int token = beginModal();
        BottomSheetDialog bs = new BottomSheetDialog(this);
        registerActiveDialog(bs);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_sheet_dark);
        root.setPadding(UiHelper.dp(this, 24), UiHelper.dp(this, 18), UiHelper.dp(this, 24), UiHelper.dp(this, 22));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("A-B Repeat");
        tvTitle.setTextColor(0x99F5F7FA);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        root.addView(tvTitle);

        TextView tvStatus = new TextView(this);
        tvStatus.setTextColor(0xFFF5F7FA);
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tvStatus.setPadding(0, UiHelper.dp(this, 10), 0, UiHelper.dp(this, 16));
        root.addView(tvStatus);

        Runnable syncLabel = () -> {
            String aTxt = abStartMs >= 0L ? fmt(abStartMs) : "Not set";
            String bTxt = abEndMs >= 0L ? fmt(abEndMs) : "Not set";
            boolean active = abStartMs >= 0L && abEndMs > abStartMs + 500L;
            tvStatus.setText("Point A: " + aTxt + "    •    Point B: " + bTxt + (active ? "\nLoop active" : ""));
            updateAbBadgeUi();
        };
        syncLabel.run();

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView btnSetA = UiHelper.makeSheetActionBtn(this, "Set A", true, ACCENT_LIME, v -> {
            abStartMs = getCurrentPositionMs();
            if (abEndMs >= 0L && abEndMs <= abStartMs + 500L) abEndMs = -1L;
            syncLabel.run();
            showHud("Point A set: " + fmt(abStartMs));
        });
        TextView btnSetB = UiHelper.makeSheetActionBtn(this, "Set B", true, ACCENT_LIME, v -> {
            long cur = getCurrentPositionMs();
            if (abStartMs < 0L) abStartMs = 0L;
            if (cur <= abStartMs + 500L) {
                showHud("Point B must be after Point A");
                return;
            }
            abEndMs = cur;
            syncLabel.run();
            requestSeek(abStartMs, true, true, true);
            showHud("A-B Loop Active");
        });
        TextView btnClear = UiHelper.makeSheetActionBtn(this, "Reset", false, 0xFF1F2430, v -> {
            abStartMs = -1L;
            abEndMs = -1L;
            syncLabel.run();
            showHud("A-B Repeat Off");
            bs.dismiss();
        });
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, UiHelper.dp(this, 42), 1f);
        bLp.setMarginEnd(UiHelper.dp(this, 8));
        btnRow.addView(btnSetA, bLp);
        btnRow.addView(btnSetB, new LinearLayout.LayoutParams(0, UiHelper.dp(this, 42), 1f));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, UiHelper.dp(this, 42), 1f);
        cLp.setMarginStart(UiHelper.dp(this, 8));
        btnRow.addView(btnClear, cLp);
        root.addView(btnRow);

        bs.setContentView(root);
        UiHelper.setupCompactPlayerSheet(bs);
        bs.setOnDismissListener(d -> endModal(token));
        bs.show();
    }

    private void showBookmarksSheet() {
        VideoItem cur = getCurrentItem();
        if (cur == null || cur.path == null || cur.isVaultItem) {
            showHud("Bookmarks unavailable");
            return;
        }
        final int token = beginModal();
        BottomSheetDialog bs = new BottomSheetDialog(this);
        registerActiveDialog(bs);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_sheet_dark);
        root.setPadding(UiHelper.dp(this, 24), UiHelper.dp(this, 18), UiHelper.dp(this, 24), UiHelper.dp(this, 22));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("Bookmarks");
        tvTitle.setTextColor(0x99F5F7FA);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        root.addView(tvTitle);

        long nowPos = getCurrentPositionMs();
        TextView btnAdd = UiHelper.makeSheetActionBtn(this, "+ Add Bookmark at " + fmt(nowPos), true, ACCENT_LIME, null);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-1, UiHelper.dp(this, 42));
        addLp.topMargin = UiHelper.dp(this, 12);
        addLp.bottomMargin = UiHelper.dp(this, 14);
        root.addView(btnAdd, addLp);

        MaxHeightScrollView scroll = new MaxHeightScrollView(this);
        scroll.setMaxHeightFraction(0.38f);
        LinearLayout listCol = new LinearLayout(this);
        listCol.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(listCol);
        root.addView(scroll);

        final Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            listCol.removeAllViews();
            ArrayList<BookmarkItem> items = prefs.getBookmarks(cur.path);
            if (items.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("No bookmarks yet for this video.");
                empty.setTextColor(0x8CF5F7FA);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                empty.setPadding(0, UiHelper.dp(this, 8), 0, UiHelper.dp(this, 8));
                listCol.addView(empty);
                return;
            }
            for (int i = 0; i < items.size(); i++) {
                final int idx = i;
                BookmarkItem b = items.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(UiHelper.dp(this, 46));
                row.setPadding(0, UiHelper.dp(this, 4), 0, UiHelper.dp(this, 4));

                TextView tvTime = new TextView(this);
                tvTime.setText(fmt(b.positionMs));
                tvTime.setTextColor(ACCENT_LIME);
                tvTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                tvTime.setTypeface(Typeface.DEFAULT_BOLD);
                tvTime.setFontFeatureSettings("tnum");
                tvTime.setMinWidth(UiHelper.dp(this, 60));
                row.addView(tvTime);

                TextView tvLbl = new TextView(this);
                tvLbl.setText(b.label != null ? b.label : "Bookmark");
                tvLbl.setTextColor(0xE6F5F7FA);
                tvLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                tvLbl.setMaxLines(1);
                tvLbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(tvLbl, new LinearLayout.LayoutParams(0, -2, 1f));

                TextView btnDel = new TextView(this);
                btnDel.setText("\u2715");
                btnDel.setTextColor(CORAL_RED);
                btnDel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                btnDel.setGravity(Gravity.CENTER);
                btnDel.setMinWidth(UiHelper.dp(this, 36));
                btnDel.setMinHeight(UiHelper.dp(this, 36));
                btnDel.setOnClickListener(v -> {
                    prefs.removeBookmark(cur.path, idx);
                    rebuild[0].run();
                });
                row.addView(btnDel);

                row.setOnClickListener(v -> {
                    bs.dismiss();
                    seekImmediate(b.positionMs);
                });
                listCol.addView(row);
            }
        };
        rebuild[0].run();

        btnAdd.setOnClickListener(v -> {
            long captureMs = getCurrentPositionMs();
            prefs.addBookmark(cur.path, captureMs, "Bookmark @ " + fmt(captureMs));
            rebuild[0].run();
            showHud("Bookmark saved (" + fmt(captureMs) + ")");
        });

        bs.setContentView(root);
        UiHelper.setupCompactPlayerSheet(bs);
        bs.setOnDismissListener(d -> endModal(token));
        bs.show();
    }

    private void handleBackNavigation() {
        if (PlayerOverlayHelper.isAnyOverlayOpen(this)) {
            PlayerOverlayHelper.dismissAllOverlays(this, this);
            return;
        }
        if (isBgPlay && hasActivePlayer() && !isEnded) {
            detachToBackgroundService();
            finish();
            return;
        }
        detachedToBgService = false;
        finish();
    }

    @Override
    public void onBackPressed() {
        handleBackNavigation();
    }

    // --- LIFECYCLE & PIP / BACKGROUND CLEANUP ---

    private void detachToBackgroundService() {
        saveCurrentPos();
        syncStateToEngineHolder();
        detachedToBgService = true;
        detachMpvObserver();
        detachMpvSurfaceFromEngine();
        NexaPlaybackService.startOrUpdate(this);
    }

    private void handleMpvSurfacesRestoredFromBackground() {
        if (!leftToBackground) return;
        leftToBackground = false;
        boolean wantPlay = resumeAfterBackground;
        resumeAfterBackground = false;
        if (mpv == null || !mpvInitialized || isFinishing() || isDestroyed()) return;
        attachMpvSurfaceIfAvailable();
        resizeMpvTextureView();
        applyVideoTransform();
        if (wantPlay && !isEnded) {
            isPausedByUser = false;
            syncAudioFocusPolicy(true);
            try { mpv.setPropertyBoolean("pause", false); } catch (Exception ignored) {}
            applyMpvVolumeAndMute();
            if (btnPlayPause != null) btnPlayPause.setImageResource(R.drawable.ic_pause);
            updateMediaSessionState(PlaybackState.STATE_PLAYING);
            scheduleExtSubtitleTickIfNeeded();
        }
        updatePipParams();
    }

    @Override
    protected void onStart() {
        super.onStart();
        NexaPlaybackEngineHolder.get().attachedCallbacks = holderCallbacks;
        attachMpvObserver();
        if (mpv != null && mpvInitialized && mpvTextureView != null) {
            attachMpvSurfaceIfAvailable();
            if (leftToBackground && surfacesCreated) {
                handleMpvSurfacesRestoredFromBackground();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(pipDismissCleanupRun);
        wasInPipMode = false;
        pendingPipExitCheck = false;
        pipSessionActive = false;
        applyControlCustomizations();
        if (subtitleOverlay != null) {
            int sw = videoStageContainer != null ? videoStageContainer.getWidth() : 0;
            int sh = videoStageContainer != null ? videoStageContainer.getHeight() : 0;
            subtitleOverlay.setDisplayScaleContext(false, sw, sh);
        }
        if (isMuted) applyMuteState();
        attachMpvSurfaceIfAvailable();
        if (!leftToBackground && resumeAfterBackground && hasStartedPlayback) {
            resumeAfterBackground = false;
            resumePlayback();
        } else if (!leftToBackground && hasStartedPlayback && !isPausedByUser && !isEnded && !isPlaybackRunning()) {
            resumePlayback();
        } else {
            syncAudioFocusPolicy(isPlaybackRunning() || (!isPausedByUser && !isEnded && hasStartedPlayback));
        }
        if (showControlsAfterPipExpand) {
            showControlsAfterPipExpand = false;
            if (!isLocked) showControls();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(pendingPausedFramePauseRun);
        pendingPausedFrameRefresh = false;
        saveCurrentPos();
        boolean pip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode();
        if (!isBgPlay && !pip && !pipSessionActive && !isChangingConfigurations()) {
            boolean wasPlaying = isPlaybackRunning() || !isPausedByUser;
            if (!leftToBackground) resumeAfterBackground = wasPlaying;
            if (isPlaybackRunning()) pausePlayback();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(pipDismissCleanupRun);
        boolean pip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode();
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean screenOn = pm == null || pm.isInteractive();
        if ((pendingPipExitCheck || wasInPipMode || pipSessionActive) && screenOn && !isChangingConfigurations()) {
            terminatePipSessionAndAudio();
            return;
        }
        if (isBgPlay && hasActivePlayer() && !pip && !isChangingConfigurations() && !isFinishing()) {
            syncStateToEngineHolder();
            NexaPlaybackService.startOrUpdate(this);
        }
        if (!pip && !isChangingConfigurations() && mpv != null && mpvInitialized) {
            leftToBackground = !isBgPlay;
            detachMpvSurfaceFromEngine();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        playbackSeq++;
        pendingPausedFrameRefresh = false;
        pendingPlayStartRun = null;
        handler.removeCallbacksAndMessages(null);
        playerBgExec.shutdownNow();
        NexaPlaybackEngineHolder holder = NexaPlaybackEngineHolder.get();
        if (holder.attachedCallbacks == holderCallbacks) {
            holder.attachedCallbacks = null;
        }
        if (noisyReceiverRegistered) {
            try { unregisterReceiver(noisyReceiver); } catch (Exception ignored) {}
            noisyReceiverRegistered = false;
        }
        if (pipReceiverRegistered) {
            try { unregisterReceiver(pipControlReceiver); } catch (Exception ignored) {}
            pipReceiverRegistered = false;
        }
        saveCurrentPos();
        detachMpvObserver();
        if (detachedToBgService) {
            syncStateToEngineHolder();
            return;
        }
        if (isChangingConfigurations()) return;

        detachMpvSurfaceFromEngine();
        if (mpvSurface != null) {
            try { mpvSurface.release(); } catch (Exception ignored) {}
            mpvSurface = null;
        }

        holder.mpv = mpv;
        holder.mpvInitialized = mpvInitialized;
        holder.mpvSurfaceAttached = mpvSurfaceAttached;
        holder.mediaSession = mediaSession;
        holder.focusListener = focusListener;
        holder.audioFocusRequestObj = audioFocusRequestObj;
        holder.stopAndReleaseAll(this);

        mpv = null;
        mpvInitialized = false;
        mpvSurfaceAttached = false;
        mediaSession = null;
        focusListener = null;
        audioFocusRequestObj = null;
        hasAudioFocus = false;

        cleanupVaultPlay();
        if (tempSubFile != null && tempSubFile.exists()) tempSubFile.delete();
        if (tempAudioFile != null && tempAudioFile.exists()) tempAudioFile.delete();
        if (tempIntentVideoFile != null && tempIntentVideoFile.exists()) tempIntentVideoFile.delete();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, R.anim.player_fade_out);
    }
}
