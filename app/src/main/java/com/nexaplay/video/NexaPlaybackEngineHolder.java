package com.nexaplay.video;

import android.content.Context;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import androidx.annotation.Nullable;
import dev.jdtech.mpv.MPVLib;
import java.util.List;
import java.util.Locale;

public final class NexaPlaybackEngineHolder {

    public interface AttachedPlayerCallbacks {
        void onServicePlayPause();
        void onServiceNext();
        void onServicePrev();
        void onServiceCloseRequested();
    }

    private static final NexaPlaybackEngineHolder INSTANCE = new NexaPlaybackEngineHolder();

    public static NexaPlaybackEngineHolder get() {
        return INSTANCE;
    }

    private NexaPlaybackEngineHolder() {}

    @Nullable public MPVLib mpv;
    public boolean mpvInitialized = false;
    public boolean mpvSurfaceAttached = false;
    public final NexaAudioFxHelper audioFxHelper = new NexaAudioFxHelper();
    @Nullable public MediaSession mediaSession;
    @Nullable public AudioManager.OnAudioFocusChangeListener focusListener;
    @Nullable public Object audioFocusRequestObj;

    public boolean bgServiceActive = false;
    public boolean hasActiveSession = false;
    public boolean hasAudioFocus = false;
    public boolean isPausedByUser = false;
    public boolean isMuted = false;
    public boolean isEnded = false;

    @Nullable public String activePlayPath;
    @Nullable public String activeKeyPath;
    @Nullable public String activeTitle;
    @Nullable public String activeFolderName;

    public int volumeBoost = 100;
    public int eqPresetIndex = 0;
    public int activeDecoder = MediaProbeHelper.DECODER_HW;
    public int repeatMode = 0;
    public int ratioMode = 0;
    public int videoRotationDeg = 0;
    public boolean isMirrored = false;
    public float zoomScale = 1.0f;
    public float currentSpeed = 1.0f;
    public long audioDelayMs = 0L;
    public long subDelayMs = 0L;
    public int subSpeedPercent = 100;
    public long totalLen = 0L;
    public int videoWidth = 0;
    public int videoHeight = 0;
    public float pixelRatio = 1.0f;
    public boolean usingExternalSubtitle = false;
    @Nullable public String externalSubtitleName;
    @Nullable public List<SubtitleCueParser.Cue> activeExternalCues;

    @Nullable public AttachedPlayerCallbacks attachedCallbacks;

    /**
     * Resolves a local path or content:// URI into an mpv-readable media URI (fdclose:// for content URIs).
     */
    public static String resolveMpvMediaUri(@Nullable Context ctx, @Nullable String path) {
        if (path == null) return "";
        if (path.startsWith("content://") && ctx != null) {
            try {
                ParcelFileDescriptor pfd = ctx.getContentResolver().openFileDescriptor(Uri.parse(path), "r");
                if (pfd != null) {
                    int fd = pfd.detachFd();
                    return "fdclose://" + fd;
                }
            } catch (Exception ignored) {}
        }
        return path;
    }

    public boolean isSessionAliveFor(@Nullable String keyPath) {
        if (!hasActiveSession || keyPath == null || activeKeyPath == null) return false;
        return keyPath.equals(activeKeyPath) && mpv != null && mpvInitialized;
    }

    public boolean isPlaybackRunning() {
        try {
            if (mpv == null || !mpvInitialized || isEnded) return false;
            Boolean paused = mpv.getPropertyBoolean("pause");
            return !Boolean.TRUE.equals(paused);
        } catch (Exception ignored) {
            return false;
        }
    }

    public long getCurrentPositionMs() {
        try {
            if (mpv != null && mpvInitialized) {
                Double sec = mpv.getPropertyDouble("time-pos");
                if (sec != null && sec > 0.0) {
                    return Math.round(sec * 1000.0);
                }
            }
        } catch (Exception ignored) {}
        return 0L;
    }

    public long getTotalDurationMs() {
        try {
            if (mpv != null && mpvInitialized) {
                Double dur = mpv.getPropertyDouble("duration");
                if (dur != null && dur > 0.0) {
                    return Math.round(dur * 1000.0);
                }
            }
        } catch (Exception ignored) {}
        return Math.max(0L, totalLen);
    }

