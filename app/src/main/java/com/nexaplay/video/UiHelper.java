package com.nexaplay.video;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

final class UiHelper {
    private UiHelper() {}

    static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    static AlertDialog.Builder dialogBuilder(Context ctx) {
        return new AlertDialog.Builder(ctx, R.style.NexaDialogTheme);
    }

    static AlertDialog showDialog(AlertDialog.Builder b) {
        AlertDialog dlg = b.create();
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(R.drawable.bg_dialog_rounded);
            w.setGravity(Gravity.CENTER);
            int screenW = dlg.getContext().getResources().getDisplayMetrics().widthPixels;
            int screenH = dlg.getContext().getResources().getDisplayMetrics().heightPixels;
            int maxW = Math.min((int) (screenW * 0.88f), dp(dlg.getContext(), 400));
            w.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
            View decor = w.getDecorView();
            final int maxWinH = Math.round(screenH * 0.72f);
            decor.post(() -> {
                if (dlg.isShowing() && decor.getHeight() > maxWinH) {
                    w.setLayout(maxW, maxWinH);
                }
            });
            View scrollView = dlg.findViewById(androidx.appcompat.R.id.scrollView);
            if (scrollView != null) {
                capScrollHeight(scrollView, 0.52f);
            }
            TextView msgTv = dlg.findViewById(android.R.id.message);
            if (msgTv != null) {
                msgTv.setTextColor(0xFFD5D9E2);
                msgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                msgTv.setLineSpacing(dp(dlg.getContext(), 2f), 1.15f);
            }
        }
        return dlg;
    }

    static FrameLayout wrapDialogInput(Context ctx, EditText et) {
        FrameLayout wrapper = new FrameLayout(ctx);
        int hPad = dp(ctx, 20);
        int vPad = dp(ctx, 8);
        wrapper.setPadding(hPad, vPad, hPad, vPad);
        wrapper.addView(et, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrapper;
    }

    static EditText styledInput(Context ctx, String hint, @Nullable String initialText) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        if (initialText != null) {
            et.setText(initialText);
            et.setSelection(initialText.length());
        }
        et.setTextColor(0xFFF1F2F6);
        et.setHintTextColor(0xFF777B87);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        et.setBackgroundResource(R.drawable.bg_dialog_border);
        int pH = dp(ctx, 14);
        int pV = dp(ctx, 12);
        et.setPadding(pH, pV, pH, pV);
        et.setSingleLine(true);
        return et;
    }

    static void setupBottomSheet(BottomSheetDialog bs) {
        configureSheet(bs, false, -1f);
    }

    static void setupCompactPlayerSheet(BottomSheetDialog bs) {
        configureSheet(bs, true, 0.42f);
    }

    static void setupCompactPlayerSheet(BottomSheetDialog bs, float dimAmount) {
        configureSheet(bs, true, dimAmount);
    }

    static void setupNonDraggableSheet(BottomSheetDialog bs, boolean compactPlayer, boolean cancelOnOutsideTouch) {
        configureSheet(bs, compactPlayer, compactPlayer ? 0.42f : -1f);
        bs.setCancelable(cancelOnOutsideTouch);
        bs.setCanceledOnTouchOutside(cancelOnOutsideTouch);
        bs.setOnShowListener(dialog -> {
            configureSheetWindow(bs, compactPlayer, compactPlayer ? 0.42f : -1f);
            View sheet = bs.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                applySheetPresentation(sheet, compactPlayer);
                try {
                    BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                    behavior.setDraggable(false);
                    behavior.setHideable(false);
                } catch (Exception ignored) {}
            }
        });
        try {
            BottomSheetBehavior<?> behavior = bs.getBehavior();
            behavior.setDraggable(false);
            behavior.setHideable(false);
        } catch (Exception ignored) {}
    }

    private static void configureSheet(BottomSheetDialog bs, boolean compactPlayer, float dimAmount) {
        bs.setCancelable(true);
        bs.setCanceledOnTouchOutside(true);
        configureSheetWindow(bs, compactPlayer, dimAmount);
        bs.setOnShowListener(dialog -> {
            configureSheetWindow(bs, compactPlayer, dimAmount);
            View sheet = bs.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                applySheetPresentation(sheet, compactPlayer);
            }
        });
        View sheet = bs.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            applySheetPresentation(sheet, compactPlayer);
        }
        try {
            BottomSheetBehavior<?> behavior = bs.getBehavior();
            behavior.setDraggable(true);
            behavior.setHideable(true);
            behavior.setFitToContents(true);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        } catch (Exception ignored) {}
    }

    private static void configureSheetWindow(BottomSheetDialog bs, boolean compactPlayer, float dimAmount) {
        Window w = bs.getWindow();
        if (w == null) return;
        if (dimAmount >= 0f) {
            w.setDimAmount(dimAmount);
        }
        if (!compactPlayer) {
            WindowCompat.setDecorFitsSystemWindows(w, false);
            w.setNavigationBarColor(Color.TRANSPARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                w.setNavigationBarContrastEnforced(false);
            }
            WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(w, w.getDecorView());
            if (controller != null) {
                controller.setAppearanceLightNavigationBars(false);
            }
            View container = bs.findViewById(com.google.android.material.R.id.container);
            if (container != null) container.setFitsSystemWindows(false);
            View coordinator = bs.findViewById(com.google.android.material.R.id.coordinator);
            if (coordinator != null) coordinator.setFitsSystemWindows(false);
        }
    }

    private static void applySheetPresentation(View sheet, boolean compactPlayer) {
        if (compactPlayer) {
            sheet.setBackgroundColor(Color.TRANSPARENT);
            sheet.setClipToOutline(false);
        } else {
            sheet.setBackgroundResource(R.drawable.bg_sheet_dark);
            sheet.setClipToOutline(true);
        }
        Context ctx = sheet.getContext();
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        boolean landscape = screenW > screenH;

        int targetW;
        if (compactPlayer) {
            targetW = landscape
                    ? Math.min(Math.round(screenW * 0.85f), dp(ctx, 410))
                    : ViewGroup.LayoutParams.MATCH_PARENT;
        } else {
            targetW = landscape
                    ? Math.min(Math.round(screenW * 0.72f), dp(ctx, 480))
                    : ViewGroup.LayoutParams.MATCH_PARENT;
        }

        ViewGroup.LayoutParams rawLp = sheet.getLayoutParams();
        if (rawLp != null) {
            rawLp.width = targetW;
            if (rawLp instanceof androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams) {
                ((androidx.coordinatorlayout.widget.CoordinatorLayout.LayoutParams) rawLp).gravity =
                        Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            } else if (rawLp instanceof FrameLayout.LayoutParams) {
                ((FrameLayout.LayoutParams) rawLp).gravity =
                        Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            }
            sheet.setLayoutParams(rawLp);
        }

        ViewCompat.setOnApplyWindowInsetsListener(sheet, (v, insets) -> {
            int navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), navBottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(sheet);

        try {
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
            behavior.setDraggable(true);
            behavior.setHideable(true);
            behavior.setFitToContents(true);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        } catch (Exception ignored) {}
        sheet.requestLayout();
    }

    static void capScrollHeight(View scrollView, float maxScreenFraction) {
        if (scrollView == null) return;
        if (scrollView instanceof MaxHeightScrollView) {
            ((MaxHeightScrollView) scrollView).setMaxHeightFraction(maxScreenFraction);
            return;
        }
        int screenH = scrollView.getResources().getDisplayMetrics().heightPixels;
        int maxH = Math.round(screenH * maxScreenFraction);
        scrollView.post(() -> {
            if (scrollView.getHeight() > maxH) {
                ViewGroup.LayoutParams lp = scrollView.getLayoutParams();
                lp.height = maxH;
                scrollView.setLayoutParams(lp);
            }
        });
    }

    static PopupMenu popupMenu(Context ctx, View anchor) {
        Context themed = new ContextThemeWrapper(ctx, R.style.NexaPopupOverlay);
        return new PopupMenu(themed, anchor);
    }

    static void addSheetRow(Context ctx, LinearLayout parent, BottomSheetDialog bs, int iconRes,
                            String label, @Nullable String valueBadge, boolean danger, Runnable action) {
        addSheetRowInternal(ctx, parent, bs, iconRes, label, valueBadge, danger, false, action);
    }

    static void addCompactSheetRow(Context ctx, LinearLayout parent, BottomSheetDialog bs, int iconRes,
                                   String label, @Nullable String valueBadge, boolean danger, Runnable action) {
        addSheetRowInternal(ctx, parent, bs, iconRes, label, valueBadge, danger, true, action);
    }

    private static void addSheetRowInternal(Context ctx, LinearLayout parent, BottomSheetDialog bs, int iconRes,
                                            String label, @Nullable String valueBadge, boolean danger,
                                            boolean compact, Runnable action) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ctx, compact ? 44 : 52));
        int pH = dp(ctx, compact ? 6 : 8);
        int pV = dp(ctx, compact ? 6 : 8);
        row.setPadding(pH, pV, pH, pV);

        TypedValue tvAttr = new TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tvAttr, true);
        row.setBackgroundResource(tvAttr.resourceId);

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(danger ? 0xFFFF453A : 0xFFEAEDF3));
        int iconSize = dp(ctx, compact ? 18 : 20);
        row.addView(iv, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(danger ? 0xFFFF453A : 0xFFF4F6FA);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 13f : 14f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMargins(dp(ctx, compact ? 11 : 12), 0, dp(ctx, 8), 0);
        row.addView(tv, tlp);

        if (valueBadge != null && !valueBadge.isEmpty()) {
            TextView tvVal = new TextView(ctx);
            tvVal.setText(valueBadge);
            tvVal.setTextColor(0xFFFF5436);
            tvVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 11.5f : 12f);
            tvVal.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(tvVal);
        }

        row.setOnClickListener(v -> {
            bs.dismiss();
            action.run();
        });
        parent.addView(row);
    }

    static TextView makeSheetActionBtn(Context ctx, String label, boolean bold, int bgColor,
                                       @Nullable View.OnClickListener listener) {
        TextView btn = new TextView(ctx);
        btn.setText(label);
        double lum = (0.299 * Color.red(bgColor) + 0.587 * Color.green(bgColor) + 0.114 * Color.blue(bgColor)) / 255.0;
        btn.setTextColor(lum > 0.58 ? 0xFF090A0D : 0xFFFFFFFF);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        if (bold) btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(ctx, 14));
        btn.setBackground(bg);
        if (listener != null) btn.setOnClickListener(listener);
        return btn;
    }
}
