package com.nexaplay.video;

import android.content.ContentUris;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;

public class VaultActivity extends AppCompatActivity {
    private VaultManager vault;
    private PrefsManager prefs;
    private View vaultRoot, vaultTopBar, pinArea, vaultContentArea;
    private TextView tvVaultTitle, tvPinPrompt, tvVaultEmpty, btnForgotPin;
    private ImageView btnVaultInfo, btnBiometricPin;
    private EditText etHiddenPin;
    private final TextView[] boxes = new TextView[4];
    private RecyclerView recycler;
    private Button btnConfirmEncrypt;
    private FloatingActionButton fabAdd;

    private String pinMode = "unlock", firstPin = "", entered = "";
    private int revealedIndex = -1;
    private boolean cursorVisible = true;
    private boolean updatingPinText = false;
    private boolean unlocked = false, inPickerFolders = false;
    private FolderItem openPickerFolder = null;
    private final ArrayList<VideoItem> vaultVideos = new ArrayList<>();
    private final HashSet<String> pickedPaths = new HashSet<>();

    private final Handler pinHandler = new Handler(Looper.getMainLooper());
    private final Runnable cursorBlinkRunnable = new Runnable() {
        @Override public void run() {
            if (!unlocked && !isFinishing() && !isDestroyed()) {
                cursorVisible = !cursorVisible;
                updateBoxes();
                pinHandler.postDelayed(this, 520L);
            }
        }
    };
    private final Runnable maskDigitRunnable = () -> {
        revealedIndex = -1;
        updateBoxes();
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(0xFF090A0D);
        getWindow().setNavigationBarColor(0xFF090A0D);
        setContentView(R.layout.activity_vault);

        vaultRoot = findViewById(R.id.vaultRoot);
        vaultTopBar = findViewById(R.id.vaultTopBar);
        ViewCompat.setOnApplyWindowInsetsListener(vaultRoot, (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return insets;
        });

        vault = new VaultManager(this);
        prefs = new PrefsManager(this);
        pinArea = findViewById(R.id.pinArea);
        vaultContentArea = findViewById(R.id.vaultContentArea);
        tvVaultTitle = findViewById(R.id.tvVaultTitle);
        btnVaultInfo = findViewById(R.id.btnVaultInfo);
        tvPinPrompt = findViewById(R.id.tvPinPrompt);
        tvVaultEmpty = findViewById(R.id.tvVaultEmpty);
        btnForgotPin = findViewById(R.id.btnForgotPin);
        btnBiometricPin = findViewById(R.id.btnBiometricPin);
        etHiddenPin = findViewById(R.id.etHiddenPin);

        boxes[0] = findViewById(R.id.pinBox1);
        boxes[1] = findViewById(R.id.pinBox2);
        boxes[2] = findViewById(R.id.pinBox3);
        boxes[3] = findViewById(R.id.pinBox4);
        recycler = findViewById(R.id.vaultRecycler);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setHasFixedSize(true);
        recycler.setItemViewCacheSize(20);
        if (recycler.getItemAnimator() instanceof androidx.recyclerview.widget.SimpleItemAnimator) {
            ((androidx.recyclerview.widget.SimpleItemAnimator) recycler.getItemAnimator()).setSupportsChangeAnimations(false);
        }
        btnConfirmEncrypt = findViewById(R.id.btnConfirmEncrypt);
        fabAdd = findViewById(R.id.fabVaultAdd);

        int accent = prefs.getAccentColor();
        btnForgotPin.setTextColor(accent);
        fabAdd.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));
        fabAdd.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(accent);
        btnBg.setCornerRadius(UiHelper.dp(this, 24));
        btnConfirmEncrypt.setBackground(btnBg);
        btnConfirmEncrypt.setTextColor(0xFFFFFFFF);

        findViewById(R.id.btnVaultBack).setOnClickListener(v -> onBackPressed());
        btnVaultInfo.setOnClickListener(v -> {
            boolean hasBio = false;
            try {
                hasBio = BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS;
            } catch (Exception ignored) {}
            AlertDialog.Builder dlg = UiHelper.dialogBuilder(this)
                    .setTitle("Private Folder")
                    .setMessage("Media files here are encrypted with AES-256 and hidden from all gallery apps.");
            if (hasBio) {
                boolean enabled = prefs.isVaultBiometricEnabled();
                dlg.setNeutralButton(enabled ? "Disable Biometric" : "Enable Biometric", (d, w) -> {
                    boolean next = !enabled;
                    prefs.setVaultBiometricEnabled(next);
                    Toast.makeText(this, next ? "Vault biometric unlock enabled" : "Vault biometric unlock disabled", Toast.LENGTH_SHORT).show();
                });
            }
            dlg.setPositiveButton("OK", null);
            UiHelper.showDialog(dlg);
        });
        btnForgotPin.setOnClickListener(v -> UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle("Reset PIN")
                .setMessage("Verify with biometrics to set a new PIN.")
                .setPositiveButton("Use Biometric", (d, w) -> tryBiometric(true))
                .setNegativeButton("Cancel", null)));

        btnBiometricPin.setOnClickListener(v -> tryBiometric(false));

        fabAdd.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                UiHelper.showDialog(UiHelper.dialogBuilder(this)
                        .setTitle("Enable Instant Locking")
                        .setMessage("Grant All Files Access for instant locking.")
                        .setPositiveButton("Allow", (d, w) -> startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))))
                        .setNegativeButton("Skip", (d, w) -> { inPickerFolders = true; openPickerFolder = null; pickedPaths.clear(); renderVaultView(); }));
            } else {
                inPickerFolders = true; openPickerFolder = null; pickedPaths.clear(); renderVaultView();
            }
        });
        btnConfirmEncrypt.setOnClickListener(v -> encryptSelected());

        View.OnClickListener openKbListener = v -> focusNativePinKeyboard();
        findViewById(R.id.pinClickArea).setOnClickListener(openKbListener);
        findViewById(R.id.pinBoxes).setOnClickListener(openKbListener);

        etHiddenPin.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (updatingPinText || unlocked) return;
                String digits = s.toString().replaceAll("[^0-9]", "");
                if (digits.length() > 4) digits = digits.substring(0, 4);
                if (!digits.equals(s.toString())) {
                    updatingPinText = true;
                    s.replace(0, s.length(), digits);
                    updatingPinText = false;
                }
                int prevLen = entered.length();
                entered = digits;
                if (entered.length() > prevLen) {
                    revealedIndex = entered.length() - 1;
                    pinHandler.removeCallbacks(maskDigitRunnable);
                    pinHandler.postDelayed(maskDigitRunnable, 300L);
                } else {
                    revealedIndex = -1;
                    pinHandler.removeCallbacks(maskDigitRunnable);
                }
                cursorVisible = true;
                updateBoxes();
                if (entered.length() == 4) {
                    pinHandler.postDelayed(VaultActivity.this::submitEnteredPin, 180L);
                }
            }
        });

        boolean hasBiometric = false;
        try {
            hasBiometric = BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Exception ignored) {}

        if (!vault.hasPin()) {
            pinMode = "create";
            tvPinPrompt.setText("Create 4-Digit PIN");
            btnBiometricPin.setVisibility(View.GONE);
            btnForgotPin.setVisibility(View.GONE);
        } else {
            pinMode = "unlock";
            tvPinPrompt.setText("Enter your PIN");
            boolean bioAllowed = hasBiometric && prefs.isVaultBiometricEnabled();
            btnBiometricPin.setVisibility(bioAllowed ? View.VISIBLE : View.GONE);
            btnForgotPin.setVisibility(hasBiometric ? View.VISIBLE : View.GONE);
            if (bioAllowed) tryBiometric(false);
        }
        updateBoxes();
        pinHandler.postDelayed(cursorBlinkRunnable, 520L);
        pinHandler.postDelayed(this::focusNativePinKeyboard, 180L);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        pinHandler.removeCallbacksAndMessages(null);
    }

    private void focusNativePinKeyboard() {
        if (unlocked || etHiddenPin == null) return;
        etHiddenPin.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(etHiddenPin, InputMethodManager.SHOW_IMPLICIT);
    }

    private void hideNativeKeyboard() {
        if (etHiddenPin == null) return;
        etHiddenPin.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etHiddenPin.getWindowToken(), 0);
    }

    private void setHiddenPinValue(String val) {
        updatingPinText = true;
        entered = val;
        etHiddenPin.setText(val);
        etHiddenPin.setSelection(val.length());
        updatingPinText = false;
        revealedIndex = -1;
        pinHandler.removeCallbacks(maskDigitRunnable);
        updateBoxes();
    }

    private void submitEnteredPin() {
        if (unlocked || entered.length() < 4) return;
        String curPin = entered;
        if ("create".equals(pinMode)) {
            firstPin = curPin;
            pinMode = "confirm";
            tvPinPrompt.setText("Confirm your PIN");
            setHiddenPinValue("");
        } else if ("confirm".equals(pinMode)) {
            if (firstPin.equals(curPin)) {
                vault.setPin(firstPin);
                unlockSuccess();
            } else {
                Toast.makeText(this, "PINs do not match", Toast.LENGTH_SHORT).show();
                pinMode = "create";
                tvPinPrompt.setText("Create 4-Digit PIN");
                setHiddenPinValue("");
            }
        } else {
            if (vault.verifyPin(curPin)) {
                unlockSuccess();
            } else {
                Toast.makeText(this, "Wrong PIN", Toast.LENGTH_SHORT).show();
                setHiddenPinValue("");
            }
        }
    }

    private void tryBiometric(boolean resetOnAuth) {
        try {
            if (BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS) return;
            new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult r) {
                    if (resetOnAuth) {
                        pinMode = "create";
                        setHiddenPinValue("");
                        tvPinPrompt.setText("Create New PIN");
                        focusNativePinKeyboard();
                    } else {
                        unlockSuccess();
                    }
                }
            }).authenticate(new BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Private Folder")
                    .setNegativeButtonText("Use PIN")
                    .build());
        } catch (Exception ignored) {}
    }

    private void updateBoxes() {
        for (int i = 0; i < 4; i++) {
            boolean hasDigit = i < entered.length();
            boolean isActive = !unlocked && i == entered.length();
            boxes[i].setBackgroundResource(isActive ? R.drawable.bg_pin_slot_active : R.drawable.bg_pin_slot_inactive);
            if (hasDigit) {
                if (i == revealedIndex) {
                    boxes[i].setText(String.valueOf(entered.charAt(i)));
                } else {
                    boxes[i].setText("●");
                }
            } else if (isActive && cursorVisible) {
                boxes[i].setText("|");
            } else {
                boxes[i].setText("");
            }
        }
    }

    private void unlockSuccess() {
        unlocked = true;
        pinHandler.removeCallbacks(cursorBlinkRunnable);
        pinHandler.removeCallbacks(maskDigitRunnable);
        hideNativeKeyboard();
        getWindow().setStatusBarColor(0xFF090A0D);
        getWindow().setNavigationBarColor(0xFF090A0D);
        if (vaultRoot != null) vaultRoot.setBackgroundColor(0xFF090A0D);
        if (vaultTopBar != null) vaultTopBar.setBackgroundColor(0xFF090A0D);
        tvVaultTitle.setVisibility(View.VISIBLE);
        btnVaultInfo.setVisibility(View.VISIBLE);
        pinArea.setVisibility(View.GONE);
        vaultContentArea.setVisibility(View.VISIBLE);
        renderVaultView();
    }

    private void renderVaultView() {
        if (inPickerFolders) {
            fabAdd.setVisibility(View.GONE);
            if (openPickerFolder == null) {
                tvVaultTitle.setText("Select Folder");
                btnConfirmEncrypt.setVisibility(View.GONE);
                ArrayList<FolderItem> folders = MainActivity.getCachedFolders(this);
                tvVaultEmpty.setVisibility(folders.isEmpty() ? View.VISIBLE : View.GONE);
                recycler.setAdapter(new FolderAdapter(folders, prefs, false, new FolderAdapter.OnFolderClick() {
                    @Override public void onClick(FolderItem f) { openPickerFolder = f; renderVaultView(); }
                    @Override public void onMore(FolderItem f, View anchor) {}
                }));
            } else {
                tvVaultTitle.setText(openPickerFolder.name);
                tvVaultEmpty.setVisibility(openPickerFolder.videos.isEmpty() ? View.VISIBLE : View.GONE);
                btnConfirmEncrypt.setVisibility(View.VISIBLE);
                btnConfirmEncrypt.setText("Encrypt Selected (" + pickedPaths.size() + ")");
                recycler.setAdapter(new VideoAdapter(openPickerFolder.videos, pickedPaths, prefs, true, false, new VideoAdapter.OnVideoAction() {
                    @Override public void onPlay(int pos) {}
                    @Override public void onMore(VideoItem item, View anchor) {}
                    @Override public void onToggleSelect(VideoItem item) {
                        if (pickedPaths.contains(item.path)) pickedPaths.remove(item.path); else pickedPaths.add(item.path);
                        btnConfirmEncrypt.setText("Encrypt Selected (" + pickedPaths.size() + ")");
                        if (recycler.getAdapter() != null) recycler.getAdapter().notifyDataSetChanged();
                    }
                }));
            }
            return;
        }
        tvVaultTitle.setText("Private Folder");
        btnConfirmEncrypt.setVisibility(View.GONE);
        fabAdd.setVisibility(View.VISIBLE);
        vaultVideos.clear();
        vaultVideos.addAll(vault.getVaultVideos());
        tvVaultEmpty.setVisibility(vaultVideos.isEmpty() ? View.VISIBLE : View.GONE);
        recycler.setAdapter(new VideoAdapter(vaultVideos, new HashSet<>(), prefs, false, false, new VideoAdapter.OnVideoAction() {
            @Override public void onPlay(int pos) {
                PlaylistHolder.currentList = new ArrayList<>(vaultVideos);
                PlaylistHolder.currentIndex = pos;
                PlaylistHolder.startInBg = false;
                startActivity(new Intent(VaultActivity.this, PlayerActivity.class));
                overridePendingTransition(R.anim.player_fade_in, 0);
            }
            @Override public void onMore(VideoItem item, View anchor) {
                PopupMenu pm = UiHelper.popupMenu(VaultActivity.this, anchor);
                pm.getMenu().add(0, 1, 0, "Unlock & Restore");
                pm.getMenu().add(0, 2, 1, "Delete Permanently");
                pm.setOnMenuItemClickListener(m -> {
                    if (m.getItemId() == 1) {
                        AlertDialog waitDlg = showWaitDialog("Unlocking", "Restoring...");
                        new Thread(() -> {
                            vault.restoreFromVault(item);
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (waitDlg.isShowing()) waitDlg.dismiss();
                                MainActivity.markLibraryDirty();
                                renderVaultView();
                            });
                        }).start();
                    } else { vault.deleteVaultItem(item); renderVaultView(); }
                    return true;
                });
                pm.show();
            }
            @Override public void onToggleSelect(VideoItem item) {}
        }));
    }

    private void encryptSelected() {
        if (pickedPaths.isEmpty() || openPickerFolder == null) { Toast.makeText(this, "Select items first", Toast.LENGTH_SHORT).show(); return; }
        ArrayList<VideoItem> targets = new ArrayList<>();
        for (VideoItem v : openPickerFolder.videos) if (pickedPaths.contains(v.path)) targets.add(v);
        AlertDialog waitDlg = showWaitDialog("Locking", "Securing media...");
        new Thread(() -> {
            ArrayList<Uri> delUris = new ArrayList<>();
            int ok = 0;
            for (VideoItem item : targets) {
                if (vault.encryptIntoVault(item)) { ok++; continue; }
                Uri uri = null;
                boolean isSaf = item.path != null && item.path.startsWith("content://");
                if (isSaf) {
                    uri = Uri.parse(item.path);
                } else if (item.id != null) {
                    try {
                        uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Long.parseLong(item.id));
                    } catch (Exception ignored) {}
                }
                if (uri != null) {
                    File tmp = null;
                    try {
                        tmp = new File(getCacheDir(), "vtmp_" + System.nanoTime());
                        try (InputStream in = getContentResolver().openInputStream(uri); FileOutputStream out = new FileOutputStream(tmp)) {
                            if (in != null) { byte[] b = new byte[262144]; int n; while ((n = in.read(b)) != -1) out.write(b, 0, n); }
                        }
                        if (vault.encryptImportedFile(item, tmp)) {
                            ok++;
                            if (isSaf) {
                                try { DocumentsContract.deleteDocument(getContentResolver(), uri); } catch (Exception ignored) {}
                            } else {
                                delUris.add(uri);
                            }
                        }
                    } catch (Exception ignored) {} finally { if (tmp != null) tmp.delete(); }
                }
            }
            int finalOk = ok;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (waitDlg.isShowing()) waitDlg.dismiss();
                pickedPaths.clear(); inPickerFolders = false; openPickerFolder = null; MainActivity.markLibraryDirty();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !delUris.isEmpty()) {
                    try { startIntentSenderForResult(MediaStore.createDeleteRequest(getContentResolver(), delUris).getIntentSender(), 420, null, 0, 0, 0); } catch (Exception ignored) {}
                }
                Toast.makeText(this, finalOk + " item(s) locked", Toast.LENGTH_SHORT).show();
                renderVaultView();
            });
        }).start();
    }

    private AlertDialog showWaitDialog(String title, String message) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = UiHelper.dp(this, 22);
        int padV = UiHelper.dp(this, 18);
        row.setPadding(padH, padV, padH, padV);

        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminate(true);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(UiHelper.dp(this, 28), UiHelper.dp(this, 28));
        pblp.setMarginEnd(UiHelper.dp(this, 16));
        row.addView(pb, pblp);

        TextView tv = new TextView(this);
        tv.setText(message);
        tv.setTextColor(0xFFF1F2F6);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        row.addView(tv);

        return UiHelper.showDialog(UiHelper.dialogBuilder(this)
                .setTitle(title)
                .setView(row)
                .setCancelable(false));
    }

    @Override public void onBackPressed() {
        if (unlocked && inPickerFolders) {
            if (openPickerFolder != null) { openPickerFolder = null; pickedPaths.clear(); renderVaultView(); }
            else { inPickerFolders = false; renderVaultView(); }
        } else super.onBackPressed();
    }
}
