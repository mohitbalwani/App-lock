package com.applock.local;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * Full-screen lock UI: the PIN prompt plus the ways to leave it without a PIN.
 *
 * <p>Observer pattern: exits are reported through {@link Listener} because only the accessibility
 * service can go Home or open notifications, and it must decide when removing the lock is safe.
 */
@SuppressLint("ViewConstructor")
final class LockScreenView extends ScrollView {
    interface Listener {
        void onClose();

        void onOpenNotifications();
    }

    private static final int EDGE_DP = 48;
    private static final int SWIPE_DP = 48;
    private final Listener listener;
    private final SwipeDownDetector swipe;
    private boolean swallowGesture;

    LockScreenView(Context context, Runnable onUnlocked, Listener listener) {
        super(context);
        this.listener = listener;
        swipe = new SwipeDownDetector(dp(EDGE_DP), dp(SWIPE_DP));
        setFillViewport(true);
        setBackgroundColor(Color.WHITE);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        // The window extends under the status bar, so keep the buttons clear of it.
        content.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout actions = new LinearLayout(context);
        actions.setPadding(dp(8), dp(8), dp(8), 0);
        content.addView(actions, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        actions.addView(action(R.string.close_lock, listener::onClose));
        actions.addView(new View(context), new LinearLayout.LayoutParams(0, 1, 1));
        actions.addView(action(R.string.open_notifications, listener::onOpenNotifications));

        content.addView(new AuthView(context, false, context.getString(R.string.app_locked), onUnlocked),
                new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 1));
    }

    private Button action(int label, Runnable onClick) {
        Button button = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTextColor(0xFF285FA8);
        button.setMinHeight(dp(48));
        button.setOnClickListener(v -> onClick.run());
        return button;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) listener.onClose();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    /**
     * The overlay is drawn above the status bar and receives its touches, so the system never sees
     * the usual notification swipe. Recognise it here, before the buttons or scrolling consume it.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            swallowGesture = false;
            swipe.down(event.getX(), event.getY());
        } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
            swipe.cancel();
        } else if (action == MotionEvent.ACTION_MOVE && swipe.move(event.getX(), event.getY())) {
            swallowGesture = true;
            // Release any pressed child so the swipe does not also count as a tap.
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            listener.onOpenNotifications();
        }
        return swallowGesture || super.dispatchTouchEvent(event);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