    public void savePositionIfPossible(Context context) {
        if (context == null || activeKeyPath == null) return;
        VideoItem item = getCurrentPlaylistItem();
        if (item != null && item.isVaultItem) return;
        long pos = getCurrentPositionMs();
        long dur = getTotalDurationMs();
        PrefsManager pm = new PrefsManager(context.getApplicationContext());
        if (dur > 0 && pos >= Math.max(0, dur - 1500L)) {
            pm.savePosition(activeKeyPath, 0L);
            pm.setCompleted(activeKeyPath, true);
        } else if (pos > 0L) {
            pm.savePosition(activeKeyPath, pos);
        }
    }

    @Nullable
    public VideoItem getCurrentPlaylistItem() {
        if (PlaylistHolder.currentList != null
                && PlaylistHolder.currentIndex >= 0
                && PlaylistHolder.currentIndex < PlaylistHolder.currentList.size()) {
            return PlaylistHolder.currentList.get(PlaylistHolder.currentIndex);
        }
        return null;
    }

    public void handlePlayPauseFromService(Context context) {
        AttachedPlayerCallbacks cb = attachedCallbacks;
        if (cb != null) {
            cb.onServicePlayPause();
            return;
        }
        if (isPlaybackRunning() || !isPausedByUser) {
            isPausedByUser = true;
            try {
                if (mpv != null && mpvInitialized) mpv.setPropertyBoolean("pause", true);
            } catch (Exception ignored) {}
            abandonAudioFocusCompat(context);
            updateSessionState(PlaybackState.STATE_PAUSED);
        } else {
            isPausedByUser = false;
            isEnded = false;
            syncHeadlessAudioFocus(context, true);
            try {
                if (mpv != null && mpvInitialized) mpv.setPropertyBoolean("pause", false);
            } catch (Exception ignored) {}
            updateSessionState(PlaybackState.STATE_PLAYING);
        }
        savePositionIfPossible(context);
        NexaPlaybackService.updateIfRunning(context);
    }

    public void handleNextFromService(Context context) {
        AttachedPlayerCallbacks cb = attachedCallbacks;
        if (cb != null) {
            cb.onServiceNext();
            return;
        }
        if (PlaylistHolder.currentList == null || PlaylistHolder.currentList.isEmpty()) return;
        if (PlaylistHolder.currentIndex + 1 < PlaylistHolder.currentList.size()) {
            savePositionIfPossible(context);
            PlaylistHolder.currentIndex++;
            playHeadlessCurrentIndex(context);
        }
    }

    public void handlePrevFromService(Context context) {
        AttachedPlayerCallbacks cb = attachedCallbacks;
        if (cb != null) {
            cb.onServicePrev();
            return;
        }
        if (PlaylistHolder.currentList == null || PlaylistHolder.currentList.isEmpty()) return;
        if (PlaylistHolder.currentIndex > 0) {
            savePositionIfPossible(context);
            PlaylistHolder.currentIndex--;
            playHeadlessCurrentIndex(context);
        }
    }

    private void playHeadlessCurrentIndex(Context context) {
        VideoItem item = getCurrentPlaylistItem();
        if (item == null || item.path == null || item.isVaultItem) return;
        if (mpv == null || !mpvInitialized) return;

        activeKeyPath = item.path;
        activePlayPath = item.path;
        activeTitle = item.title != null ? item.title : "Media";
        activeFolderName = item.folderName;
        totalLen = Math.max(0L, item.duration);
        isPausedByUser = false;
        isEnded = false;
        PlaylistHolder.lastPlayedPath = item.path;

        PrefsManager pm = new PrefsManager(context.getApplicationContext());
        pm.addHistory(item.path, item.title);
        pm.markWatched(item.path);
        long startPos = pm.isResumeEnabled() ? PrefsManager.computeResumeBackstepMs(pm.getPosition(item.path), item.duration) : 0L;

        syncHeadlessAudioFocus(context, true);
        try {
            String resolved = resolveMpvMediaUri(context, item.path);
            if (startPos >= 2000L) {
                mpv.setPropertyString("start", String.format(Locale.US, "%.3f", startPos / 1000.0));
            } else {
                mpv.setPropertyString("start", "none");
            }
            mpv.setPropertyDouble("speed", currentSpeed);
            mpv.setPropertyDouble("volume", isMuted ? 0.0 : volumeBoost);
            mpv.command(new String[]{"loadfile", resolved, "replace"});
            mpv.setPropertyBoolean("pause", false);
            updateSessionState(PlaybackState.STATE_PLAYING);
        } catch (Exception ignored) {}
        NexaPlaybackService.updateIfRunning(context);
    }

