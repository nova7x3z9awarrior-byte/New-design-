package com.nexaplay.video;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.widget.SearchView;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private RecyclerView recyclerView;
    private AppBarLayout appBarLayout;
    private TextView tvTopTitle, tvEmpty, tvSelectedCount, tvAllFoldersDrop, tvNavVideo, tvNavSettings, tvCountSummary, tvPullRefresh;
    private TextView tvChipContinue, tvChipRecentlyAdded, tvChipUnplayed, tvChipRecent, tvChipFavs, tvChipPlaylist, tvResumeTitle;
    private ImageView btnBackMain, btnViewToggle, btnFilter, ivNavVideo, ivNavSettings;
    private SearchView searchView;
    private ProgressBar scanProgressBar, pullRefreshSpinner;
    private LinearLayout fabResumePill, emptyContainer, pullRefreshHeader;
    private LinearLayout chipContinue, chipRecentlyAdded, chipUnplayed, chipRecent, chipFavs, chipPlaylist;
    private View topBar, selectionHeaderBar, selectionActionBar, chipBar, subFilterBar, mainRoot, settingsTabPanel, homeCoordinator;
    private View headerContainer, collapsibleHeader, divFilterView, bottomBar, bottomDivider, footerContainer, footerNavSpacer;
    private ImageView btnActionSelectAll;
    private View destinationPickerOverlay, pickerHeader, pickerSafeSpacer;
    private TextView tvPickerTitle, tvPickerBreadcrumb, tvPickerEmpty, btnPickerConfirm;
    private RecyclerView rvPickerFolders;
    private boolean pickerMoveMode = true;
    private File currentPickerDir;
    private Insets lastSysInsets = Insets.NONE;
    private PrefsManager prefs;
    private VaultManager vaultManager;
    private Typeface brandTypeface, regularTitleTypeface;
    private final ExecutorService scanExec = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean scanRunning = false, rescanQueued = false;
    private long lastLibrarySignature = 0L;
    private ContentObserver mediaObserver;
    private final Runnable debouncedMediaRefresh = () -> {
        if (isFinishing() || isDestroyed() || !hasPerm()) return;
        loadVideos(true);
    };
    private boolean searchHasText = false, sortAsc = true;
    private boolean pullingDown = false, pullTriggered = false;
    private float pullStartX = 0f, pullStartY = 0f;
    private Boolean lastIsGrid = null;
    private int lastGridCols = -1;
    private String lastRenderKey = null, pendingRestoreFolderName = null, currentSearchQuery = "";
    private boolean currentHeaderExpanded = true;
    private final HashMap<String, Parcelable> scrollStates = new HashMap<>();
    private final HashMap<String, Boolean> headerExpandedStates = new HashMap<>();
    private final MediaLibraryScanner.FilterSpec filterSpec = new MediaLibraryScanner.FilterSpec();

    private static volatile boolean libraryLoaded = false, appSessionUnlocked = false;
    private static final ArrayList<FolderItem> cachedFolders = new ArrayList<>();
    private static final ArrayList<VideoItem> cachedVideos = new ArrayList<>();
    private final ArrayList<FolderItem> allFolders = new ArrayList<>(), filteredFolders = new ArrayList<>();
    private final ArrayList<VideoItem> allVideos = new ArrayList<>(), currentVideos = new ArrayList<>(), filteredVideos = new ArrayList<>();
    private final HashSet<String> selectedPaths = new HashSet<>();
    private final HashSet<String> selectedFolderNames = new HashSet<>();
    private FolderItem openFolder = null;
    private boolean resumeFabHiddenByScroll = false;
    private int category = 0, navMode = 0, sortMode = 0;
    private String activePlaylist = null;

    private final ActivityResultLauncher<Uri> safFolderPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null) return;
                try {
                    getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {}
                String name = resolveSafDisplayName(uri);
                prefs.addSafFolder(uri.toString(), name);
                Toast.makeText(this, "Added folder: " + name, Toast.LENGTH_SHORT).show();
                markLibraryDirty();
                loadVideos(false);
            });

    public static ArrayList<FolderItem> getCachedFolders(Context ctx) {
        synchronized (cachedFolders) {
            if (cachedFolders.isEmpty()) {
                MediaLibraryScanner.ScanResult res = MediaLibraryScanner.loadCacheFromDisk(ctx);
                if (res != null) {
                    cachedVideos.clear();
                    cachedVideos.addAll(res.allMedia);
                    cachedFolders.clear();
                    cachedFolders.addAll(res.folders);
                    libraryLoaded = !res.allMedia.isEmpty();
                }
            }
            return new ArrayList<>(cachedFolders);
        }
    }

    public static void markLibraryDirty() { libraryLoaded = false; }

    @Override protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.AppTheme);
        prefs = new PrefsManager(this);
        loadSortForCurrentScope();
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        getWindow().setBackgroundDrawableResource(R.color.nexa_bg);
        vaultManager = new VaultManager(this);

        mainRoot = findViewById(R.id.mainRoot);
        headerContainer = findViewById(R.id.headerContainer);
        collapsibleHeader = findViewById(R.id.collapsibleHeader);
        homeCoordinator = findViewById(R.id.homeCoordinator);
        appBarLayout = findViewById(R.id.appBarLayout);
        recyclerView = findViewById(R.id.recyclerView);
        pullRefreshHeader = findViewById(R.id.pullRefreshHeader);
        pullRefreshSpinner = findViewById(R.id.pullRefreshSpinner);
        tvPullRefresh = findViewById(R.id.tvPullRefresh);
        tvTopTitle = findViewById(R.id.tvTopTitle);
        tvEmpty = findViewById(R.id.tvEmpty);
        emptyContainer = findViewById(R.id.emptyContainer);
        tvSelectedCount = findViewById(R.id.tvSelectedCount);
        tvCountSummary = findViewById(R.id.tvCountSummary);
        btnBackMain = findViewById(R.id.btnBackMain);
        searchView = findViewById(R.id.searchView);
        scanProgressBar = findViewById(R.id.scanProgressBar);
        topBar = findViewById(R.id.topBar);
        selectionHeaderBar = findViewById(R.id.selectionHeaderBar);
        selectionActionBar = findViewById(R.id.selectionActionBar);
        footerContainer = findViewById(R.id.footerContainer);
        footerNavSpacer = findViewById(R.id.footerNavSpacer);
        btnActionSelectAll = findViewById(R.id.btnActionSelectAll);
        destinationPickerOverlay = findViewById(R.id.destinationPickerOverlay);
        pickerHeader = findViewById(R.id.pickerHeader);
        pickerSafeSpacer = findViewById(R.id.pickerSafeSpacer);
        tvPickerTitle = findViewById(R.id.tvPickerTitle);
        tvPickerBreadcrumb = findViewById(R.id.tvPickerBreadcrumb);
        tvPickerEmpty = findViewById(R.id.tvPickerEmpty);
        btnPickerConfirm = findViewById(R.id.btnPickerConfirm);
        rvPickerFolders = findViewById(R.id.rvPickerFolders);
        settingsTabPanel = findViewById(R.id.settingsTabPanel);
        chipBar = findViewById(R.id.chipBar);
        subFilterBar = findViewById(R.id.subFilterBar);
        divFilterView = findViewById(R.id.divFilterView);
        bottomBar = findViewById(R.id.bottomBar);
        bottomDivider = findViewById(R.id.bottomDivider);
        chipContinue = findViewById(R.id.chipContinue);
        tvChipContinue = findViewById(R.id.tvChipContinue);
        chipRecentlyAdded = findViewById(R.id.chipRecentlyAdded);
        tvChipRecentlyAdded = findViewById(R.id.tvChipRecentlyAdded);
        chipUnplayed = findViewById(R.id.chipUnplayed);
        tvChipUnplayed = findViewById(R.id.tvChipUnplayed);
        chipRecent = findViewById(R.id.chipRecent);
        tvChipRecent = findViewById(R.id.tvChipRecent);
        chipFavs = findViewById(R.id.chipFavs);
        tvChipFavs = findViewById(R.id.tvChipFavs);
        chipPlaylist = findViewById(R.id.chipPlaylist);
        tvChipPlaylist = findViewById(R.id.tvChipPlaylist);
        tvAllFoldersDrop = findViewById(R.id.tvAllFoldersDrop);
        btnFilter = findViewById(R.id.btnFilter);
        btnViewToggle = findViewById(R.id.btnViewToggle);
        fabResumePill = findViewById(R.id.fabResumePill);
        tvResumeTitle = findViewById(R.id.tvResumeTitle);
        ivNavVideo = findViewById(R.id.ivNavVideo);
        ivNavSettings = findViewById(R.id.ivNavSettings);
        tvNavVideo = findViewById(R.id.tvNavVideo);
        tvNavSettings = findViewById(R.id.tvNavSettings);

        if (rvPickerFolders != null) {
            LinearLayoutManager pickerLm = new LinearLayoutManager(this);
            pickerLm.setInitialPrefetchItemCount(6);
            rvPickerFolders.setLayoutManager(pickerLm);
            rvPickerFolders.setHasFixedSize(true);
            rvPickerFolders.setItemViewCacheSize(16);
            if (rvPickerFolders.getItemAnimator() instanceof androidx.recyclerview.widget.SimpleItemAnimator) {
                ((androidx.recyclerview.widget.SimpleItemAnimator) rvPickerFolders.getItemAnimator()).setSupportsChangeAnimations(false);
            }
        }
        setupDestinationPicker();

        try { brandTypeface = ResourcesCompat.getFont(this, R.font.roboto); } catch (Exception ignored) {}
        try { regularTitleTypeface = ResourcesCompat.getFont(this, R.font.roboto); } catch (Exception ignored) {}
        if (brandTypeface == null) brandTypeface = Typeface.DEFAULT_BOLD;
        if (regularTitleTypeface == null) regularTitleTypeface = Typeface.DEFAULT;

        ViewCompat.setOnApplyWindowInsetsListener(mainRoot, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            lastSysInsets = sys;
            v.setPadding(sys.left, 0, sys.right, 0);
            if (headerContainer != null) headerContainer.setPadding(0, sys.top, 0, 0);
            if (pickerHeader != null) {
                pickerHeader.setPadding(UiHelper.dp(this, 10), sys.top + UiHelper.dp(this, 6), UiHelper.dp(this, 10), UiHelper.dp(this, 6));
            }
            if (pickerSafeSpacer != null && pickerSafeSpacer.getLayoutParams() != null) {
                ViewGroup.LayoutParams psp = pickerSafeSpacer.getLayoutParams();
                int targetH = Math.max(UiHelper.dp(this, 16), sys.bottom);
                if (psp.height != targetH) {
                    psp.height = targetH;
                    pickerSafeSpacer.setLayoutParams(psp);
                }
            }
            if (bottomBar != null) bottomBar.setPadding(0, UiHelper.dp(this, 8), 0, sys.bottom + UiHelper.dp(this, 8));
            applyChromeInsetsAndPalette();
            return insets;
        });

        recyclerView.setHasFixedSize(true);
        recyclerView.setItemViewCacheSize(24);
        recyclerView.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        if (recyclerView.getItemAnimator() instanceof androidx.recyclerview.widget.SimpleItemAnimator) {
            ((androidx.recyclerview.widget.SimpleItemAnimator) recyclerView.getItemAnimator()).setSupportsChangeAnimations(false);
        }
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (!rv.canScrollVertically(-1) || dy < -6) {
                    setResumeFabScrollHidden(false);
                } else if (dy > 6) {
                    setResumeFabScrollHidden(true);
                }
            }
        });
        if (appBarLayout != null) {
            appBarLayout.addOnOffsetChangedListener((ab, offset) -> currentHeaderExpanded = (offset == 0));
        }
        setupSmoothChipBarAndPullRefresh();
        styleSearchView();

        btnBackMain.setOnClickListener(v -> {
            if (openFolder != null && openFolder.name != null) {
                String folderKey = "F:" + openFolder.name;
                scrollStates.remove(folderKey);
                headerExpandedStates.remove(folderKey);
            } else {
                saveCurrentScrollState();
            }
            selectedFolderNames.clear();
            selectedPaths.clear();
            if (searchView.getVisibility() == View.VISIBLE || searchHasText) closeSearch();
            openFolder = null;
            category = 0;
            renderLocal();
        });
        btnFilter.setOnClickListener(v -> showFilterSheet());
        btnViewToggle.setOnClickListener(v -> {
            prefs.setGridView(!prefs.isGridView());
            renderLocal();
        });
        findViewById(R.id.btnSort).setOnClickListener(v -> showSortSheet());
        findViewById(R.id.btnSearch).setOnClickListener(v -> toggleSearch());
        findViewById(R.id.btnTopMore).setOnClickListener(this::showTopMoreMenu);
        tvAllFoldersDrop.setOnClickListener(v -> {
            PopupMenu pm = UiHelper.popupMenu(this, v);
            pm.getMenu().add(0, 0, 0, "All folders");
            pm.getMenu().add(0, 1, 1, "All videos");
            pm.getMenu().add(0, 7, 2, "Continue watching");
            pm.getMenu().add(0, 5, 3, "Recently added");
            pm.getMenu().add(0, 8, 4, "Unplayed");
            pm.getMenu().add(0, 9, 5, "Short clips");
            pm.getMenu().add(0, 10, 6, "Long clips");
            pm.setOnMenuItemClickListener(mi -> {
                selectedFolderNames.clear();
                selectedPaths.clear();
                category = mi.getItemId();
                openFolder = null;
                renderLocal();
                return true;
            });
            pm.show();
        });

        chipContinue.setOnClickListener(v -> toggleChipCategory(7));
        chipRecentlyAdded.setOnClickListener(v -> toggleChipCategory(5));
        chipUnplayed.setOnClickListener(v -> toggleChipCategory(8));
        chipRecent.setOnClickListener(v -> toggleChipCategory(2));
        findViewById(R.id.chipPrivate).setOnClickListener(v -> startActivity(new Intent(this, VaultActivity.class)));
        chipFavs.setOnClickListener(v -> toggleChipCategory(3));
        chipPlaylist.setOnClickListener(v -> openPlaylistPicker());
        findViewById(R.id.btnTabVault).setOnClickListener(v -> startActivity(new Intent(this, VaultActivity.class)));
        findViewById(R.id.btnTabSettings).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override public boolean onQueryTextSubmit(String q) { filterList(q); return true; }
            @Override public boolean onQueryTextChange(String q) {
                if (q != null && !q.isEmpty()) { searchHasText = true; filterList(q); }
                else { filterList(""); if (searchHasText) closeSearch(); }
                return true;
            }
        });
        searchView.setOnCloseListener(() -> { closeSearch(); return true; });
        setupMultiSelect();
        fabResumePill.setOnClickListener(v -> resumeLast());
        final int fabTouchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        fabResumePill.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY, lastRawY;
            boolean draggingList;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        lastRawY = downRawY;
                        draggingList = false;
                        v.setPressed(true);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float curY = e.getRawY();
                        if (!draggingList && Math.abs(curY - downRawY) > fabTouchSlop) {
                            draggingList = true;
                            v.setPressed(false);
                        }
                        if (draggingList && recyclerView != null) {
                            int dy = Math.round(lastRawY - curY);
                            if (dy != 0) recyclerView.scrollBy(0, dy);
                        }
                        lastRawY = curY;
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.setPressed(false);
                        if (!draggingList) {
                            float dx = Math.abs(e.getRawX() - downRawX);
                            float dy = Math.abs(e.getRawY() - downRawY);
                            if (dx <= fabTouchSlop && dy <= fabTouchSlop) {
                                v.performClick();
                            }
                        }
                        draggingList = false;
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        draggingList = false;
                        return true;
                }
                return false;
            }
        });
        findViewById(R.id.navVideoTab).setOnClickListener(v -> {
            if (navMode != 0) {
                navMode = 0;
                renderLocal();
            } else if (category > 0 || openFolder != null || searchView.getVisibility() == View.VISIBLE || searchHasText) {
                selectedFolderNames.clear();
                selectedPaths.clear();
                closeSearch();
                openFolder = null;
                category = 0;
                renderLocal();
            }
        });
        findViewById(R.id.navSettingsTab).setOnClickListener(v -> {
            if (navMode != 1) {
                selectedFolderNames.clear();
                selectedPaths.clear();
                closeSearch();
                showSettingsTab();
            }
        });

        if (savedInstanceState != null) {
            category = savedInstanceState.getInt("saved_category", 0);
            navMode = savedInstanceState.getInt("saved_nav_mode", 0);
            activePlaylist = savedInstanceState.getString("saved_active_playlist", null);
            pendingRestoreFolderName = savedInstanceState.getString("saved_open_folder", null);
            Bundle scrollBundle = savedInstanceState.getBundle("saved_scroll_states");
            if (scrollBundle != null) {
                for (String k : scrollBundle.keySet()) {
                    Parcelable st = scrollBundle.getParcelable(k);
                    if (st != null) scrollStates.put(k, st);
                }
            }
            Bundle hdrBundle = savedInstanceState.getBundle("saved_header_states");
            if (hdrBundle != null) {
                for (String k : hdrBundle.keySet()) {
                    headerExpandedStates.put(k, hdrBundle.getBoolean(k, true));
                }
            }
        }

        if (prefs.isAppLockEnabled() && !appSessionUnlocked && savedInstanceState == null) {
            promptAppLockGate();
        }

        updateLayoutManager();
        if (!libraryLoaded) {
            MediaLibraryScanner.ScanResult cached = MediaLibraryScanner.loadCacheFromDisk(this);
            if (cached != null) {
                synchronized (cachedFolders) {
                    cachedVideos.clear();
                    cachedVideos.addAll(cached.allMedia);
                    cachedFolders.clear();
                    cachedFolders.addAll(cached.folders);
                    libraryLoaded = !cached.allMedia.isEmpty();
                }
            }
        }
        if (libraryLoaded) {
            synchronized (cachedFolders) { allFolders.addAll(cachedFolders); allVideos.addAll(cachedVideos); }
            lastLibrarySignature = computeLibrarySignature(allVideos);
            restorePendingFolderIfReady();
            if (navMode == 1) showSettingsTab();
            else renderLocal();
            if (hasPerm()) loadVideos(true);
        } else checkPerms();

        mediaObserver = new ContentObserver(mainHandler) {
            @Override public void onChange(boolean selfChange) { scheduleMediaObserverRefresh(); }
            @Override public void onChange(boolean selfChange, Uri uri) { scheduleMediaObserverRefresh(); }
        };
        try {
            getContentResolver().registerContentObserver(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, mediaObserver);
        } catch (Exception ignored) {}
    }

    private void scheduleMediaObserverRefresh() {
        if (isFinishing() || isDestroyed() || !hasPerm()) return;
        mainHandler.removeCallbacks(debouncedMediaRefresh);
        mainHandler.postDelayed(debouncedMediaRefresh, 450L);
    }

    private void toggleChipCategory(int targetCat) {
        selectedFolderNames.clear();
        selectedPaths.clear();
        closeSearch();
        openFolder = null;
        category = (category == targetCat) ? 0 : targetCat;
        renderLocal();
    }

    private void promptAppLockGate() {
        try {
            if (BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) {
                appSessionUnlocked = true;
                return;
            }
            mainRoot.setAlpha(0.08f);
            new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                    appSessionUnlocked = true;
                    mainRoot.animate().alpha(1f).setDuration(180).start();
                }
                @Override public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON || errorCode == BiometricPrompt.ERROR_USER_CANCELED) {
                        finish();
                    } else {
                        mainRoot.setAlpha(1f);
                    }
                }
            }).authenticate(new BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Unlock Arch Player")
                    .setSubtitle("Verify to access your media library")
                    .setNegativeButtonText("Exit")
                    .build());
        } catch (Exception ignored) {
            appSessionUnlocked = true;
            mainRoot.setAlpha(1f);
        }
    }

    private String resolveSafDisplayName(Uri treeUri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            if (docId != null) {
                int colon = docId.indexOf(':');
                String sub = colon >= 0 ? docId.substring(colon + 1) : docId;
                int slash = sub.lastIndexOf('/');
                String name = slash >= 0 ? sub.substring(slash + 1) : sub;
                if (!name.trim().isEmpty()) return name.trim();
            }
        } catch (Exception ignored) {}
        String seg = treeUri.getLastPathSegment();
        return seg != null && !seg.isEmpty() ? seg : "SAF Folder";
    }

    private void setupSmoothChipBarAndPullRefresh() {
        if (chipBar != null) {
            chipBar.setOnTouchListener(new View.OnTouchListener() {
                float downX, downY;
                @Override public boolean onTouch(View v, MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_DOWN) {
                        downX = e.getX();
                        downY = e.getY();
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (a == MotionEvent.ACTION_MOVE) {
                        float dx = Math.abs(e.getX() - downX);
                        float dy = Math.abs(e.getY() - downY);
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(dx >= dy || dy < 18f);
                    } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    return false;
                }
            });
        }
        final int touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float maxPullPx = UiHelper.dp(this, 108);
        final float triggerPx = UiHelper.dp(this, 62);
        recyclerView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            boolean hasDown = false;
            @Override public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (scanRunning || navMode != 0) {
                    hasDown = false;
                    pullingDown = false;
                    pullTriggered = false;
                    return false;
                }
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    pullStartX = e.getX();
                    pullStartY = e.getY();
                    hasDown = true;
                    pullingDown = false;
                    pullTriggered = false;
                    return false;
                }
                if (action == MotionEvent.ACTION_MOVE && hasDown && !pullingDown) {
                    float dy = e.getY() - pullStartY;
                    float dx = Math.abs(e.getX() - pullStartX);
                    if (currentHeaderExpanded && !rv.canScrollVertically(-1)
                            && dy > touchSlop * 1.5f && dy > dx * 1.35f) {
                        pullingDown = true;
                        pullStartY = e.getY();
                        if (pullRefreshHeader != null) {
                            pullRefreshHeader.setVisibility(View.VISIBLE);
                            pullRefreshSpinner.setVisibility(View.GONE);
                        }
                        return true;
                    }
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    hasDown = false;
                }
                return false;
            }

            @Override public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_MOVE && pullingDown) {
                    float pulled = Math.max(0f, Math.min(maxPullPx, (e.getY() - pullStartY) * 0.45f));
                    rv.setTranslationY(pulled);
                    pullTriggered = pulled >= triggerPx;
                    if (pullRefreshHeader != null) {
                        pullRefreshHeader.setAlpha(Math.min(1f, pulled / Math.max(1f, triggerPx)));
                        tvPullRefresh.setText(pullTriggered ? "Release to refresh" : "Pull to refresh");
                    }
                } else if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && pullingDown) {
                    hasDown = false;
                    pullingDown = false;
                    if (action == MotionEvent.ACTION_UP && pullTriggered) {
                        pullTriggered = false;
                        if (pullRefreshHeader != null) {
                            pullRefreshHeader.setVisibility(View.VISIBLE);
                            pullRefreshHeader.setAlpha(1f);
                            pullRefreshSpinner.setVisibility(View.VISIBLE);
                            tvPullRefresh.setText("Refreshing library...");
                        }
                        rv.animate().translationY(UiHelper.dp(MainActivity.this, 52)).setDuration(140).start();
                        loadVideos(false);
                    } else {
                        pullTriggered = false;
                        resetPullRefreshVisuals();
                    }
                }
            }

            @Override public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {
                if (disallowIntercept) {
                    hasDown = false;
                    if (pullingDown) {
                        pullingDown = false;
                        pullTriggered = false;
                        resetPullRefreshVisuals();
                    }
                }
            }
        });
    }

    private void resetPullRefreshVisuals() {
        if (recyclerView != null && recyclerView.getTranslationY() != 0f) {
            recyclerView.animate().translationY(0f).setDuration(170).start();
        }
        if (pullRefreshSpinner != null) pullRefreshSpinner.setVisibility(View.GONE);
        if (pullRefreshHeader != null) pullRefreshHeader.setVisibility(View.GONE);
    }

    private void loadSortForCurrentScope() {
        String key = PrefsManager.sortScopeKey(openFolder, category);
        sortMode = prefs.getSortMode(key);
        sortAsc = prefs.isSortAsc(key);
    }

    private void styleSearchView() {
        EditText et = searchView.findViewById(androidx.appcompat.R.id.search_src_text);
        if (et != null) {
            et.setTextColor(0xFFF2F3F5);
            et.setHintTextColor(0xFF858992);
            et.setTextSize(14f);
        }
        ImageView closeBtn = searchView.findViewById(androidx.appcompat.R.id.search_close_btn);
        if (closeBtn != null) closeBtn.setColorFilter(0xFFA1A4AC);
        ImageView magIcon = searchView.findViewById(androidx.appcompat.R.id.search_mag_icon);
        if (magIcon != null) magIcon.setColorFilter(0xFFA1A4AC);
    }

    private void toggleSearch() {
        if (searchView.getVisibility() == View.VISIBLE) {
            closeSearch();
        } else {
            if (appBarLayout != null) appBarLayout.setExpanded(true, true);
            searchHasText = false;
            searchView.setVisibility(View.VISIBLE);
            searchView.setIconified(false);
            searchView.requestFocus();
        }
    }

    private int lastStyledNavMode = -1;
    private boolean lastStyledFilterActive = false;

    private void applyCustomAccent() {
        int accent = prefs.getAccentColor();
        int accentSoft = prefs.getAccentSoftColor();
        boolean filterActive = filterSpec.isActive();
        if (lastStyledNavMode == -1) {
            GradientDrawable fabBg = new GradientDrawable();
            fabBg.setColor(accent);
            fabBg.setCornerRadius(UiHelper.dp(this, 28));
            fabResumePill.setBackground(fabBg);
            scanProgressBar.setIndeterminateTintList(ColorStateList.valueOf(accent));
            ImageView tabVaultIcon = findViewById(R.id.ivTabVaultIcon);
            ImageView tabSettingsIcon = findViewById(R.id.ivTabSettingsIcon);
            if (tabVaultIcon != null) tabVaultIcon.setImageTintList(ColorStateList.valueOf(accent));
            if (tabSettingsIcon != null) tabSettingsIcon.setImageTintList(ColorStateList.valueOf(0xFF38C6B4));
        }
        if (btnFilter != null && (lastStyledNavMode == -1 || lastStyledFilterActive != filterActive)) {
            btnFilter.setImageTintList(ColorStateList.valueOf(filterActive ? accent : 0xFF7E8596));
            lastStyledFilterActive = filterActive;
        }
        if (lastStyledNavMode == navMode) return;
        lastStyledNavMode = navMode;

        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(accentSoft);
        pillBg.setStroke(UiHelper.dp(this, 1), 0x66FF5436);
        pillBg.setCornerRadius(UiHelper.dp(this, 18));
        if (navMode == 0) {
            ivNavVideo.setBackground(pillBg);
            ivNavVideo.setImageResource(R.drawable.ic_nav_media_active);
            ivNavVideo.setImageTintList(null);
            ivNavSettings.setBackground(null);
            ivNavSettings.setImageTintList(ColorStateList.valueOf(0xFF7E8596));
        } else {
            ivNavSettings.setBackground(pillBg);
            ivNavSettings.setImageTintList(ColorStateList.valueOf(accent));
            ivNavVideo.setBackground(null);
            ivNavVideo.setImageResource(R.drawable.ic_nav_media_inactive);
            ivNavVideo.setImageTintList(null);
        }
    }

    private void applyChromeInsetsAndPalette() {
        boolean inFolderMode = (navMode == 0 && openFolder != null);
        boolean selActive = (navMode == 0 && isSelectionActive());
        int bgColor = 0xFF090A0D;
        int navBarColor = selActive ? 0xFF13151B : 0xFF090A0D;
        getWindow().setStatusBarColor(bgColor);
        getWindow().setNavigationBarColor(navBarColor);
        if (mainRoot != null) mainRoot.setBackgroundColor(bgColor);
        if (headerContainer != null) headerContainer.setBackgroundColor(bgColor);
        if (topBar != null) topBar.setBackgroundColor(bgColor);
        if (selectionHeaderBar != null) selectionHeaderBar.setBackgroundColor(bgColor);
        if (collapsibleHeader != null) collapsibleHeader.setBackgroundColor(bgColor);
        if (chipBar != null) chipBar.setBackgroundColor(bgColor);
        if (subFilterBar != null) subFilterBar.setBackgroundColor(bgColor);

        if (bottomBar != null) bottomBar.setVisibility(inFolderMode ? View.GONE : View.VISIBLE);
        if (bottomDivider != null) bottomDivider.setVisibility(View.GONE);
        if (selectionActionBar != null) selectionActionBar.setVisibility(selActive ? View.VISIBLE : View.GONE);
        if (footerNavSpacer != null) {
            boolean needFolderSpacer = inFolderMode && selActive;
            footerNavSpacer.setVisibility(needFolderSpacer ? View.VISIBLE : View.GONE);
            ViewGroup.LayoutParams sp = footerNavSpacer.getLayoutParams();
            if (sp != null) {
                int targetH = needFolderSpacer ? Math.max(UiHelper.dp(this, 8), lastSysInsets.bottom) : 0;
                if (sp.height != targetH) {
                    sp.height = targetH;
                    footerNavSpacer.setLayoutParams(sp);
                }
            }
        }

        if (recyclerView != null) {
            int bottomPad = inFolderMode
                    ? lastSysInsets.bottom + UiHelper.dp(this, selActive ? 104 : 88)
                    : UiHelper.dp(this, selActive ? 118 : 112);
            recyclerView.setPadding(0, UiHelper.dp(this, 4), 0, bottomPad);
        }
        if (fabResumePill != null && fabResumePill.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) fabResumePill.getLayoutParams();
            int targetBottom = lastSysInsets.bottom + UiHelper.dp(this, inFolderMode ? 24 : 92);
            int targetEnd = UiHelper.dp(this, 18);
            if (mlp.bottomMargin != targetBottom || mlp.getMarginEnd() != targetEnd) {
                mlp.bottomMargin = targetBottom;
                mlp.setMarginEnd(targetEnd);
                fabResumePill.setLayoutParams(mlp);
            }
        }
    }

    private void showTopMoreMenu(View v) {
        int cardW = UiHelper.dp(this, 192);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_popup_dark);
        card.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 6), UiHelper.dp(this, 4), UiHelper.dp(this, 6));
        card.setElevation(UiHelper.dp(this, 8));

        PopupWindow popup = new PopupWindow(card, cardW, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(UiHelper.dp(this, 8));

        if (navMode == 0 && (openFolder != null || category > 1)) {
            addCompactPopupMenuRow(card, popup, R.drawable.ic_search, "Search", this::toggleSearch);
        }
        if (navMode == 0) {
            addCompactPopupMenuRow(card, popup, R.drawable.ic_check_circle, "Select items", () -> {
                if (isShowingFolderList()) {
                    if (!filteredFolders.isEmpty() && filteredFolders.get(0).name != null) {
                        selectedFolderNames.add(filteredFolders.get(0).name);
                        updateBatchBar();
                    }
                } else if (!filteredVideos.isEmpty()) {
                    selectedPaths.add(filteredVideos.get(0).path);
                    updateBatchBar();
                }
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_folder_add, "Add folder", () -> safFolderPickerLauncher.launch(null));
        }
        addCompactPopupMenuRow(card, popup, R.drawable.ic_settings, "Settings", () -> startActivity(new Intent(this, SettingsActivity.class)));

        int xOff = v.getWidth() - cardW;
        popup.showAsDropDown(v, xOff, UiHelper.dp(this, 4));
    }

    private void addCompactPopupMenuRow(LinearLayout parent, PopupWindow popup, int iconRes, String title, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiHelper.dp(this, 40));
        row.setPadding(UiHelper.dp(this, 12), UiHelper.dp(this, 6), UiHelper.dp(this, 12), UiHelper.dp(this, 6));
        TypedValue outValue = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)) {
            row.setBackgroundResource(outValue.resourceId);
        }

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(0xFFD9DBE0));
        iv.setContentDescription(null);
        row.addView(iv, new LinearLayout.LayoutParams(UiHelper.dp(this, 18), UiHelper.dp(this, 18)));

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(0xFFF2F3F5);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.setMarginStart(UiHelper.dp(this, 10));
        row.addView(tv, tp);

        row.setOnClickListener(clicked -> {
            popup.dismiss();
            if (action != null) action.run();
        });
        parent.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void openPlaylistPicker() {
        ArrayList<String> names = prefs.getPlaylistNames();
        AlertDialog.Builder b = UiHelper.dialogBuilder(this);
        b.setTitle("Playlists");
        if (names.isEmpty()) {
            b.setMessage("No playlists yet. Create one or add items from any file's menu.");
        } else {
            b.setItems(names.toArray(new String[0]), (d, w) -> {
                activePlaylist = names.get(w);
                category = 4;
                openFolder = null;
                renderLocal();
            });
            b.setNeutralButton("Manage", (d, w) -> managePlaylistsDialog(names));
        }
        b.setPositiveButton("New Playlist", (d, w) -> {
            EditText et = UiHelper.styledInput(this, "Playlist name", null);
            UiHelper.showDialog(UiHelper.dialogBuilder(this)
                    .setTitle("Create Playlist")
                    .setView(UiHelper.wrapDialogInput(this, et))
                    .setPositiveButton("Create", (d2, w2) -> {
                        String n = et.getText().toString().trim();
                        if (!n.isEmpty()) {
                            prefs.addToPlaylist(n, new ArrayList<>());
                            activePlaylist = n;
                            category = 4;
                            openFolder = null;
                            renderLocal();
                        }
                    })
                    .setNegativeButton("Cancel", null));
        });
        b.setNegativeButton("Close", null);
        UiHelper.showDialog(b);
    }

    private void managePlaylistsDialog(ArrayList<String> names) {
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Delete Playlist")
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    String victim = names.get(w);
                    prefs.deletePlaylist(victim);
                    if (victim.equals(activePlaylist)) { activePlaylist = null; category = 0; }
                    renderLocal();
                    Toast.makeText(this, "Deleted " + victim, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null));
    }

    private void closeSearch() {
        boolean wasActive = searchHasText || searchView.getVisibility() == View.VISIBLE;
        searchHasText = false;
        currentSearchQuery = "";
        searchView.setQuery("", false);
        searchView.clearFocus();
        searchView.setVisibility(View.GONE);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchView.getWindowToken(), 0);
        if (wasActive) filterList("");
    }

    @Override protected void onPause() {
        super.onPause();
        saveCurrentScrollState();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        saveCurrentScrollState();
        outState.putInt("saved_category", category);
        outState.putInt("saved_nav_mode", navMode);
        outState.putString("saved_active_playlist", activePlaylist);
        outState.putString("saved_open_folder", openFolder != null ? openFolder.name : pendingRestoreFolderName);
        Bundle scrollBundle = new Bundle();
        for (MapEntryHelperEntry entryKey : wrapScrollEntries()) {
            scrollBundle.putParcelable(entryKey.key, entryKey.state);
        }
        outState.putBundle("saved_scroll_states", scrollBundle);
        Bundle hdrBundle = new Bundle();
        for (String k : headerExpandedStates.keySet()) {
            Boolean v = headerExpandedStates.get(k);
            if (v != null) hdrBundle.putBoolean(k, v);
        }
        outState.putBundle("saved_header_states", hdrBundle);
    }

    private static final class MapEntryHelperEntry {
        final String key;
        final Parcelable state;
        MapEntryHelperEntry(String key, Parcelable state) { this.key = key; this.state = state; }
    }

    private ArrayList<MapEntryHelperEntry> wrapScrollEntries() {
        ArrayList<MapEntryHelperEntry> list = new ArrayList<>();
        for (String k : scrollStates.keySet()) {
            Parcelable st = scrollStates.get(k);
            if (st != null) list.add(new MapEntryHelperEntry(k, st));
        }
        return list;
    }

    private void restorePendingFolderIfReady() {
        if (pendingRestoreFolderName == null) return;
        for (FolderItem f : allFolders) {
            if (pendingRestoreFolderName.equals(f.name)) {
                openFolder = f;
                pendingRestoreFolderName = null;
                break;
            }
        }
    }

    private String currentDestKey() {
        return openFolder != null ? "F:" + openFolder.name : "C:" + category + ":" + activePlaylist;
    }

    private void saveCurrentScrollState() {
        if (navMode != 0 || lastRenderKey == null || recyclerView == null) return;
        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (lm != null) {
            Parcelable state = lm.onSaveInstanceState();
            if (state != null) scrollStates.put(lastRenderKey, state);
            headerExpandedStates.put(lastRenderKey, currentHeaderExpanded);
        }
    }

    private void restoreScrollStateForKey(String destKey, Parcelable fallbackState) {
        final Parcelable target = scrollStates.containsKey(destKey) ? scrollStates.get(destKey) : fallbackState;
        final Boolean wantExpanded = headerExpandedStates.get(destKey);
        if (appBarLayout != null) {
            appBarLayout.setExpanded(wantExpanded == null || wantExpanded, false);
        }
        if (recyclerView == null) return;
        RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (target == null) {
            if (lm instanceof LinearLayoutManager) {
                ((LinearLayoutManager) lm).scrollToPositionWithOffset(0, 0);
            } else {
                recyclerView.scrollToPosition(0);
            }
            recyclerView.post(() -> {
                if (isFinishing() || isDestroyed() || !destKey.equals(lastRenderKey)) return;
                RecyclerView.LayoutManager postLm = recyclerView.getLayoutManager();
                if (postLm instanceof LinearLayoutManager) {
                    ((LinearLayoutManager) postLm).scrollToPositionWithOffset(0, 0);
                } else {
                    recyclerView.scrollToPosition(0);
                }
                if (appBarLayout != null) {
                    appBarLayout.setExpanded(wantExpanded == null || wantExpanded, false);
                }
            });
            return;
        }
        if (lm != null) {
            lm.onRestoreInstanceState(target);
            recyclerView.post(() -> {
                if (isFinishing() || isDestroyed() || !destKey.equals(lastRenderKey)) return;
                RecyclerView.LayoutManager postLm = recyclerView.getLayoutManager();
                if (postLm != null) postLm.onRestoreInstanceState(target);
                if (appBarLayout != null && wantExpanded != null) {
                    appBarLayout.setExpanded(wantExpanded, false);
                }
            });
        }
    }

    @Override protected void onResume() {
        super.onResume();
        applyCustomAccent();
        if (navMode == 0) {
            updateResumeFabVisibility();
        }
        if (hasPerm() && !libraryLoaded) {
            if (navMode == 0) updateLayoutManager();
            loadVideos(prefs.isInitialScanDone());
        } else {
            if (hasPerm()) {
                mainHandler.post(() -> {
                    if (!isFinishing() && !isDestroyed() && hasPerm()) loadVideos(true);
                });
            }
            if (navMode == 0) {
            String destKey = currentDestKey();
            boolean layoutChanged = updateLayoutManager();
            RecyclerView.Adapter<?> curAdapter = recyclerView.getAdapter();
            boolean wantFolders = isShowingFolderList();
            if (!layoutChanged && wantFolders && curAdapter instanceof FolderAdapter) {
                Parcelable rvState = recyclerView.getLayoutManager() != null
                        ? recyclerView.getLayoutManager().onSaveInstanceState() : null;
                ((FolderAdapter) curAdapter).refreshPrefs();
                curAdapter.notifyDataSetChanged();
                restoreScrollStateForKey(destKey, rvState);
            } else if (!layoutChanged && !wantFolders && curAdapter instanceof VideoAdapter) {
                Parcelable rvState = recyclerView.getLayoutManager() != null
                        ? recyclerView.getLayoutManager().onSaveInstanceState() : null;
                VideoAdapter va = (VideoAdapter) curAdapter;
                va.refreshPrefs();
                VideoItem resumeTarget = prefs.resolveResumeTarget(openFolder, allVideos);
                va.setActiveResumePath(resumeTarget != null ? resumeTarget.path : null);
                curAdapter.notifyDataSetChanged();
                restoreScrollStateForKey(destKey, rvState);
                ensureLastPlayedVisible();
            } else {
                Parcelable rvState = recyclerView.getLayoutManager() != null
                        ? recyclerView.getLayoutManager().onSaveInstanceState() : null;
                if (wantFolders) attachFolderAdapter();
                else attachVideoAdapter();
                restoreScrollStateForKey(destKey, rvState);
                if (!wantFolders) ensureLastPlayedVisible();
            }
        }
        }
    }

    private void ensureLastPlayedVisible() {
        String lp = PlaylistHolder.lastPlayedPath;
        PlaylistHolder.lastPlayedPath = null;
        if (lp == null || filteredVideos.isEmpty()) return;
        int idx = -1;
        for (int i = 0; i < filteredVideos.size(); i++) {
            if (lp.equals(filteredVideos.get(i).path)) { idx = i; break; }
        }
        if (idx < 0) return;
        final int targetIdx = idx;
        recyclerView.post(() -> {
            if (isFinishing() || isDestroyed() || (openFolder == null && category == 0)) return;
            RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
            if (lm instanceof LinearLayoutManager) {
                LinearLayoutManager llm = (LinearLayoutManager) lm;
                int first = llm.findFirstVisibleItemPosition();
                int last = llm.findLastVisibleItemPosition();
                if (first != RecyclerView.NO_POSITION && (targetIdx < first || targetIdx > last)) {
                    recyclerView.scrollToPosition(targetIdx);
                }
            }
        });
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacks(debouncedMediaRefresh);
        if (mediaObserver != null) {
            try { getContentResolver().unregisterContentObserver(mediaObserver); } catch (Exception ignored) {}
            mediaObserver = null;
        }
        scanExec.shutdownNow();
    }

    private boolean updateLayoutManager() {
        boolean g = prefs.isGridView();
        int cols = prefs.getGridColumns();
        boolean changed = recyclerView.getLayoutManager() == null
                || lastIsGrid == null
                || lastIsGrid != g
                || (g && lastGridCols != cols);
        if (changed) {
            Parcelable saved = recyclerView.getLayoutManager() != null
                    ? recyclerView.getLayoutManager().onSaveInstanceState() : null;
            LinearLayoutManager nextLm = g ? new GridLayoutManager(this, cols) : new LinearLayoutManager(this);
            nextLm.setInitialPrefetchItemCount(6);
            recyclerView.setLayoutManager(nextLm);
            if (saved != null && recyclerView.getLayoutManager() != null) {
                recyclerView.getLayoutManager().onRestoreInstanceState(saved);
            }
            lastIsGrid = g;
            lastGridCols = cols;
        }
        btnViewToggle.setImageResource(g ? R.drawable.ic_grid : R.drawable.ic_list);
        btnViewToggle.setVisibility(View.VISIBLE);
        return changed;
    }

    private boolean hasPerm() {
        if (Build.VERSION.SDK_INT >= 34) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                    || ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED;
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void checkPerms() {
        if (!hasPerm()) {
            String[] perms = Build.VERSION.SDK_INT >= 34
                    ? new String[]{Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
                    : Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.READ_MEDIA_VIDEO}
                    : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
            ActivityCompat.requestPermissions(this, perms, 101);
        } else {
            loadVideos(prefs.isInitialScanDone());
        }
    }

    @Override public void onRequestPermissionsResult(int rc, @NonNull String[] p, @NonNull int[] r) {
        super.onRequestPermissionsResult(rc, p, r);
        if (hasPerm()) loadVideos(prefs.isInitialScanDone());
    }

    private static long computeLibrarySignature(ArrayList<VideoItem> list) {
        if (list == null) return 0L;
        long h = 1125899906842597L;
        h = h * 31L + list.size();
        for (VideoItem v : list) {
            h = h * 31L + (v.path != null ? v.path.hashCode() : 0);
            h = h * 31L + v.size;
            h = h * 31L + v.dateModified;
            h = h * 31L + (v.hasSrt ? 1L : 0L);
        }
        return h;
    }

    private void syncOpenFolderAndPlaylistAfterScan() {
        if (openFolder != null && openFolder.name != null) {
            FolderItem updated = null;
            for (FolderItem f : allFolders) {
                if (openFolder.name.equals(f.name)) {
                    updated = f;
                    break;
                }
            }
            if (updated != null) {
                openFolder = updated;
                if (PlaylistHolder.currentList != null && !PlaylistHolder.currentList.isEmpty()) {
                    int curIdx = PlaylistHolder.currentIndex;
                    String curPath = (curIdx >= 0 && curIdx < PlaylistHolder.currentList.size())
                            ? PlaylistHolder.currentList.get(curIdx).path : null;
                    String curFolder = (curIdx >= 0 && curIdx < PlaylistHolder.currentList.size())
                            ? PlaylistHolder.currentList.get(curIdx).folderName : null;
                    if (openFolder.name.equals(curFolder)) {
                        ArrayList<VideoItem> sorted = new ArrayList<>(openFolder.videos);
                        String folderKey = PrefsManager.sortScopeKey(openFolder, 0);
                        MediaLibraryScanner.sortVideos(sorted, prefs.getSortMode(folderKey), prefs.isSortAsc(folderKey), prefs);
                        PlaylistHolder.currentList = sorted;
                        if (curPath != null) {
                            int newIdx = findVideoIndexByPath(sorted, curPath);
                            if (newIdx >= 0) PlaylistHolder.currentIndex = newIdx;
                        }
                    }
                }
            } else {
                openFolder = null;
            }
        }
    }

    private void loadVideos(boolean silent) {
        if (isFinishing()) return;
        if (scanRunning) {
            rescanQueued = true;
            return;
        }
        scanRunning = true;
        boolean showFirstScanBar = !silent && !prefs.isInitialScanDone();
        if (showFirstScanBar) {
            scanProgressBar.setVisibility(View.VISIBLE);
            if (allFolders.isEmpty() && allVideos.isEmpty()) {
                tvEmpty.setText("Scanning offline videos...");
                emptyContainer.setVisibility(View.VISIBLE);
            } else {
                emptyContainer.setVisibility(View.GONE);
            }
        } else {
            scanProgressBar.setVisibility(View.GONE);
        }
        scanExec.execute(() -> {
            MediaLibraryScanner.ScanResult res = MediaLibraryScanner.scanDevice(this, prefs);
            long newSig = computeLibrarySignature(res.allMedia);
            boolean changed = (newSig != lastLibrarySignature)
                    || res.allMedia.size() != allVideos.size()
                    || res.folders.size() != allFolders.size();
            mainHandler.post(() -> {
                scanRunning = false;
                boolean runQueued = rescanQueued;
                rescanQueued = false;
                if (isFinishing() || isDestroyed()) return;
                prefs.setInitialScanDone(true);
                scanProgressBar.setVisibility(View.GONE);
                resetPullRefreshVisuals();
                if (!silent || changed || !libraryLoaded) {
                    allVideos.clear(); allVideos.addAll(res.allMedia);
                    allFolders.clear(); allFolders.addAll(res.folders);
                    synchronized (cachedFolders) {
                        cachedVideos.clear(); cachedVideos.addAll(res.allMedia);
                        cachedFolders.clear(); cachedFolders.addAll(res.folders);
                    }
                    lastLibrarySignature = newSig;
                    libraryLoaded = true;
                    restorePendingFolderIfReady();
                    syncOpenFolderAndPlaylistAfterScan();
                    if (navMode == 0) renderLocal();
                } else if (navMode == 0) {
                    emptyContainer.setVisibility(View.GONE);
                }
                if (runQueued && hasPerm()) {
                    mainHandler.post(() -> loadVideos(true));
                }
            });
        });
    }

    private void updateChipStates() {
        int accent = prefs.getAccentColor();
        GradientDrawable activeChipBg = new GradientDrawable();
        activeChipBg.setColor(accent);
        activeChipBg.setCornerRadius(UiHelper.dp(this, 18));

        styleChip(chipRecent, tvChipRecent, category == 2, activeChipBg);
        styleChip(chipFavs, tvChipFavs, category == 3, activeChipBg);
        styleChip(chipPlaylist, tvChipPlaylist, category == 4, activeChipBg);
        styleChip(chipContinue, tvChipContinue, category == 7, activeChipBg);
        styleChip(chipUnplayed, tvChipUnplayed, category == 8, activeChipBg);
        styleChip(chipRecentlyAdded, tvChipRecentlyAdded, category == 5, activeChipBg);
    }

    private void styleChip(LinearLayout chip, TextView tv, boolean active, GradientDrawable template) {
        if (chip == null || tv == null) return;
        if (active && template.getConstantState() != null) {
            chip.setBackground(template.getConstantState().newDrawable());
            tv.setTextColor(0xFFFFFFFF);
            tv.setTypeface(brandTypeface, Typeface.BOLD);
        } else {
            chip.setBackgroundResource(R.drawable.bg_chip_pill);
            tv.setTextColor(0xFFF3F5F8);
            tv.setTypeface(regularTitleTypeface, Typeface.NORMAL);
        }
    }

    private boolean isShowingFolderList() {
        return navMode == 0 && openFolder == null && category == 0
                && !filterSpec.isActive() && currentSearchQuery.trim().isEmpty();
    }

    private void styleTopTitle(boolean isSectionHeader) {
        if (isSectionHeader) {
            tvTopTitle.setTypeface(brandTypeface, Typeface.BOLD);
            tvTopTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
            tvTopTitle.setLetterSpacing(-0.01f);
            tvTopTitle.setTextColor(0xFFFFFFFF);
        } else {
            tvTopTitle.setTypeface(regularTitleTypeface, Typeface.NORMAL);
            tvTopTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
            tvTopTitle.setLetterSpacing(0f);
            tvTopTitle.setTextColor(0xFFECEEF2);
        }
        if (tvTopTitle.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) tvTopTitle.getLayoutParams();
            int targetStart = (btnBackMain != null && btnBackMain.getVisibility() == View.VISIBLE)
                    ? UiHelper.dp(this, 6)
                    : UiHelper.dp(this, 8);
            if (mlp.getMarginStart() != targetStart) {
                mlp.setMarginStart(targetStart);
                tvTopTitle.setLayoutParams(mlp);
            }
        }
    }

    private String headerTitleForCategory() {
        switch (category) {
            case 1: return "All Videos";
            case 2: return "Recent";
            case 3: return "Favorites";
            case 4: return (activePlaylist != null && !activePlaylist.isEmpty()) ? activePlaylist : "Playlists";
            case 5: return "Recently Added";
            case 7: return "Continue Watching";
            case 8: return "Unplayed";
            case 9: return "Short Clips";
            case 10: return "Long Clips";
            default: return "All Folders";
        }
    }

    private String dropdownLabelForCategory() {
        switch (category) {
            case 1: return "All videos  ▾";
            case 7: return "Continue watching  ▾";
            case 5: return "Recently added  ▾";
            case 8: return "Unplayed  ▾";
            case 9: return "Short clips  ▾";
            case 10: return "Long clips  ▾";
            default: return "All folders  ▾";
        }
    }

    private void renderLocal() {
        navMode = 0;
        loadSortForCurrentScope();
        settingsTabPanel.setVisibility(View.GONE);
        homeCoordinator.setVisibility(View.VISIBLE);
        recyclerView.setVisibility(View.VISIBLE);
        applyCustomAccent();
        applyChromeInsetsAndPalette();
        tvNavVideo.setTextColor(0xFFFFFFFF);
        tvNavVideo.setTypeface(Typeface.DEFAULT_BOLD);
        tvNavSettings.setTextColor(0xFF8E949E);
        tvNavSettings.setTypeface(Typeface.DEFAULT);

        String destKey = currentDestKey();
        boolean sameDestination = destKey.equals(lastRenderKey);
        boolean leavingFolderToHome = !sameDestination && lastRenderKey != null && lastRenderKey.startsWith("F:") && openFolder == null;
        if (leavingFolderToHome) {
            scrollStates.remove(lastRenderKey);
            headerExpandedStates.remove(lastRenderKey);
        } else if (!sameDestination && lastRenderKey != null && recyclerView.getLayoutManager() != null) {
            Parcelable leavingState = recyclerView.getLayoutManager().onSaveInstanceState();
            if (leavingState != null) scrollStates.put(lastRenderKey, leavingState);
            headerExpandedStates.put(lastRenderKey, currentHeaderExpanded);
        }
        Parcelable preservedScroll = scrollStates.get(destKey);
        if (preservedScroll == null && sameDestination && recyclerView.getLayoutManager() != null) {
            preservedScroll = recyclerView.getLayoutManager().onSaveInstanceState();
        }
        lastRenderKey = destKey;

        if (!sameDestination && appBarLayout != null) {
            Boolean wantExpanded = headerExpandedStates.get(destKey);
            appBarLayout.setExpanded(wantExpanded == null || wantExpanded, false);
        }

        boolean inFolder = openFolder != null;
        chipBar.setVisibility(inFolder ? View.GONE : View.VISIBLE);
        subFilterBar.setVisibility(View.VISIBLE);
        tvAllFoldersDrop.setVisibility(inFolder ? View.GONE : View.VISIBLE);
        tvAllFoldersDrop.setText(dropdownLabelForCategory());
        if (btnFilter != null) btnFilter.setVisibility(inFolder ? View.GONE : View.VISIBLE);
        if (divFilterView != null) divFilterView.setVisibility(inFolder ? View.GONE : View.VISIBLE);
        updateResumeFabVisibility();
        findViewById(R.id.btnSearch).setVisibility(inFolder ? View.GONE : View.VISIBLE);
        findViewById(R.id.btnTopMore).setVisibility(View.VISIBLE);

        updateChipStates();
        updateLayoutManager();

        if (openFolder != null) {
            for (FolderItem f : allFolders) if (f.name.equals(openFolder.name)) { openFolder = f; break; }
            loadSortForCurrentScope();
            btnBackMain.setVisibility(View.VISIBLE);
            tvTopTitle.setVisibility(View.VISIBLE);
            styleTopTitle(false);
            tvTopTitle.setText(openFolder.name);
            currentVideos.clear(); currentVideos.addAll(openFolder.videos);
            showVideoList();
            updateBatchBar();
            restoreScrollStateForKey(destKey, preservedScroll);
            return;
        }
        btnBackMain.setVisibility(category > 0 ? View.VISIBLE : View.GONE);
        tvTopTitle.setVisibility(View.VISIBLE);
        styleTopTitle(true);
        tvTopTitle.setText(headerTitleForCategory());

        if (category == 0 && !filterSpec.isActive()) {
            if (currentSearchQuery.trim().isEmpty()) {
                sortFolders(allFolders);
                filteredFolders.clear();
                filteredFolders.addAll(allFolders);
                attachFolderAdapter();
            } else {
                currentVideos.clear();
                currentVideos.addAll(allVideos);
                showVideoList();
            }
        } else if (category == 0) {
            currentVideos.clear();
            currentVideos.addAll(allVideos);
            showVideoList();
        } else if (category == 1) {
            currentVideos.clear();
            currentVideos.addAll(allVideos);
            showVideoList();
        } else if (category == 2) {
            tvTopTitle.setText("Recent");
            currentVideos.clear();
            for (String hp : prefs.getHistoryPaths()) for (VideoItem v : allVideos) if (v.path.equals(hp)) { currentVideos.add(v); break; }
            showVideoList();
        } else if (category == 3) {
            tvTopTitle.setText("Favorites");
            currentVideos.clear();
            Set<String> favs = prefs.getFavorites();
            for (VideoItem v : allVideos) if (favs.contains(v.path)) currentVideos.add(v);
            showVideoList();
        } else if (category == 4 && activePlaylist != null) {
            tvTopTitle.setText(activePlaylist);
            currentVideos.clear();
            for (String pp : prefs.getPlaylistPaths(activePlaylist)) for (VideoItem v : allVideos) if (v.path.equals(pp)) { currentVideos.add(v); break; }
            showVideoList();
        } else if (category == 5) {
            tvTopTitle.setText("Recently Added");
            currentVideos.clear();
            for (VideoItem v : allVideos) if (v.isNew()) currentVideos.add(v);
            if (currentVideos.isEmpty()) {
                ArrayList<VideoItem> sortedRecent = new ArrayList<>(allVideos);
                Collections.sort(sortedRecent, (a, b) -> Long.compare(b.dateAdded, a.dateAdded));
                for (int i = 0; i < Math.min(25, sortedRecent.size()); i++) currentVideos.add(sortedRecent.get(i));
            } else {
                Collections.sort(currentVideos, (a, b) -> Long.compare(b.dateAdded, a.dateAdded));
            }
            applyCurrentFilterAndAttach();
        } else if (category == 7) {
            tvTopTitle.setText("Continue Watching");
            currentVideos.clear();
            for (VideoItem v : allVideos) {
                long pos = prefs.getPosition(v.path);
                if (pos > 1500L && v.duration > 0 && pos < v.duration - 1500L) currentVideos.add(v);
            }
            Collections.sort(currentVideos, (a, b) -> Long.compare(prefs.getLastPlayedEpoch(b.path), prefs.getLastPlayedEpoch(a.path)));
            applyCurrentFilterAndAttach();
        } else if (category == 8) {
            tvTopTitle.setText("Unplayed");
            currentVideos.clear();
            Set<String> watched = prefs.getWatchedSnapshot();
            Set<String> completed = prefs.getCompletedSnapshot();
            for (VideoItem v : allVideos) {
                if (!watched.contains(v.path) && !completed.contains(v.path)) currentVideos.add(v);
            }
            showVideoList();
        } else if (category == 9) {
            tvTopTitle.setText("Short Clips");
            long maxMs = prefs.getShortClipMaxSec() * 1000L;
            currentVideos.clear();
            for (VideoItem v : allVideos) if (v.duration > 0 && v.duration <= maxMs) currentVideos.add(v);
            showVideoList();
        } else if (category == 10) {
            tvTopTitle.setText("Long Clips");
            long minMs = prefs.getLongClipMinMin() * 60_000L;
            currentVideos.clear();
            for (VideoItem v : allVideos) if (v.duration >= minMs) currentVideos.add(v);
            showVideoList();
        } else {
            sortFolders(allFolders);
            filteredFolders.clear();
            filteredFolders.addAll(allFolders);
            attachFolderAdapter();
        }
        updateBatchBar();
        restoreScrollStateForKey(destKey, preservedScroll);
    }

    private void applyCurrentFilterAndAttach() {
        filteredVideos.clear();
        filteredVideos.addAll(MediaLibraryScanner.filterVideos(currentVideos, currentSearchQuery, filterSpec));
        attachVideoAdapter();
    }

    private void showSettingsTab() {
        saveCurrentScrollState();
        navMode = 1;
        settingsTabPanel.setVisibility(View.VISIBLE);
        homeCoordinator.setVisibility(View.GONE);
        scanProgressBar.setVisibility(View.GONE);
        searchView.setVisibility(View.GONE);
        if (selectionHeaderBar != null) selectionHeaderBar.setVisibility(View.GONE);
        if (selectionActionBar != null) selectionActionBar.setVisibility(View.GONE);
        if (destinationPickerOverlay != null) destinationPickerOverlay.setVisibility(View.GONE);
        if (topBar != null) topBar.setVisibility(View.VISIBLE);
        emptyContainer.setVisibility(View.GONE);
        fabResumePill.setVisibility(View.GONE);
        btnBackMain.setVisibility(View.GONE);
        tvTopTitle.setVisibility(View.VISIBLE);
        findViewById(R.id.btnSearch).setVisibility(View.GONE);
        findViewById(R.id.btnTopMore).setVisibility(View.GONE);
        styleTopTitle(false);
        tvTopTitle.setText("Settings");
        tvTopTitle.setTextColor(0xFFF1F3F4);
        applyCustomAccent();
        applyChromeInsetsAndPalette();
        tvNavVideo.setTextColor(0xFF8E949E);
        tvNavVideo.setTypeface(Typeface.DEFAULT);
        tvNavSettings.setTextColor(0xFFFFFFFF);
        tvNavSettings.setTypeface(Typeface.DEFAULT_BOLD);
    }

    private void attachFolderAdapter() {
        tvCountSummary.setText(filteredFolders.size() + (filteredFolders.size() == 1 ? " folder" : " folders"));
        tvEmpty.setText("No offline videos found on device");
        emptyContainer.setVisibility(filteredFolders.isEmpty() && !scanRunning ? View.VISIBLE : View.GONE);
        recyclerView.setAdapter(new FolderAdapter(filteredFolders, selectedFolderNames, prefs, prefs.isGridView(), new FolderAdapter.OnFolderClick() {
            @Override public void onClick(FolderItem f) {
                saveCurrentScrollState();
                selectedFolderNames.clear();
                selectedPaths.clear();
                if (searchView.getVisibility() == View.VISIBLE || searchHasText) closeSearch();
                if (f != null && f.name != null) {
                    String folderKey = "F:" + f.name;
                    scrollStates.remove(folderKey);
                    headerExpandedStates.remove(folderKey);
                }
                openFolder = f;
                renderLocal();
            }
            @Override public void onMore(FolderItem f, View anchor) { showFolderSheet(f); }
            @Override public void onToggleSelect(FolderItem f) {
                if (f == null || f.name == null) return;
                if (selectedFolderNames.contains(f.name)) selectedFolderNames.remove(f.name);
                else selectedFolderNames.add(f.name);
                updateBatchBar();
            }
        }));
    }

    private void showVideoList() {
        MediaLibraryScanner.sortVideos(currentVideos, sortMode, sortAsc, prefs);
        applyCurrentFilterAndAttach();
    }

    private void attachVideoAdapter() {
        if (openFolder != null) {
            tvCountSummary.setText("");
        } else {
            String filterBadge = filterSpec.isActive() ? " • Filtered" : "";
            tvCountSummary.setText(filteredVideos.size() + (filteredVideos.size() == 1 ? " video" : " videos") + filterBadge);
        }
        tvEmpty.setText(!currentSearchQuery.trim().isEmpty()
                ? "No videos match your search"
                : (filterSpec.isActive() ? "No videos match current filters" : "No videos here yet"));
        emptyContainer.setVisibility(filteredVideos.isEmpty() && !scanRunning ? View.VISIBLE : View.GONE);
        VideoAdapter adapter = new VideoAdapter(filteredVideos, selectedPaths, prefs, false, prefs.isGridView(), new VideoAdapter.OnVideoAction() {
            @Override public void onPlay(int pos) { playList(filteredVideos, pos, false); }
            @Override public void onMore(VideoItem item, View anchor) { showVideoSheet(item); }
            @Override public void onToggleSelect(VideoItem item) {
                if (selectedPaths.contains(item.path)) selectedPaths.remove(item.path);
                else selectedPaths.add(item.path);
                updateBatchBar();
            }
        });
        VideoItem resumeTarget = prefs.resolveResumeTarget(openFolder, allVideos);
        adapter.setActiveResumePath(resumeTarget != null ? resumeTarget.path : null);
        recyclerView.setAdapter(adapter);
    }

    private void showFilterSheet() {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        int accent = prefs.getAccentColor();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundResource(R.drawable.bg_sheet_dark);
        int p = UiHelper.dp(this, 18);
        root.setPadding(p, UiHelper.dp(this, 12), p, UiHelper.dp(this, 20));

        View handle = new View(this);
        handle.setBackgroundColor(0xFF34373E);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(UiHelper.dp(this, 38), UiHelper.dp(this, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(handle, hlp);

        TextView hdr = new TextView(this);
        hdr.setText("Filter Videos");
        hdr.setTextColor(0xFFF2F3F5);
        hdr.setTextSize(17.5f);
        hdr.setTypeface(Typeface.DEFAULT_BOLD);
        hdr.setPadding(0, UiHelper.dp(this, 12), 0, UiHelper.dp(this, 8));
        root.addView(hdr);

        final int[] tempDur = {filterSpec.durationBucket};
        final int[] tempRes = {filterSpec.resolutionBucket};
        final long[] tempSize = {filterSpec.minSizeBytes};

        MaxHeightScrollView sv = new MaxHeightScrollView(this);
        sv.setMaxHeightFraction(0.55f);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);

        addFilterGroup(col, "Duration",
                new String[]{"Any", "Short (< 1m)", "Medium (1–20m)", "Long (> 20m)"},
                tempDur[0], accent, idx -> tempDur[0] = idx);
        addFilterGroup(col, "Resolution",
                new String[]{"Any", "4K UHD", "1080p+", "720p & Lower"},
                tempRes[0], accent, idx -> tempRes[0] = idx);
        long[] sizeOpts = {0L, 50L * 1024 * 1024, 200L * 1024 * 1024, 1024L * 1024 * 1024};
        int curSizeIdx = 0;
        for (int i = 0; i < sizeOpts.length; i++) if (sizeOpts[i] == tempSize[0]) curSizeIdx = i;
        addFilterGroup(col, "Minimum Size",
                new String[]{"Any Size", "50 MB+", "200 MB+", "1 GB+"},
                curSizeIdx, accent, idx -> tempSize[0] = sizeOpts[idx]);

        root.addView(sv, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, UiHelper.dp(this, 12), 0, 0);

        TextView btnReset = new TextView(this);
        btnReset.setText("Reset");
        btnReset.setTextColor(0xFFF4F7FA);
        btnReset.setTextSize(14f);
        btnReset.setGravity(Gravity.CENTER);
        btnReset.setBackgroundResource(R.drawable.bg_chip_pill);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, UiHelper.dp(this, 44), 1f);
        rlp.setMarginEnd(UiHelper.dp(this, 8));
        btnRow.addView(btnReset, rlp);

        TextView btnApply = new TextView(this);
        btnApply.setText("Apply Filters");
        btnApply.setTextColor(0xFFFFFFFF);
        btnApply.setTextSize(14f);
        btnApply.setTypeface(Typeface.DEFAULT_BOLD);
        btnApply.setGravity(Gravity.CENTER);
        GradientDrawable applyBg = new GradientDrawable();
        applyBg.setColor(accent);
        applyBg.setCornerRadius(UiHelper.dp(this, 22));
        btnApply.setBackground(applyBg);
        btnRow.addView(btnApply, new LinearLayout.LayoutParams(0, UiHelper.dp(this, 44), 2f));
        root.addView(btnRow);

        btnReset.setOnClickListener(v -> {
            filterSpec.reset();
            bs.dismiss();
            renderLocal();
        });
        btnApply.setOnClickListener(v -> {
            filterSpec.mediaType = MediaLibraryScanner.FILTER_TYPE_ALL;
            filterSpec.durationBucket = tempDur[0];
            filterSpec.resolutionBucket = tempRes[0];
            filterSpec.minSizeBytes = tempSize[0];
            bs.dismiss();
            renderLocal();
        });

        bs.setContentView(root);
        UiHelper.setupBottomSheet(bs);
        bs.show();
    }

    private void addFilterGroup(LinearLayout parent, String title, String[] labels, int selectedIdx, int accent, java.util.function.IntConsumer onPick) {
        TextView lbl = new TextView(this);
        lbl.setText(title);
        lbl.setTextColor(0xFFA1A4AC);
        lbl.setTextSize(12f);
        lbl.setTypeface(Typeface.DEFAULT_BOLD);
        lbl.setPadding(0, UiHelper.dp(this, 10), 0, UiHelper.dp(this, 6));
        parent.addView(lbl);

        RadioGroup rg = new RadioGroup(this);
        ColorStateList tint = ColorStateList.valueOf(accent);
        for (int i = 0; i < labels.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(labels[i]);
            rb.setTextColor(0xFFF2F3F5);
            rb.setTextSize(14f);
            rb.setButtonTintList(tint);
            final int idx = i;
            rb.setOnClickListener(v -> onPick.accept(idx));
            rg.addView(rb);
            if (i == selectedIdx) rb.setChecked(true);
        }
        parent.addView(rg);
    }

    private void showFolderSheet(FolderItem f) {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View v = getLayoutInflater().inflate(R.layout.sheet_actions, null);
        bs.setContentView(v);
        UiHelper.setupBottomSheet(bs);
        UiHelper.capScrollHeight(v.findViewById(R.id.actionsScrollView), 0.55f);
        ((TextView) v.findViewById(R.id.tvSheetTitle)).setText(f.name);
        v.findViewById(R.id.btnSheetInfo).setOnClickListener(i -> {
            long sz = folderSumSize(f);
            UiHelper.showDialog(UiHelper.dialogBuilder(this)
                    .setTitle("Folder Info")
                    .setMessage("Folder: " + f.name + "\nItems: " + f.videos.size()
                            + "\nSource: " + (f.isSafFolder ? "Custom SAF Storage" : "Device MediaStore")
                            + "\nTotal Size: " + (sz / (1024 * 1024)) + " MB")
                    .setPositiveButton("OK", null));
        });
        LinearLayout c = v.findViewById(R.id.sheetContainer);
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_play, "Play folder", null, false, () -> playList(f.videos, 0, false));
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_playlist, "Add all to playlist", null, false, () -> promptAddToPlaylist(f.videos));
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_vault, "Move to Private Folder", null, false, () -> {
            if (!vaultManager.hasPin()) { startActivity(new Intent(this, VaultActivity.class)); return; }
            String label = f.name == null ? "this folder" : f.name;
            confirmMoveToVault("Move all " + f.videos.size() + " item(s) in \"" + label + "\" to Private Folder?", () -> {
                AlertDialog waitDlg = showWaitDialog("Locking Folder", "Moving items to Private Folder...");
                new Thread(() -> {
                    for (VideoItem vi : f.videos) vaultManager.encryptIntoVault(vi);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (waitDlg.isShowing()) waitDlg.dismiss();
                        markLibraryDirty();
                        loadVideos(false);
                    });
                }).start();
            });
        });
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_hide, "Hide folder", null, false, () -> {
            prefs.excludeFolder(f.name);
            markLibraryDirty();
            loadVideos(false);
            Toast.makeText(this, "Hidden (restore in Settings)", Toast.LENGTH_SHORT).show();
        });
        if (f.isSafFolder && f.pathOrUri != null) {
            UiHelper.addSheetRow(this, c, bs, R.drawable.ic_delete, "Remove SAF folder from library", null, true, () -> {
                prefs.removeSafFolder(f.pathOrUri);
                markLibraryDirty();
                loadVideos(false);
            });
        }
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_share, "Share", null, false, () -> shareMultiple(f.videos));
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_delete, "Delete files", null, true, () -> UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Delete Folder Media").setMessage("Delete all " + f.videos.size() + " files in " + f.name + "?")
                .setPositiveButton("Delete", (d, w) -> {
                    for (VideoItem vi : f.videos) deleteMediaItem(vi);
                    markLibraryDirty();
                    loadVideos(false);
                })
                .setNegativeButton("Cancel", null)));
        bs.show();
    }

    private void confirmMoveToVault(String message, Runnable onConfirm) {
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Move to Vault")
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Move to Vault", (d, w) -> {
                    if (onConfirm != null) onConfirm.run();
                }));
    }

    private AlertDialog showWaitDialog(String title, String message) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        int p = UiHelper.dp(this, 20);
        box.setPadding(p, p, p, p);
        ProgressBar pb = new ProgressBar(this);
        box.addView(pb, new LinearLayout.LayoutParams(UiHelper.dp(this, 28), UiHelper.dp(this, 28)));
        TextView tv = new TextView(this);
        tv.setText(message);
        tv.setTextColor(0xFFF3F4F6);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tv.setPadding(UiHelper.dp(this, 14), 0, 0, 0);
        box.addView(tv);
        return UiHelper.showDialog(UiHelper.dialogBuilder(this).setTitle(title).setView(box).setCancelable(false));
    }

    private void showVideoSheet(VideoItem item) {
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View v = getLayoutInflater().inflate(R.layout.sheet_actions, null);
        bs.setContentView(v);
        UiHelper.setupBottomSheet(bs);
        UiHelper.capScrollHeight(v.findViewById(R.id.actionsScrollView), 0.65f);
        ((TextView) v.findViewById(R.id.tvSheetTitle)).setText(item.title);
        v.findViewById(R.id.btnSheetInfo).setOnClickListener(i -> {
            AlertDialog waitDlg = showWaitDialog("Media Info", "Reading track metadata...");
            scanExec.execute(() -> {
                MediaProbeHelper.ProbeInfo probe = MediaProbeHelper.probeMedia(this, item.path);
                String text = MediaProbeHelper.buildDiagnosticsText(
                        item, probe, null,
                        MediaProbeHelper.resolveAutoDecoderDecision(prefs.getDecoderMode(), probe, item.duration, prefs.hasActiveVideoFilters()),
                        prefs.getDecoderMode(), prefs.getAudioOutputMode(), prefs.getDefaultSpeed());
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (waitDlg.isShowing()) waitDlg.dismiss();
                    UiHelper.showDialog(UiHelper.dialogBuilder(this)
                            .setTitle("Media Info")
                            .setMessage(text)
                            .setPositiveButton("OK", null));
                });
            });
        });

        LinearLayout c = v.findViewById(R.id.sheetContainer);
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_play, "Play", null, false, () -> playList(filteredVideos, Math.max(0, filteredVideos.indexOf(item)), false));
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_headphone, "Play in background", null, false, () -> playList(filteredVideos, Math.max(0, filteredVideos.indexOf(item)), true));

        boolean isDone = prefs.isCompleted(item.path);
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_check_circle, isDone ? "Mark as Unplayed" : "Mark as Completed", null, false, () -> {
            prefs.setCompleted(item.path, !isDone);
            if (!isDone) prefs.savePosition(item.path, 0L);
            renderLocal();
        });
        if (prefs.getPosition(item.path) > 1000L) {
            UiHelper.addSheetRow(this, c, bs, R.drawable.ic_refresh, "Restart from Beginning", null, false, () -> {
                prefs.savePosition(item.path, 0L);
                int idx = Math.max(0, filteredVideos.indexOf(item));
                playList(filteredVideos, idx, false);
            });
        }

        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_fav, prefs.isFavorite(item.path) ? "Remove Favorite" : "Add to Favorites", null, false, () -> {
            prefs.toggleFavorite(item.path);
            if (recyclerView.getAdapter() != null) recyclerView.getAdapter().notifyDataSetChanged();
            Toast.makeText(this, "Favorites updated", Toast.LENGTH_SHORT).show();
        });
        ArrayList<VideoItem> single = new ArrayList<>(); single.add(item);
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_playlist, "Add to playlist", null, false, () -> promptAddToPlaylist(single));
        if (category == 4 && activePlaylist != null) {
            UiHelper.addSheetRow(this, c, bs, R.drawable.ic_delete, "Remove from playlist", null, true, () -> {
                prefs.removeFromPlaylist(activePlaylist, item.path);
                renderLocal();
            });
        }
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_vault, "Move to Private Folder", null, false, () -> {
            if (!vaultManager.hasPin()) { startActivity(new Intent(this, VaultActivity.class)); return; }
            String name = item.title == null ? "this video" : item.title;
            confirmMoveToVault("Move \"" + name + "\" to Private Folder?", () -> {
                AlertDialog waitDlg = showWaitDialog("Locking Media", "Moving to Private Folder...");
                new Thread(() -> {
                    boolean ok = vaultManager.encryptIntoVault(item);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (waitDlg.isShowing()) waitDlg.dismiss();
                        if (ok) { markLibraryDirty(); loadVideos(false); }
                        else promptAllFiles();
                    });
                }).start();
            });
        });
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_share, "Share", null, false, () -> shareSingleItem(item));
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_rename, "Rename", null, false, () -> {
            EditText et = UiHelper.styledInput(this, "File name", item.title);
            UiHelper.showDialog(UiHelper.dialogBuilder(this).setTitle("Rename").setView(UiHelper.wrapDialogInput(this, et))
                    .setPositiveButton("Save", (d, w) -> {
                        String nextName = et.getText().toString().trim();
                        if (nextName.isEmpty()) return;
                        if (renameMediaItem(item, nextName)) {
                            markLibraryDirty();
                            loadVideos(false);
                        } else {
                            promptAllFiles();
                        }
                    }).setNegativeButton("Cancel", null));
        });
        UiHelper.addSheetRow(this, c, bs, R.drawable.ic_delete, "Delete", null, true, () -> UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Delete").setMessage("Delete " + item.title + "?")
                .setPositiveButton("Delete", (d, w) -> {
                    if (deleteMediaItem(item)) { markLibraryDirty(); loadVideos(false); }
                    else promptAllFiles();
                }).setNegativeButton("Cancel", null)));
        bs.show();
    }

    private Uri resolveShareUri(VideoItem item) {
        if (item == null || item.path == null) return null;
        if (item.path.startsWith("content://")) return Uri.parse(item.path);
        if (item.id != null) {
            try {
                return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Long.parseLong(item.id));
            } catch (Exception ignored) {}
        }
        try {
            return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", new File(item.path));
        } catch (Exception ignored) {}
        return null;
    }

    private void shareSingleItem(VideoItem item) {
        Uri uri = resolveShareUri(item);
        if (uri == null) {
            Toast.makeText(this, "Unable to share this file", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent sh = new Intent(Intent.ACTION_SEND);
        sh.setType("video/*");
        sh.putExtra(Intent.EXTRA_STREAM, uri);
        sh.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(sh, "Share Video"));
    }

    private boolean renameMediaItem(VideoItem item, String newName) {
        return FileManagerHelper.renameVideoOnDisk(this, item, newName, prefs);
    }

    private boolean deleteMediaItem(VideoItem item) {
        return FileManagerHelper.deleteVideoFromDevice(this, item);
    }

    private void promptAddToPlaylist(ArrayList<VideoItem> items) {
        ArrayList<String> existing = prefs.getPlaylistNames();
        if (!existing.isEmpty()) {
            String[] opts = new String[existing.size() + 1];
            for (int i = 0; i < existing.size(); i++) opts[i] = existing.get(i);
            opts[existing.size()] = "+ Create new playlist";
            UiHelper.showDialog(UiHelper.dialogBuilder(this)
                    .setTitle("Add to Playlist")
                    .setItems(opts, (d, w) -> {
                        if (w < existing.size()) {
                            prefs.addToPlaylist(existing.get(w), items);
                            Toast.makeText(this, "Added to " + existing.get(w), Toast.LENGTH_SHORT).show();
                        } else {
                            promptNewPlaylistForItems(items);
                        }
                    }));
        } else {
            promptNewPlaylistForItems(items);
        }
    }

    private void promptNewPlaylistForItems(ArrayList<VideoItem> items) {
        EditText et = UiHelper.styledInput(this, "Playlist name", null);
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("New Playlist")
                .setView(UiHelper.wrapDialogInput(this, et))
                .setPositiveButton("Add", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (!n.isEmpty()) { prefs.addToPlaylist(n, items); Toast.makeText(this, "Added to " + n, Toast.LENGTH_SHORT).show(); }
                })
                .setNegativeButton("Cancel", null));
    }

    private void shareMultiple(ArrayList<VideoItem> list) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (VideoItem vi : list) {
            Uri u = resolveShareUri(vi);
            if (u != null) uris.add(u);
        }
        if (!uris.isEmpty()) {
            Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.setType("*/*");
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share Media"));
        }
    }

    private boolean isSelectionActive() {
        return !selectedFolderNames.isEmpty() || !selectedPaths.isEmpty();
    }

    private void clearSelections() {
        selectedFolderNames.clear();
        selectedPaths.clear();
        updateBatchBar();
    }

    private ArrayList<FolderItem> getSelectedFolders() {
        ArrayList<FolderItem> out = new ArrayList<>();
        for (FolderItem f : filteredFolders) {
            if (f.name != null && selectedFolderNames.contains(f.name)) out.add(f);
        }
        return out;
    }

    private ArrayList<VideoItem> getSelectedTargetVideos() {
        ArrayList<VideoItem> out = new ArrayList<>();
        if (!selectedFolderNames.isEmpty()) {
            HashSet<String> seen = new HashSet<>();
            for (FolderItem f : getSelectedFolders()) {
                for (VideoItem vi : f.videos) {
                    if (vi.path == null || seen.add(vi.path)) out.add(vi);
                }
            }
        } else {
            for (VideoItem vi : filteredVideos) {
                if (selectedPaths.contains(vi.path)) out.add(vi);
            }
        }
        return out;
    }

    private boolean isAllVisibleSelected() {
        if (!selectedFolderNames.isEmpty() || isShowingFolderList()) {
            return !filteredFolders.isEmpty() && selectedFolderNames.size() >= filteredFolders.size();
        }
        return !filteredVideos.isEmpty() && selectedPaths.size() >= filteredVideos.size();
    }

    private void updateBatchBar() {
        int count = selectedFolderNames.size() + selectedPaths.size();
        boolean active = count > 0;
        if (selectionHeaderBar != null) selectionHeaderBar.setVisibility(active && navMode == 0 ? View.VISIBLE : View.GONE);
        if (topBar != null) topBar.setVisibility(active && navMode == 0 ? View.GONE : View.VISIBLE);
        if (tvSelectedCount != null) tvSelectedCount.setText(count + " selected");
        if (btnActionSelectAll != null) {
            btnActionSelectAll.setImageTintList(ColorStateList.valueOf(isAllVisibleSelected() ? prefs.getAccentColor() : 0xFFDCE1E8));
        }
        applyChromeInsetsAndPalette();
        if (active && fabResumePill != null) {
            fabResumePill.setVisibility(View.GONE);
        } else if (navMode == 0) {
            updateResumeFabVisibility();
        }
        if (recyclerView != null && recyclerView.getAdapter() != null) {
            recyclerView.getAdapter().notifyDataSetChanged();
        }
    }

    private void toggleSelectAllVisible() {
        boolean folderScope = !selectedFolderNames.isEmpty() || isShowingFolderList();
        if (folderScope) {
            if (filteredFolders.isEmpty()) return;
            if (selectedFolderNames.size() >= filteredFolders.size()) {
                clearSelections();
                Toast.makeText(this, "Deselected all", Toast.LENGTH_SHORT).show();
            } else {
                selectedPaths.clear();
                for (FolderItem f : filteredFolders) {
                    if (f != null && f.name != null) selectedFolderNames.add(f.name);
                }
                updateBatchBar();
                Toast.makeText(this, "All " + selectedFolderNames.size() + " folders selected", Toast.LENGTH_SHORT).show();
            }
        } else {
            if (filteredVideos.isEmpty()) return;
            if (selectedPaths.size() >= filteredVideos.size()) {
                clearSelections();
                Toast.makeText(this, "Deselected all", Toast.LENGTH_SHORT).show();
            } else {
                selectedFolderNames.clear();
                for (VideoItem vi : filteredVideos) {
                    if (vi != null && vi.path != null) selectedPaths.add(vi.path);
                }
                updateBatchBar();
                Toast.makeText(this, "All " + selectedPaths.size() + " videos selected", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void promptRenameSingleSelection() {
        int totalCount = selectedFolderNames.size() + selectedPaths.size();
        if (totalCount != 1) {
            Toast.makeText(this, "Select a single item to rename", Toast.LENGTH_SHORT).show();
            return;
        }
        if (selectedFolderNames.size() == 1) {
            ArrayList<FolderItem> folders = getSelectedFolders();
            if (folders.isEmpty()) return;
            FolderItem folder = folders.get(0);
            if (folder.isSafFolder) {
                Toast.makeText(this, "Cannot rename external SAF root folder", Toast.LENGTH_SHORT).show();
                return;
            }
            EditText et = UiHelper.styledInput(this, "Folder name", folder.name);
            UiHelper.showDialog(UiHelper.dialogBuilder(this)
                    .setTitle("Rename Folder")
                    .setView(UiHelper.wrapDialogInput(this, et))
                    .setPositiveButton("Rename", (d, w) -> {
                        String nextName = et.getText().toString().trim();
                        if (nextName.isEmpty()) return;
                        if (FileManagerHelper.renameFolderOnDisk(this, folder, nextName, prefs)) {
                            clearSelections();
                            Toast.makeText(this, "Renamed to " + nextName, Toast.LENGTH_SHORT).show();
                            markLibraryDirty();
                            loadVideos(false);
                        } else if (!FileManagerHelper.hasAllFilesAccess()) {
                            showAllFilesAccessDialog("Rename Folder");
                        } else {
                            Toast.makeText(this, "Unable to rename folder (name may exist)", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Cancel", null));
            return;
        }

        ArrayList<VideoItem> targets = getSelectedTargetVideos();
        if (targets.isEmpty()) return;
        VideoItem item = targets.get(0);
        EditText et = UiHelper.styledInput(this, "File name", item.title);
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Rename")
                .setView(UiHelper.wrapDialogInput(this, et))
                .setPositiveButton("Save", (d, w) -> {
                    String nextName = et.getText().toString().trim();
                    if (nextName.isEmpty()) return;
                    if (FileManagerHelper.renameVideoOnDisk(this, item, nextName, prefs)) {
                        clearSelections();
                        Toast.makeText(this, "Renamed", Toast.LENGTH_SHORT).show();
                        markLibraryDirty();
                        loadVideos(false);
                    } else if (!FileManagerHelper.hasAllFilesAccess()) {
                        showAllFilesAccessDialog("Rename File");
                    } else {
                        Toast.makeText(this, "Unable to rename file (name may exist)", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    private void setupMultiSelect() {
        findViewById(R.id.btnBatchCancel).setOnClickListener(v -> clearSelections());
        findViewById(R.id.btnBatchPlayAll).setOnClickListener(v -> {
            ArrayList<VideoItem> targets = getSelectedTargetVideos();
            clearSelections();
            if (!targets.isEmpty()) playList(targets, 0, false);
        });
        findViewById(R.id.btnBatchInfo).setOnClickListener(v -> {
            if (!selectedFolderNames.isEmpty()) showSelectedFoldersProperties();
            else showSelectedVideosProperties();
        });
        findViewById(R.id.btnBatchMore).setOnClickListener(this::showBatchMoreMenu);

        findViewById(R.id.btnActionSelectAll).setOnClickListener(v -> toggleSelectAllVisible());
        findViewById(R.id.btnActionCopy).setOnClickListener(v -> openDestinationPicker(false));
        findViewById(R.id.btnActionMove).setOnClickListener(v -> openDestinationPicker(true));
        findViewById(R.id.btnActionRename).setOnClickListener(v -> promptRenameSingleSelection());
        findViewById(R.id.btnActionVault).setOnClickListener(v -> {
            if (!vaultManager.hasPin()) { startActivity(new Intent(this, VaultActivity.class)); return; }
            ArrayList<VideoItem> targets = getSelectedTargetVideos();
            if (targets.isEmpty()) return;
            String msg = !selectedFolderNames.isEmpty()
                    ? "Move all " + targets.size() + " video(s) from " + selectedFolderNames.size() + " selected folder(s) to Private Folder?"
                    : "Move " + targets.size() + " selected video(s) to Private Folder?";
            confirmMoveToVault(msg, () -> {
                clearSelections();
                AlertDialog waitDlg = showWaitDialog("Locking Media", "Moving to Private Folder...");
                new Thread(() -> {
                    for (VideoItem t : targets) vaultManager.encryptIntoVault(t);
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (waitDlg.isShowing()) waitDlg.dismiss();
                        markLibraryDirty();
                        loadVideos(false);
                    });
                }).start();
            });
        });

        findViewById(R.id.btnActionDelete).setOnClickListener(v -> {
            ArrayList<VideoItem> targets = getSelectedTargetVideos();
            if (targets.isEmpty()) return;
            String msg = !selectedFolderNames.isEmpty()
                    ? "Delete all " + targets.size() + " videos in " + selectedFolderNames.size() + " selected folder(s)?"
                    : "Delete " + targets.size() + " selected item" + (targets.size() == 1 ? "?" : "s?");
            UiHelper.showDialog(UiHelper.dialogBuilder(this)
                    .setTitle("Delete Selected").setMessage(msg)
                    .setPositiveButton("Delete", (d, w) -> {
                        AlertDialog waitDlg = showWaitDialog("Deleting...", "Removing selected files...");
                        scanExec.execute(() -> {
                            int okCount = 0;
                            int failCount = 0;
                            for (VideoItem vi : targets) {
                                if (FileManagerHelper.deleteVideoFromDevice(this, vi)) okCount++;
                                else failCount++;
                            }
                            final int finalOk = okCount;
                            final int finalFail = failCount;
                            mainHandler.post(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (waitDlg.isShowing()) waitDlg.dismiss();
                                if (finalFail > 0 && !FileManagerHelper.hasAllFilesAccess()) {
                                    showAllFilesAccessDialog("Delete Files");
                                }
                                if (finalOk > 0) {
                                    clearSelections();
                                    Toast.makeText(this, "Deleted " + finalOk + (finalOk == 1 ? " file" : " files"), Toast.LENGTH_SHORT).show();
                                    markLibraryDirty();
                                    loadVideos(false);
                                }
                            });
                        });
                    }).setNegativeButton("Cancel", null));
        });
    }

    private void setupDestinationPicker() {
        View back = findViewById(R.id.btnPickerBack);
        View close = findViewById(R.id.btnPickerClose);
        View create = findViewById(R.id.btnPickerCreate);
        if (back != null) back.setOnClickListener(v -> handlePickerBack());
        if (close != null) close.setOnClickListener(v -> closeDestinationPicker());
        if (create != null) create.setOnClickListener(v -> promptCreatePickerFolder());
        if (btnPickerConfirm != null) btnPickerConfirm.setOnClickListener(v -> executePickerTransfer());
    }

    private void openDestinationPicker(boolean moveMode) {
        if (selectedFolderNames.isEmpty() && selectedPaths.isEmpty()) return;
        pickerMoveMode = moveMode;
        currentPickerDir = FileManagerHelper.getPickerRootDir();
        if (tvPickerTitle != null) tvPickerTitle.setText(moveMode ? "Move to..." : "Copy to...");
        if (btnPickerConfirm != null) btnPickerConfirm.setText(moveMode ? "MOVE HERE" : "COPY HERE");
        if (destinationPickerOverlay != null) destinationPickerOverlay.setVisibility(View.VISIBLE);
        renderPickerDirectory();
    }

    private void closeDestinationPicker() {
        if (destinationPickerOverlay != null) destinationPickerOverlay.setVisibility(View.GONE);
    }

    private void handlePickerBack() {
        File root = FileManagerHelper.getPickerRootDir();
        if (currentPickerDir != null) {
            try {
                String curPath = currentPickerDir.getCanonicalPath();
                String rootPath = root.getCanonicalPath();
                File parent = currentPickerDir.getParentFile();
                if (!curPath.equals(rootPath) && parent != null && curPath.startsWith(rootPath + File.separator)) {
                    currentPickerDir = parent;
                    renderPickerDirectory();
                    return;
                }
            } catch (Exception ignored) {
                File parent = currentPickerDir.getParentFile();
                if (parent != null && !currentPickerDir.getAbsolutePath().equals(root.getAbsolutePath())) {
                    currentPickerDir = parent;
                    renderPickerDirectory();
                    return;
                }
            }
        }
        closeDestinationPicker();
    }

    private HashSet<String> buildBlockedMovingFolderPaths() {
        HashSet<String> blocked = new HashSet<>();
        if (!pickerMoveMode || selectedFolderNames.isEmpty()) return blocked;
        for (FolderItem f : getSelectedFolders()) {
            File dir = FileManagerHelper.resolveFolderDirectory(f);
            if (dir != null) {
                try { blocked.add(dir.getCanonicalPath()); }
                catch (Exception e) { blocked.add(dir.getAbsolutePath()); }
            }
        }
        return blocked;
    }

    private void renderPickerDirectory() {
        if (currentPickerDir == null) currentPickerDir = FileManagerHelper.getPickerRootDir();
        if (tvPickerBreadcrumb != null) {
            tvPickerBreadcrumb.setText(FileManagerHelper.formatDisplayBreadcrumb(currentPickerDir));
        }
        HashSet<String> blocked = buildBlockedMovingFolderPaths();
        ArrayList<FileManagerHelper.PickerDirEntry> entries = FileManagerHelper.listSubdirectories(
                currentPickerDir, prefs.isShowHidden(), allFolders, blocked);
        boolean selfBlocked = pickerMoveMode && FileManagerHelper.isSelfOrDescendantDir(currentPickerDir, blocked);
        if (btnPickerConfirm != null) {
            btnPickerConfirm.setEnabled(!selfBlocked);
            btnPickerConfirm.setAlpha(selfBlocked ? 0.42f : 1.0f);
        }
        if (tvPickerEmpty != null) {
            tvPickerEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
            tvPickerEmpty.setText("No subfolders here\nTap CREATE or " + (pickerMoveMode ? "MOVE HERE" : "COPY HERE"));
        }
        if (rvPickerFolders != null) {
            rvPickerFolders.setAdapter(new FileManagerHelper.PickerAdapter(entries, entry -> {
                if (entry.disabled) {
                    Toast.makeText(this, "Cannot move folder inside itself", Toast.LENGTH_SHORT).show();
                    return;
                }
                currentPickerDir = entry.dir;
                renderPickerDirectory();
            }));
        }
    }

    private void promptCreatePickerFolder() {
        if (currentPickerDir == null) currentPickerDir = FileManagerHelper.getPickerRootDir();
        EditText et = UiHelper.styledInput(this, "New folder name", null);
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Create Folder")
                .setView(UiHelper.wrapDialogInput(this, et))
                .setPositiveButton("Create", (d, w) -> {
                    String clean = FileManagerHelper.sanitizeFileName(et.getText().toString());
                    if (clean.isEmpty()) {
                        Toast.makeText(this, "Enter a valid folder name", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    File target = new File(currentPickerDir, clean);
                    if (target.isDirectory()) {
                        currentPickerDir = target;
                        renderPickerDirectory();
                        Toast.makeText(this, "Opened " + clean, Toast.LENGTH_SHORT).show();
                    } else if (target.mkdirs()) {
                        currentPickerDir = target;
                        renderPickerDirectory();
                        Toast.makeText(this, "Created " + clean, Toast.LENGTH_SHORT).show();
                    } else if (!FileManagerHelper.hasAllFilesAccess()) {
                        showAllFilesAccessDialog("Create Folder");
                    } else {
                        Toast.makeText(this, "Could not create folder", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null));
    }

    private void executePickerTransfer() {
        if (currentPickerDir == null) return;
        ArrayList<FolderItem> selFolders = getSelectedFolders();
        ArrayList<VideoItem> selVideos = selFolders.isEmpty() ? getSelectedTargetVideos() : new ArrayList<>();
        if (selFolders.isEmpty() && selVideos.isEmpty()) return;

        final File destDir = currentPickerDir;
        final boolean move = pickerMoveMode;
        AlertDialog waitDlg = showWaitDialog(
                move ? "Moving..." : "Copying...",
                (move ? "Moving to " : "Copying to ") + destDir.getName() + "...");
        scanExec.execute(() -> {
            FileManagerHelper.BatchOpResult res = FileManagerHelper.copyOrMoveSelection(
                    this, selFolders, selVideos, destDir, move, prefs);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (waitDlg.isShowing()) waitDlg.dismiss();
                if (res.permissionDenied) {
                    showAllFilesAccessDialog(move ? "Move Files" : "Copy Files");
                    return;
                }
                if (res.succeeded > 0) {
                    closeDestinationPicker();
                    clearSelections();
                    String msg = (move ? "Moved " : "Copied ") + res.succeeded + (res.succeeded == 1 ? " item" : " items");
                    if (res.failed > 0) msg += " (" + res.failed + " failed)";
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    markLibraryDirty();
                    loadVideos(false);
                } else {
                    Toast.makeText(this, (move ? "Move" : "Copy") + " failed", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void showAllFilesAccessDialog(String actionTitle) {
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("All Files Access Required")
                .setMessage("To " + actionTitle.toLowerCase(Locale.US)
                        + " anywhere on internal storage, allow All Files Access for Arch Player.")
                .setPositiveButton("Allow", (d, w) -> promptAllFiles())
                .setNegativeButton("Cancel", null));
    }

    private void showBatchMoreMenu(View anchor) {
        boolean folderMode = !selectedFolderNames.isEmpty();
        int cardW = UiHelper.dp(this, 200);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_popup_dark);
        card.setPadding(UiHelper.dp(this, 4), UiHelper.dp(this, 6), UiHelper.dp(this, 4), UiHelper.dp(this, 6));
        card.setElevation(UiHelper.dp(this, 8));

        PopupWindow popup = new PopupWindow(card, cardW, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setElevation(UiHelper.dp(this, 8));

        if (folderMode) {
            addCompactPopupMenuRow(card, popup, R.drawable.ic_headphone, "Play in background", () -> {
                ArrayList<VideoItem> targets = getSelectedTargetVideos();
                clearSelections();
                if (!targets.isEmpty()) playList(targets, 0, true);
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_playlist, "Add to playlist", () -> {
                ArrayList<VideoItem> targets = getSelectedTargetVideos();
                clearSelections();
                if (!targets.isEmpty()) promptAddToPlaylist(targets);
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_hide, "Hide", () -> {
                ArrayList<FolderItem> folders = getSelectedFolders();
                for (FolderItem f : folders) {
                    if (f.name != null) prefs.excludeFolder(f.name);
                }
                clearSelections();
                markLibraryDirty();
                loadVideos(false);
                Toast.makeText(this, "Hidden (restore in Settings)", Toast.LENGTH_SHORT).show();
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_share, "Share", () -> {
                ArrayList<VideoItem> targets = getSelectedTargetVideos();
                clearSelections();
                if (!targets.isEmpty()) shareMultiple(targets);
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_info, "Properties", this::showSelectedFoldersProperties);
        } else {
            boolean allSelected = !filteredVideos.isEmpty() && selectedPaths.size() >= filteredVideos.size();
            addCompactPopupMenuRow(card, popup, R.drawable.ic_check_circle, allSelected ? "Deselect all" : "Select all", () -> {
                if (allSelected) {
                    selectedPaths.clear();
                } else {
                    for (VideoItem vi : filteredVideos) {
                        if (vi.path != null) selectedPaths.add(vi.path);
                    }
                }
                updateBatchBar();
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_headphone, "Play in background", () -> {
                ArrayList<VideoItem> targets = getSelectedTargetVideos();
                clearSelections();
                if (!targets.isEmpty()) playList(targets, 0, true);
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_playlist, "Add to playlist", () -> {
                ArrayList<VideoItem> targets = getSelectedTargetVideos();
                clearSelections();
                if (!targets.isEmpty()) promptAddToPlaylist(targets);
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_share, "Share", () -> {
                ArrayList<VideoItem> targets = getSelectedTargetVideos();
                clearSelections();
                if (!targets.isEmpty()) shareMultiple(targets);
            });
            addCompactPopupMenuRow(card, popup, R.drawable.ic_info, "Properties", this::showSelectedVideosProperties);
        }

        int xOff = anchor.getWidth() - cardW;
        popup.showAsDropDown(anchor, xOff, UiHelper.dp(this, 4));
    }

    private void showSelectedFoldersProperties() {
        ArrayList<FolderItem> folders = getSelectedFolders();
        if (folders.isEmpty()) return;
        int totalVideos = 0;
        long totalBytes = 0L;
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < folders.size(); i++) {
            FolderItem f = folders.get(i);
            totalVideos += f.videos.size();
            totalBytes += folderSumSize(f);
            if (i < 3) {
                if (i > 0) names.append(", ");
                names.append(f.name);
            }
        }
        if (folders.size() > 3) names.append(" +").append(folders.size() - 3).append(" more");
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle(folders.size() == 1 ? folders.get(0).name : "Folder Properties")
                .setMessage("Folders: " + folders.size() + " (" + names + ")\n"
                        + "Total Videos: " + totalVideos + "\n"
                        + "Total Size: " + formatBytesHuman(totalBytes))
                .setPositiveButton("OK", null));
    }

    private void showSelectedVideosProperties() {
        ArrayList<VideoItem> targets = getSelectedTargetVideos();
        if (targets.isEmpty()) return;
        if (targets.size() == 1) {
            VideoItem item = targets.get(0);
            AlertDialog waitDlg = showWaitDialog("Properties", "Reading media info...");
            scanExec.execute(() -> {
                MediaProbeHelper.ProbeInfo probe = MediaProbeHelper.probeMedia(this, item.path);
                String text = MediaProbeHelper.buildDiagnosticsText(
                        item, probe, null,
                        MediaProbeHelper.resolveAutoDecoderDecision(prefs.getDecoderMode(), probe, item.duration, prefs.hasActiveVideoFilters()),
                        prefs.getDecoderMode(), prefs.getAudioOutputMode(), prefs.getDefaultSpeed());
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (waitDlg.isShowing()) waitDlg.dismiss();
                    UiHelper.showDialog(UiHelper.dialogBuilder(this)
                            .setTitle("Properties")
                            .setMessage(text)
                            .setPositiveButton("OK", null));
                });
            });
            return;
        }
        long totalBytes = 0L;
        long totalMs = 0L;
        for (VideoItem vi : targets) {
            totalBytes += vi.size;
            totalMs += Math.max(0L, vi.duration);
        }
        UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Properties")
                .setMessage("Selected Videos: " + targets.size() + "\n"
                        + "Total Duration: " + formatDurationHuman(totalMs) + "\n"
                        + "Total Size: " + formatBytesHuman(totalBytes))
                .setPositiveButton("OK", null));
    }

    private static String formatBytesHuman(long bytes) {
        if (bytes <= 0) return "0 MB";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb >= 1024.0) return String.format(Locale.US, "%.2f GB", mb / 1024.0);
        return String.format(Locale.US, "%.1f MB", mb);
    }

    private static String formatDurationHuman(long ms) {
        long s = ms / 1000L;
        long hr = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sc = s % 60L;
        return hr > 0 ? String.format(Locale.US, "%d:%02d:%02d", hr, m, sc)
                : String.format(Locale.US, "%02d:%02d", m, sc);
    }

    private void showSortSheet() {
        loadSortForCurrentScope();
        BottomSheetDialog bs = new BottomSheetDialog(this);
        View v = getLayoutInflater().inflate(R.layout.dialog_sort, null);
        bs.setContentView(v);
        UiHelper.setupBottomSheet(bs);
        int accent = prefs.getAccentColor();
        RadioGroup rgF = v.findViewById(R.id.rgSortField), rgO = v.findViewById(R.id.rgSortOrder);
        RadioButton rbOrderFirst = v.findViewById(R.id.rbOrderFirst);
        RadioButton rbOrderSecond = v.findViewById(R.id.rbOrderSecond);
        ColorStateList radioTint = ColorStateList.valueOf(accent);
        for (int id : new int[]{R.id.rbName, R.id.rbDate, R.id.rbLength, R.id.rbSize, R.id.rbOrderFirst, R.id.rbOrderSecond}) {
            RadioButton rb = v.findViewById(id);
            if (rb != null) rb.setButtonTintList(radioTint);
        }
        TextView btnDone = v.findViewById(R.id.btnSortDone);
        GradientDrawable doneBg = new GradientDrawable();
        doneBg.setColor(accent);
        doneBg.setCornerRadius(UiHelper.dp(this, 22));
        btnDone.setBackground(doneBg);
        btnDone.setTextColor(0xFFFFFFFF);

        int normMode = FileManagerHelper.normalizeSortCriteria(sortMode);
        int checkId = R.id.rbName;
        if (normMode == MediaLibraryScanner.SORT_DATE_MOD) checkId = R.id.rbDate;
        else if (normMode == MediaLibraryScanner.SORT_DURATION) checkId = R.id.rbLength;
        else if (normMode == MediaLibraryScanner.SORT_SIZE) checkId = R.id.rbSize;
        rgF.check(checkId);

        String[] initialLabels = FileManagerHelper.orderLabelsFor(normMode);
        rbOrderFirst.setText(initialLabels[0]);
        rbOrderSecond.setText(initialLabels[1]);
        rgO.check(FileManagerHelper.isFirstOrderSelected(normMode, sortAsc) ? R.id.rbOrderFirst : R.id.rbOrderSecond);

        rgF.setOnCheckedChangeListener((group, checkedId) -> {
            int nextField = MediaLibraryScanner.SORT_NAME;
            if (checkedId == R.id.rbDate) nextField = MediaLibraryScanner.SORT_DATE_MOD;
            else if (checkedId == R.id.rbLength) nextField = MediaLibraryScanner.SORT_DURATION;
            else if (checkedId == R.id.rbSize) nextField = MediaLibraryScanner.SORT_SIZE;
            String[] labels = FileManagerHelper.orderLabelsFor(nextField);
            rbOrderFirst.setText(labels[0]);
            rbOrderSecond.setText(labels[1]);
            rgO.check(R.id.rbOrderFirst);
        });

        btnDone.setOnClickListener(btn -> {
            int fid = rgF.getCheckedRadioButtonId();
            if (fid == R.id.rbDate) sortMode = MediaLibraryScanner.SORT_DATE_MOD;
            else if (fid == R.id.rbLength) sortMode = MediaLibraryScanner.SORT_DURATION;
            else if (fid == R.id.rbSize) sortMode = MediaLibraryScanner.SORT_SIZE;
            else sortMode = MediaLibraryScanner.SORT_NAME;

            boolean firstChosen = (rgO.getCheckedRadioButtonId() == R.id.rbOrderFirst);
            sortAsc = FileManagerHelper.ascFromOrderChoice(sortMode, firstChosen);
            prefs.setSort(PrefsManager.sortScopeKey(openFolder, category), sortMode, sortAsc);
            bs.dismiss();
            renderLocal();
        });
        bs.show();
    }

    private void sortFolders(ArrayList<FolderItem> list) {
        final int normSort = FileManagerHelper.normalizeSortCriteria(sortMode);
        Collections.sort(list, (a, b) -> {
            int c;
            switch (normSort) {
                case MediaLibraryScanner.SORT_DATE_MOD:
                    c = Long.compare(folderMaxModDate(a), folderMaxModDate(b));
                    break;
                case MediaLibraryScanner.SORT_DURATION:
                    c = Long.compare(folderSumLen(a), folderSumLen(b));
                    if (c == 0) c = Integer.compare(a.videos.size(), b.videos.size());
                    break;
                case MediaLibraryScanner.SORT_SIZE:
                    c = Long.compare(folderSumSize(a), folderSumSize(b));
                    break;
                default:
                    c = a.name.compareToIgnoreCase(b.name);
                    break;
            }
            if (c == 0 && normSort != MediaLibraryScanner.SORT_NAME) {
                c = a.name.compareToIgnoreCase(b.name);
            }
            return sortAsc ? c : -c;
        });
    }

    private long folderMaxDate(FolderItem f) { long m = 0; for (VideoItem v : f.videos) if (v.dateAdded > m) m = v.dateAdded; return m; }
    private long folderMaxModDate(FolderItem f) { long m = 0; for (VideoItem v : f.videos) { long ts = Math.max(v.dateModified, v.dateAdded); if (ts > m) m = ts; } return m; }
    private long folderMaxLastPlayed(FolderItem f) { long m = 0; for (VideoItem v : f.videos) { long lp = prefs.getLastPlayedEpoch(v.path); if (lp > m) m = lp; } return m; }
    private long folderSumLen(FolderItem f) { long s = 0; for (VideoItem v : f.videos) s += v.duration; return s; }
    private long folderSumSize(FolderItem f) { long s = 0; for (VideoItem v : f.videos) s += v.size; return s; }

    private void filterList(String q) {
        currentSearchQuery = q == null ? "" : q;
        if (openFolder == null && category == 0 && !filterSpec.isActive() && navMode == 0) {
            if (currentSearchQuery.trim().isEmpty()) {
                sortFolders(allFolders);
                filteredFolders.clear();
                filteredFolders.addAll(allFolders);
                attachFolderAdapter();
            } else {
                currentVideos.clear();
                currentVideos.addAll(allVideos);
                showVideoList();
            }
        } else {
            applyCurrentFilterAndAttach();
        }
    }

    private void playList(ArrayList<VideoItem> list, int pos, boolean bg) {
        playList(list, pos, bg, false);
    }

    private void playList(ArrayList<VideoItem> list, int pos, boolean bg, boolean fromResume) {
        PlaylistHolder.currentList = new ArrayList<>(list);
        PlaylistHolder.currentIndex = pos;
        PlaylistHolder.startInBg = bg;
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra("from_resume", fromResume);
        if (pos >= 0 && pos < list.size()) {
            VideoItem chosen = list.get(pos);
            i.putExtra("fallback_path", chosen.path);
            i.putExtra("fallback_title", chosen.title);
            i.putExtra("known_width", chosen.width);
            i.putExtra("known_height", chosen.height);
        }
        startActivity(i);
        overridePendingTransition(R.anim.player_fade_in, 0);
    }

    private void setResumeFabScrollHidden(boolean hide) {
        if (fabResumePill == null || fabResumePill.getVisibility() != View.VISIBLE) return;
        if (resumeFabHiddenByScroll == hide) return;
        resumeFabHiddenByScroll = hide;
        fabResumePill.animate().cancel();
        if (hide) {
            fabResumePill.setClickable(false);
            fabResumePill.animate()
                    .alpha(0f)
                    .translationY(UiHelper.dp(this, 24))
                    .setDuration(180L)
                    .start();
        } else {
            fabResumePill.setClickable(true);
            fabResumePill.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .start();
        }
    }

    private void updateResumeFabVisibility() {
        if (fabResumePill == null) return;
        if (navMode != 0 || !prefs.isShowResumeFab()) {
            fabResumePill.animate().cancel();
            fabResumePill.setVisibility(View.GONE);
            resumeFabHiddenByScroll = false;
            return;
        }
        VideoItem target = prefs.resolveResumeTarget(openFolder, allVideos);
        if (target != null && tvResumeTitle != null) {
            String title = target.title == null || target.title.trim().isEmpty() ? prefs.getLastTitle() : target.title;
            tvResumeTitle.setText(title == null ? "Resume" : title);
        }
        if (target != null) {
            fabResumePill.animate().cancel();
            fabResumePill.setVisibility(View.VISIBLE);
            fabResumePill.setAlpha(1f);
            fabResumePill.setTranslationY(0f);
            fabResumePill.setClickable(true);
            resumeFabHiddenByScroll = false;
        } else {
            fabResumePill.animate().cancel();
            fabResumePill.setVisibility(View.GONE);
            resumeFabHiddenByScroll = false;
        }
    }

    private static int findVideoIndexByPath(ArrayList<VideoItem> list, String path) {
        if (list == null || path == null) return -1;
        for (int i = 0; i < list.size(); i++) {
            if (path.equals(list.get(i).path)) return i;
        }
        return -1;
    }

    private void resumeLast() {
        VideoItem target = prefs.resolveResumeTarget(openFolder, allVideos);
        if (target == null) {
            Toast.makeText(this, openFolder != null ? "No recent video in this folder" : "No recent video", Toast.LENGTH_SHORT).show();
            return;
        }
        if (openFolder != null) {
            int filteredIdx = findVideoIndexByPath(filteredVideos, target.path);
            if (filteredIdx >= 0) {
                playList(filteredVideos, filteredIdx, false, true);
                return;
            }
            ArrayList<VideoItem> folderList = new ArrayList<>(openFolder.videos);
            String folderKey = PrefsManager.sortScopeKey(openFolder, 0);
            MediaLibraryScanner.sortVideos(folderList, prefs.getSortMode(folderKey), prefs.isSortAsc(folderKey), prefs);
            int idx = Math.max(0, findVideoIndexByPath(folderList, target.path));
            playList(folderList, idx, false, true);
            return;
        }
        for (FolderItem f : allFolders) {
            if (findVideoIndexByPath(f.videos, target.path) >= 0) {
                ArrayList<VideoItem> folderList = new ArrayList<>(f.videos);
                String folderKey = PrefsManager.sortScopeKey(f, 0);
                MediaLibraryScanner.sortVideos(folderList, prefs.getSortMode(folderKey), prefs.isSortAsc(folderKey), prefs);
                int idx = Math.max(0, findVideoIndexByPath(folderList, target.path));
                playList(folderList, idx, false, true);
                return;
            }
        }
        ArrayList<VideoItem> s = new ArrayList<>();
        s.add(target);
        playList(s, 0, false, true);
    }

    private void promptAllFiles() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
        } else Toast.makeText(this, "Storage permission required", Toast.LENGTH_SHORT).show();
    }

    @Override public void onBackPressed() {
        if (destinationPickerOverlay != null && destinationPickerOverlay.getVisibility() == View.VISIBLE) {
            handlePickerBack();
        } else if (searchView.getVisibility() == View.VISIBLE) closeSearch();
        else if (isSelectionActive()) clearSelections();
        else if (navMode == 1) { navMode = 0; renderLocal(); }
        else if (openFolder != null || category > 0 || filterSpec.isActive()) {
            if (openFolder != null && openFolder.name != null) {
                String folderKey = "F:" + openFolder.name;
                scrollStates.remove(folderKey);
                headerExpandedStates.remove(folderKey);
            } else {
                saveCurrentScrollState();
            }
            openFolder = null;
            category = 0;
            filterSpec.reset();
            renderLocal();
        } else moveTaskToBack(true);
    }
}
