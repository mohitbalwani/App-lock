package com.applock.local;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressLint("ViewConstructor")
final class AuthView extends LinearLayout {
    private static final String TAG = "AppLockAuth";
    private static final int INK = 0xFF202124;
    private static final int ACCENT = 0xFF285FA8;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final PasswordStore store;
    private final Runnable onSuccess;
    private final String title;
    private final List<View> keys = new ArrayList<>();
    private PinEntry entry;
    private LinearLayout indicators;
    private TextView instruction;
    private TextView error;
    private ProgressBar progress;
    private boolean busy;
    private boolean migrating;

    AuthView(Context context, boolean setup, String title, Runnable onSuccess) {
        super(context);
        this.store = new PasswordStore(context);
        this.onSuccess = onSuccess;
        this.title = title;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(24), dp(24), dp(24), dp(24));
        setBackgroundColor(Color.WHITE);
        if (!setup && !store.isPin()) showLegacyPassword();
        else showPin(setup);
    }

    private void showLegacyPassword() {
        removeAllViews();
        heading(R.string.migrate_title);
        TextView detail = text(16, 0xFF444746);
        detail.setText(R.string.migrate_help);
        LayoutParams detailParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        detailParams.setMargins(0, dp(12), 0, dp(16));
        addView(detail, detailParams);

        EditText password = new EditText(getContext());
        password.setSingleLine(true);
        password.setHint(R.string.password);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        addView(password, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        error = statusText();
        addView(error, new LayoutParams(LayoutParams.MATCH_PARENT, dp(48)));
        Button submit = new Button(getContext());
        submit.setText(R.string.continue_label);
        addView(submit, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        submit.setOnClickListener(v -> {
            if (busy) return;
            char[] entered = password.getText().toString().toCharArray();
            busy = true;
            submit.setEnabled(false);
            password.setEnabled(false);
            error.setText(null);
            worker.execute(() -> {
                PasswordStore.Result result = null;
                Exception failure = null;
                try {
                    result = store.verify(entered);
                } catch (GeneralSecurityException | IllegalArgumentException | IllegalStateException e) {
                    Log.e(TAG, "Could not verify existing password", e);
                    failure = e;
                } finally {
                    Arrays.fill(entered, '\0');
                }
                PasswordStore.Result completed = result;
                Exception problem = failure;
                post(() -> {
                    if (!isAttachedToWindow()) return;
                    busy = false;
                    submit.setEnabled(true);
                    password.setEnabled(true);
                    password.setText("");
                    if (problem != null) error.setText(R.string.password_error);
                    else if (completed == PasswordStore.Result.MATCH) {
                        InputMethodManager keyboard = (InputMethodManager)
                                getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                        keyboard.hideSoftInputFromWindow(password.getWindowToken(), 0);
                        migrating = true;
                        showPin(true);
                    } else if (completed == PasswordStore.Result.WAIT) {
                        error.setText(R.string.password_wait);
                    } else {
                        error.setText(R.string.password_incorrect);
                    }
                });
            });
        });
        password.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            submit.performClick();
            return true;
        });
    }

    private void showPin(boolean setup) {
        removeAllViews();
        keys.clear();
        entry = new PinEntry(setup);

        TextView heading = text(26, INK);
        heading.setText(setup ? getString(R.string.set_pin_title) : title);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        addView(heading, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        instruction = text(16, 0xFF444746);
        instruction.setGravity(Gravity.CENTER);
        instruction.setText(setup ? R.string.set_pin_instruction : R.string.enter_pin_instruction);
        LayoutParams instructionParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        instructionParams.setMargins(0, dp(8), 0, dp(24));
        addView(instruction, instructionParams);

        indicators = new LinearLayout(getContext());
        indicators.setGravity(Gravity.CENTER);
        indicators.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (int i = 0; i < PinEntry.LENGTH; i++) {
            View dot = new View(getContext());
            dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams dotParams = new LayoutParams(dp(12), dp(12));
            dotParams.setMargins(dp(7), 0, dp(7), 0);
            indicators.addView(dot, dotParams);
        }
        addView(indicators, new LayoutParams(LayoutParams.MATCH_PARENT, dp(24)));
        updateIndicators();

        FrameLayout status = new FrameLayout(getContext());
        error = statusText();
        error.setGravity(Gravity.CENTER);
        status.addView(error, new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        progress = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleSmall);
        progress.setVisibility(View.GONE);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER);
        status.addView(progress, progressParams);
        addView(status, new LayoutParams(LayoutParams.MATCH_PARENT, dp(44)));

        LinearLayout keypad = new LinearLayout(getContext());
        keypad.setOrientation(VERTICAL);
        int width = Math.min(dp(288), getResources().getDisplayMetrics().widthPixels - dp(48));
        addView(keypad, new LayoutParams(Math.max(dp(192), width), LayoutParams.WRAP_CONTENT));
        for (int row = 0; row < 4; row++) {
            LinearLayout line = new LinearLayout(getContext());
            keypad.addView(line, new LayoutParams(LayoutParams.MATCH_PARENT, dp(72)));
            for (int column = 0; column < 3; column++) {
                FrameLayout cell = new FrameLayout(getContext());
                line.addView(cell, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
                if (row == 3 && column == 0) continue;
                View key;
                if (row == 3 && column == 2) {
                    ImageButton backspace = new ImageButton(getContext());
                    backspace.setImageResource(R.drawable.ic_backspace);
                    backspace.setContentDescription(getString(R.string.delete_digit));
                    backspace.setPadding(dp(20), dp(20), dp(20), dp(20));
                    backspace.setOnClickListener(v -> deleteDigit());
                    key = backspace;
                } else {
                    int digit = row == 3 ? 0 : row * 3 + column + 1;
                    Button number = new Button(getContext());
                    number.setText(String.valueOf(digit));
                    number.setTextSize(24);
                    number.setTextColor(INK);
                    number.setContentDescription(getContext().getString(R.string.digit_accessibility, digit));
                    number.setOnClickListener(v -> enterDigit((char) ('0' + digit)));
                    key = number;
                }
                key.setBackground(keyBackground());
                key.setStateListAnimator(null);
                keys.add(key);
                cell.addView(key, new FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER));
            }
        }
    }

    private void enterDigit(char digit) {
        if (busy) return;
        error.setText(null);
        PinEntry.Event event = entry.add(digit);
        updateIndicators();
        if (event == PinEntry.Event.CONFIRM) {
            instruction.setText(R.string.confirm_pin_instruction);
        } else if (event == PinEntry.Event.MISMATCH) {
            instruction.setText(R.string.set_pin_instruction);
            error.setText(R.string.pin_mismatch);
        } else if (event == PinEntry.Event.SAVE || event == PinEntry.Event.VERIFY) {
            char[] pin = entry.take();
            checkPin(pin, event == PinEntry.Event.SAVE);
        }
    }

    private void deleteDigit() {
        if (busy) return;
        entry.delete();
        error.setText(null);
        updateIndicators();
    }

    private void checkPin(char[] pin, boolean setup) {
        setBusy(true);
        worker.execute(() -> {
            PasswordStore.Result result = null;
            Exception failure = null;
            try {
                if (setup) {
                    store.setPin(pin, migrating);
                    result = PasswordStore.Result.MATCH;
                } else {
                    result = store.verify(pin);
                }
            } catch (GeneralSecurityException | IllegalArgumentException | IllegalStateException e) {
                Log.e(TAG, "PIN operation failed", e);
                failure = e;
            } finally {
                Arrays.fill(pin, '\0');
            }
            PasswordStore.Result completed = result;
            Exception problem = failure;
            post(() -> {
                if (!isAttachedToWindow()) return;
                setBusy(false);
                if (problem != null) {
                    if (setup) instruction.setText(R.string.set_pin_instruction);
                    updateIndicators();
                    error.setText(R.string.pin_error);
                } else if (completed == PasswordStore.Result.MATCH) {
                    onSuccess.run();
                } else {
                    updateIndicators();
                    error.setText(completed == PasswordStore.Result.WAIT
                            ? R.string.password_wait : R.string.pin_incorrect);
                }
            });
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        for (View key : keys) key.setEnabled(!value);
        if (!value) {
            progress.setVisibility(View.GONE);
        } else {
            postDelayed(() -> {
                if (busy && isAttachedToWindow()) progress.setVisibility(View.VISIBLE);
            }, 300);
        }
    }

    private void updateIndicators() {
        for (int i = 0; i < PinEntry.LENGTH; i++) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(i < entry.count() ? ACCENT : Color.TRANSPARENT);
            dot.setStroke(dp(1), i < entry.count() ? ACCENT : 0xFF78818F);
            indicators.getChildAt(i).setBackground(dot);
        }
        indicators.setContentDescription(getResources().getQuantityString(
                R.plurals.pin_digits_entered, entry.count(), entry.count()));
    }

    private RippleDrawable keyBackground() {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFFF1F3F4);
        return new RippleDrawable(ColorStateList.valueOf(0x33285FA8), circle, null);
    }

    private TextView text(int size, int color) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private void heading(int resource) {
        TextView view = text(26, INK);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setText(resource);
        addView(view);
    }

    private TextView statusText() {
        TextView view = text(14, 0xFFB3261E);
        view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return view;
    }

    private String getString(int resource) {
        return getContext().getString(resource);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (entry != null) {
            int code = event.getKeyCode();
            int digit = code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9
                    ? code - KeyEvent.KEYCODE_0
                    : code >= KeyEvent.KEYCODE_NUMPAD_0 && code <= KeyEvent.KEYCODE_NUMPAD_9
                    ? code - KeyEvent.KEYCODE_NUMPAD_0 : -1;
            if (digit >= 0 || code == KeyEvent.KEYCODE_DEL) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (digit >= 0) enterDigit((char) ('0' + digit));
                    else deleteDigit();
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (entry != null) entry.clear();
        worker.shutdownNow();
        super.onDetachedFromWindow();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