    private void syncHeadlessAudioFocus(@Nullable Context context, boolean playing) {
        if (context == null) return;
        boolean wantFocus = new PrefsManager(context.getApplicationContext()).isAudioFocus();
        if (wantFocus && playing) {
            AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            if (focusListener == null) {
                focusListener = focusChange -> {
                    if (focusChange == AudioManager.AUDIOFOCUS_LOSS
                            || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        if (mpv != null && mpvInitialized) {
                            try { mpv.setPropertyBoolean("pause", true); } catch (Exception ignored) {}
                        }
                        isPausedByUser = true;
                        updateSessionState(PlaybackState.STATE_PAUSED);
                        NexaPlaybackService.updateIfRunning(context.getApplicationContext());
                    }
                };
            }
            int res;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!(audioFocusRequestObj instanceof AudioFocusRequest)) {
                    android.media.AudioAttributes sysAttrs = new android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build();
                    audioFocusRequestObj = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(sysAttrs)
                            .setAcceptsDelayedFocusGain(false)
                            .setWillPauseWhenDucked(false)
                            .setOnAudioFocusChangeListener(focusListener)
                            .build();
                }
                res = am.requestAudioFocus((AudioFocusRequest) audioFocusRequestObj);
            } else {
                res = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
            hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED);
        } else if (!wantFocus) {
            abandonAudioFocusCompat(context);
        }
    }

    private void abandonAudioFocusCompat(@Nullable Context context) {
        if (context == null) return;
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequestObj instanceof AudioFocusRequest) {
                    am.abandonAudioFocusRequest((AudioFocusRequest) audioFocusRequestObj);
                } else if (focusListener != null) {
                    am.abandonAudioFocus(focusListener);
                }
            } catch (Exception ignored) {}
        }
        hasAudioFocus = false;
    }

    public void updateSessionState(int state) {
        if (mediaSession == null) return;
        try {
            PlaybackState ps = new PlaybackState.Builder()
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                            | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND | PlaybackState.ACTION_SEEK_TO)
                    .setState(state, getCurrentPositionMs(), currentSpeed)
                    .build();
            mediaSession.setPlaybackState(ps);
        } catch (Exception ignored) {}
    }

    public void handleCloseFromService(Context context) {
        savePositionIfPossible(context);
        AttachedPlayerCallbacks cb = attachedCallbacks;
        if (cb != null) {
            cb.onServiceCloseRequested();
            return;
        }
        stopAndReleaseAll(context);
    }

    public void stopAndReleasePlayerOnly() {
        audioFxHelper.release();
        if (mpv != null) {
            try {
                mpv.command(new String[]{"stop"});
            } catch (Exception ignored) {}
            try {
                if (mpvSurfaceAttached) {
                    mpv.setPropertyString("vo", "null");
                    mpv.detachSurface();
                    mpvSurfaceAttached = false;
                }
            } catch (Exception ignored) {}
            try {
                mpv.destroy();
            } catch (Exception ignored) {}
            mpv = null;
        }
        mpvInitialized = false;
        mpvSurfaceAttached = false;
        hasActiveSession = false;
        activePlayPath = null;
        activeKeyPath = null;
        activeExternalCues = null;
        externalSubtitleName = null;
        usingExternalSubtitle = false;
    }

    public void stopAndReleaseAll(@Nullable Context context) {
        if (context != null) {
            savePositionIfPossible(context);
            NexaPlaybackService.stopService(context);
            abandonAudioFocusCompat(context);
            focusListener = null;
            audioFocusRequestObj = null;
        }
        if (mediaSession != null) {
            try { mediaSession.setActive(false); mediaSession.release(); } catch (Exception ignored) {}
            mediaSession = null;
        }
        stopAndReleasePlayerOnly();
        bgServiceActive = false;
    }
}
