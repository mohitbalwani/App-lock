package com.applock.local;

import android.content.Context;
import android.annotation.SuppressLint;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SuppressLint("ViewConstructor")
final class AuthView extends LinearLayout {
    private static final String TAG = "AppLockAuth";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final EditText password;
    private final EditText confirmation;
    private final TextView error;
    private final Button submit;

    AuthView(Context context, boolean setup, String title, Runnable onSuccess) {
        super(context);
        setOrientation(VERTICAL);
        int padding = dp(24);
        setPadding(padding, padding, padding, padding);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackgroundColor(0xFFFFFFFF);

        TextView heading = new TextView(context);
        heading.setText(title);
        heading.setTextColor(0xFF202124);
        heading.setTextSize(26);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        addView(heading);

        TextView detail = new TextView(context);
        detail.setText(setup ? R.string.password_setup_help : R.string.password_unlock_help);
        detail.setTextColor(0xFF444746);
        detail.setTextSize(16);
        LayoutParams detailParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        detailParams.setMargins(0, dp(12), 0, dp(20));
        addView(detail, detailParams);

        password = field(context, R.string.password);
        addView(password);
        confirmation = setup ? field(context, R.string.confirm_password) : null;
        if (confirmation != null) addView(confirmation);

        error = new TextView(context);
        error.setTextColor(0xFFB3261E);
        error.setTextSize(14);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(error, new LayoutParams(LayoutParams.MATCH_PARENT, dp(48)));

        submit = new Button(context);
        submit.setText(setup ? R.string.save_password : R.string.unlock);
        addView(submit, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        submit.setOnClickListener(v -> submit(setup, onSuccess));
        EditText lastField = confirmation == null ? password : confirmation;
        lastField.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        lastField.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit.performClick();
                return true;
            }
            return false;
        });
    }

    private EditText field(Context context, int hint) {
        EditText field = new EditText(context);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private void submit(boolean setup, Runnable onSuccess) {
        char[] entered = password.getText().toString().toCharArray();
        if (setup && entered.length < 8) {
            Arrays.fill(entered, '\0');
            error.setText(R.string.password_too_short);
            return;
        }
        if (setup) {
            char[] confirmed = confirmation.getText().toString().toCharArray();
            boolean matches = Arrays.equals(entered, confirmed);
            Arrays.fill(confirmed, '\0');
            if (!matches) {
                Arrays.fill(entered, '\0');
                error.setText(R.string.password_mismatch);
                return;
            }
        }
        submit.setEnabled(false);
        error.setText(R.string.checking);
        worker.execute(() -> {
            PasswordStore.Result result = null;
            Exception failure = null;
            try {
                PasswordStore store = new PasswordStore(getContext());
                if (setup) {
                    store.set(entered);
                    result = PasswordStore.Result.MATCH;
                } else {
                    result = store.verify(entered);
                }
            } catch (GeneralSecurityException | IllegalArgumentException | IllegalStateException e) {
                Log.e(TAG, "Password operation failed", e);
                failure = e;
            } finally {
                Arrays.fill(entered, '\0');
            }
            PasswordStore.Result finalResult = result;
            Exception finalFailure = failure;
            post(() -> {
                if (!isAttachedToWindow()) return;
                submit.setEnabled(true);
                if (finalFailure != null) {
                    error.setText(R.string.password_error);
                } else if (finalResult == PasswordStore.Result.MATCH) {
                    password.setText("");
                    if (confirmation != null) confirmation.setText("");
                    onSuccess.run();
                } else if (finalResult == PasswordStore.Result.WAIT) {
                    error.setText(R.string.password_wait);
                } else {
                    error.setText(R.string.password_incorrect);
                    password.setText("");
                }
            });
        });
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        worker.shutdownNow();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
