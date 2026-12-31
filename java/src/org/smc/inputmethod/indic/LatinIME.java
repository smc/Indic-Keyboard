/*
 * Copyright (C) 2008 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.smc.inputmethod.indic;

import android.Manifest.permission;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipDescription;
import android.content.Context;
import android.content.DialogInterface;
import android.content.DialogInterface.OnClickListener;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Debug;
import android.os.IBinder;
import android.os.Message;
import android.preference.PreferenceManager;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.PrintWriterPrinter;
import android.util.Printer;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.ViewGroup.LayoutParams;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InlineSuggestionsRequest;
import android.view.inputmethod.InlineSuggestionsResponse;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;

import androidx.annotation.RequiresApi;
import androidx.core.view.inputmethod.EditorInfoCompat;
import androidx.core.view.inputmethod.InputConnectionCompat;
import androidx.core.view.inputmethod.InputContentInfoCompat;

import com.android.inputmethod.accessibility.AccessibilityUtils;
import com.android.inputmethod.annotations.UsedForTesting;
import com.android.inputmethod.compat.EditorInfoCompatUtils;
import com.android.inputmethod.compat.PreferenceManagerCompat;
import com.android.inputmethod.compat.UserManagerCompatUtils;
import com.android.inputmethod.compat.ViewOutlineProviderCompatUtils;
import com.android.inputmethod.compat.ViewOutlineProviderCompatUtils.InsetsUpdater;
import com.android.inputmethod.dictionarypack.DictionaryPackConstants;
import com.android.inputmethod.event.Event;
import com.android.inputmethod.event.HardwareEventDecoder;
import com.android.inputmethod.event.HardwareKeyboardEventDecoder;
import com.android.inputmethod.event.InputTransaction;
import com.android.inputmethod.keyboard.HardwareInscriptMap;
import com.android.inputmethod.keyboard.Keyboard;
import com.android.inputmethod.keyboard.KeyboardActionListener;
import com.android.inputmethod.keyboard.KeyboardId;
import com.android.inputmethod.keyboard.KeyboardSwitcher;
import com.android.inputmethod.keyboard.KeyboardTheme;
import com.android.inputmethod.keyboard.clipboard.ClipboardHistoryView;
import com.android.inputmethod.keyboard.emoji.EmojiSearchController;
import com.android.inputmethod.keyboard.MainKeyboardView;
import com.android.inputmethod.latin.AudioAndHapticFeedbackManager;
import com.android.inputmethod.latin.DictionaryDumpBroadcastReceiver;
import com.android.inputmethod.latin.DictionaryFacilitator;
import com.android.inputmethod.latin.DictionaryFacilitatorProvider;
import com.android.inputmethod.latin.InputAttributes;
import com.android.inputmethod.latin.LastComposedWord;
import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.RichInputConnection;
import com.android.inputmethod.latin.RichInputMethodManager;
import com.android.inputmethod.latin.Suggest;
import com.android.inputmethod.latin.Suggest.OnGetSuggestedWordsCallback;
import com.android.inputmethod.latin.SuggestedWords;
import com.android.inputmethod.latin.SuggestedWords.SuggestedWordInfo;
import com.android.inputmethod.latin.common.Constants;
import com.android.inputmethod.latin.common.CoordinateUtils;
import com.android.inputmethod.latin.common.InputPointers;
import com.android.inputmethod.latin.define.DebugFlags;
import com.android.inputmethod.latin.permissions.PermissionsManager;
import com.android.inputmethod.latin.touchinputconsumer.GestureConsumer;
import com.android.inputmethod.latin.utils.ApplicationUtils;
import com.android.inputmethod.latin.utils.DialogUtils;
import com.android.inputmethod.latin.utils.ImportantNoticeUtils;
import com.android.inputmethod.latin.utils.IntentUtils;
import com.android.inputmethod.latin.utils.JniUtils;
import com.android.inputmethod.latin.utils.KeyboardLanguages;
import com.android.inputmethod.latin.utils.LeakGuardHandlerWrapper;
import com.android.inputmethod.latin.utils.ResourceUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.android.inputmethod.latin.utils.StatsUtils;
import com.android.inputmethod.latin.utils.StatsUtilsManager;
import com.android.inputmethod.latin.utils.SubtypeLocaleUtils;
import com.android.inputmethod.latin.utils.ViewLayoutUtils;

import org.smc.inputmethod.indic.clipboard.ClipboardHistoryEntry;
import org.smc.inputmethod.indic.clipboard.ClipboardHistoryManager;
import org.smc.inputmethod.indic.inputlogic.InputLogic;
import org.smc.inputmethod.indic.personalization.PersonalizationHelper;
import org.smc.inputmethod.indic.settings.Settings;
import org.smc.inputmethod.indic.settings.LanguageSettingsFragment;
import org.smc.inputmethod.indic.settings.SettingsActivity;
import org.smc.inputmethod.indic.settings.ThemeSettingsFragment;
import org.smc.inputmethod.indic.settings.SettingsValues;
import org.smc.inputmethod.indic.languagepack.VoiceDownloads;
import org.smc.inputmethod.indic.suggestions.SuggestionStripView;
import org.smc.inputmethod.indic.suggestions.SuggestionStripViewAccessor;
import org.smc.inputmethod.indic.languagepack.LanguagePackDownloadManager;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import javax.annotation.Nonnull;

import static com.android.inputmethod.latin.common.Constants.ImeOption.FORCE_ASCII;
import static com.android.inputmethod.latin.common.Constants.ImeOption.NO_MICROPHONE;
import static com.android.inputmethod.latin.common.Constants.ImeOption.NO_MICROPHONE_COMPAT;

/**
 * Input method implementation for Qwerty'ish keyboard.
 */
public class LatinIME extends InputMethodService implements KeyboardActionListener,
        SuggestionStripView.Listener, SuggestionStripViewAccessor,
        DictionaryFacilitator.DictionaryInitializationListener,
        ClipboardHistoryView.OnClipboardEntryClickedListener,
        PermissionsManager.PermissionsResultCallback {
    static final String TAG = LatinIME.class.getSimpleName();
    private static final boolean TRACE = false;

    private static final int PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT = 2;
    private static final int PENDING_IMS_CALLBACK_DURATION_MILLIS = 800;
    static final long DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS = TimeUnit.SECONDS.toMillis(2);
    static final long DELAY_DEALLOCATE_MEMORY_MILLIS = TimeUnit.SECONDS.toMillis(10);

    /**
     * A broadcast intent action to hide the software keyboard.
     */
    static final String ACTION_HIDE_SOFT_INPUT =
            "com.android.inputmethod.latin.HIDE_SOFT_INPUT";

    /**
     * A custom permission for external apps to send {@link #ACTION_HIDE_SOFT_INPUT}.
     */
    static final String PERMISSION_HIDE_SOFT_INPUT =
            "com.android.inputmethod.latin.HIDE_SOFT_INPUT";

    /**
     * The name of the scheme used by the Package Manager to warn of a new package installation,
     * replacement or removal.
     */
    private static final String SCHEME_PACKAGE = "package";
    private static final String TRANSLITERATION_METHOD = "TransliterationMethod";

    final Settings mSettings;
    private final DictionaryFacilitator mDictionaryFacilitator =
            DictionaryFacilitatorProvider.getDictionaryFacilitator(
                    false /* isNeededForSpellChecking */);
    final InputLogic mInputLogic = new InputLogic(this /* LatinIME */,
            this /* SuggestionStripViewAccessor */, mDictionaryFacilitator);
    // We expect to have only one decoder in almost all cases, hence the default capacity of 1.
    // If it turns out we need several, it will get grown seamlessly.
    final SparseArray<HardwareEventDecoder> mHardwareEventDecoders = new SparseArray<>(1);

    // TODO: Move these {@link View}s to {@link KeyboardSwitcher}.
    private View mInputView;
    private InsetsUpdater mInsetsUpdater;
    private SuggestionStripView mSuggestionStripView;
    private EmojiSearchController mEmojiSearchController;
    private View mEmojiSearchBar;
    private View mEmojiSuggestionStrip;

    private Context mDisplayContext;

    private RichInputMethodManager mRichImm;
    private ClipboardHistoryManager mClipboardHistoryManager;
    @UsedForTesting final KeyboardSwitcher mKeyboardSwitcher;
    private final SubtypeState mSubtypeState = new SubtypeState();
    private EmojiAltPhysicalKeyDetector mEmojiAltPhysicalKeyDetector;
    private HardwareInscriptMap mHardwareInscriptMap;
    private StatsUtilsManager mStatsUtilsManager;
    // Working variable for {@link #startShowingInputView()} and
    // {@link #onEvaluateInputViewShown()}.
    private boolean mIsExecutingStartShowingInputView;

    // Object for reacting to adding/removing a dictionary pack.
    private final BroadcastReceiver mDictionaryPackInstallReceiver =
            new DictionaryPackInstallBroadcastReceiver(this);

    private final BroadcastReceiver mDictionaryDumpBroadcastReceiver =
            new DictionaryDumpBroadcastReceiver(this);

    final static class HideSoftInputReceiver extends BroadcastReceiver {
        private final InputMethodService mIms;

        public HideSoftInputReceiver(InputMethodService ims) {
            mIms = ims;
        }

        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            if (ACTION_HIDE_SOFT_INPUT.equals(action)) {
                mIms.requestHideSelf(0 /* flags */);
            } else {
                Log.e(TAG, "Unexpected intent " + intent);
            }
        }
    }
    final HideSoftInputReceiver mHideSoftInputReceiver = new HideSoftInputReceiver(this);

    private Dialog mOptionsDialog;
    private Dialog mVoicePrompt;

    private final boolean mIsHardwareAcceleratedDrawingEnabled;

    private GestureConsumer mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;

    public final UIHandler mHandler = new UIHandler(this);

    public static final class UIHandler extends LeakGuardHandlerWrapper<LatinIME> {
        private static final int MSG_UPDATE_SHIFT_STATE = 0;
        private static final int MSG_PENDING_IMS_CALLBACK = 1;
        private static final int MSG_UPDATE_SUGGESTION_STRIP = 2;
        private static final int MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP = 3;
        private static final int MSG_RESUME_SUGGESTIONS = 4;
        private static final int MSG_REOPEN_DICTIONARIES = 5;
        private static final int MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED = 6;
        private static final int MSG_RESET_CACHES = 7;
        private static final int MSG_WAIT_FOR_DICTIONARY_LOAD = 8;
        private static final int MSG_DEALLOCATE_MEMORY = 9;
        private static final int MSG_RESUME_SUGGESTIONS_FOR_START_INPUT = 10;
        private static final int MSG_SWITCH_LANGUAGE_AUTOMATICALLY = 11;
        // Update this when adding new messages
        private static final int MSG_LAST = MSG_SWITCH_LANGUAGE_AUTOMATICALLY;

        private static final int ARG1_NOT_GESTURE_INPUT = 0;
        private static final int ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT = 1;
        private static final int ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT = 2;
        private static final int ARG2_UNUSED = 0;
        private static final int ARG1_TRUE = 1;

        private int mDelayInMillisecondsToUpdateSuggestions;
        private int mDelayInMillisecondsToUpdateShiftState;

        public UIHandler(@Nonnull final LatinIME ownerInstance) {
            super(ownerInstance);
        }

        public void onCreate() {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            final Resources res = latinIme.getResources();
            mDelayInMillisecondsToUpdateSuggestions = res.getInteger(
                    R.integer.config_delay_in_milliseconds_to_update_suggestions);
            mDelayInMillisecondsToUpdateShiftState = res.getInteger(
                    R.integer.config_delay_in_milliseconds_to_update_shift_state);
        }

        @Override
        public void handleMessage(final Message msg) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            final KeyboardSwitcher switcher = latinIme.mKeyboardSwitcher;
            switch (msg.what) {
            case MSG_UPDATE_SUGGESTION_STRIP:
                cancelUpdateSuggestionStrip();
                latinIme.mInputLogic.performUpdateSuggestionStripSync(
                        latinIme.mSettings.getCurrent(), msg.arg1 /* inputStyle */);
                break;
            case MSG_UPDATE_SHIFT_STATE:
                switcher.requestUpdatingShiftState(latinIme.getCurrentAutoCapsState(),
                        latinIme.getCurrentRecapitalizeState());
                break;
            case MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP:
                if (msg.arg1 == ARG1_NOT_GESTURE_INPUT) {
                    final SuggestedWords suggestedWords = (SuggestedWords) msg.obj;
                    latinIme.showSuggestionStrip(suggestedWords);
                } else {
                    latinIme.showGesturePreviewAndSuggestionStrip((SuggestedWords) msg.obj,
                            msg.arg1 == ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT);
                }
                break;
            case MSG_RESUME_SUGGESTIONS:
                latinIme.mInputLogic.restartSuggestionsOnWordTouchedByCursor(
                        latinIme.mSettings.getCurrent(), false /* forStartInput */,
                        latinIme.mKeyboardSwitcher.getCurrentKeyboardScriptId());
                break;
            case MSG_RESUME_SUGGESTIONS_FOR_START_INPUT:
                latinIme.mInputLogic.restartSuggestionsOnWordTouchedByCursor(
                        latinIme.mSettings.getCurrent(), true /* forStartInput */,
                        latinIme.mKeyboardSwitcher.getCurrentKeyboardScriptId());
                break;
            case MSG_REOPEN_DICTIONARIES:
                // We need to re-evaluate the currently composing word in case the script has
                // changed.
                postWaitForDictionaryLoad();
                latinIme.resetDictionaryFacilitatorIfNecessary();
                break;
            case MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED:
                final SuggestedWords suggestedWords = (SuggestedWords) msg.obj;
                latinIme.mInputLogic.onUpdateTailBatchInputCompleted(
                        latinIme.mSettings.getCurrent(),
                        suggestedWords, latinIme.mKeyboardSwitcher);
                latinIme.onTailBatchInputResultShown(suggestedWords);
                break;
            case MSG_RESET_CACHES:
                final SettingsValues settingsValues = latinIme.mSettings.getCurrent();
                if (latinIme.mInputLogic.retryResetCachesAndReturnSuccess(
                        msg.arg1 == ARG1_TRUE /* tryResumeSuggestions */,
                        msg.arg2 /* remainingTries */, this /* handler */)) {
                    // If we were able to reset the caches, then we can reload the keyboard.
                    // Otherwise, we'll do it when we can.
                    latinIme.mKeyboardSwitcher.loadKeyboard(latinIme.getCurrentInputEditorInfo(),
                            settingsValues, latinIme.getCurrentAutoCapsState(),
                            latinIme.getCurrentRecapitalizeState());
                }
                break;
            case MSG_WAIT_FOR_DICTIONARY_LOAD:
                Log.i(TAG, "Timeout waiting for dictionary load");
                break;
            case MSG_DEALLOCATE_MEMORY:
                latinIme.deallocateMemory();
                break;
            case MSG_SWITCH_LANGUAGE_AUTOMATICALLY:
                latinIme.switchLanguage((InputMethodSubtype)msg.obj);
                break;
            }
        }

        public void postUpdateSuggestionStrip(final int inputStyle) {
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SUGGESTION_STRIP, inputStyle,
                    0 /* ignored */), mDelayInMillisecondsToUpdateSuggestions);
        }

        public void postReopenDictionaries() {
            sendMessage(obtainMessage(MSG_REOPEN_DICTIONARIES));
        }

        private void postResumeSuggestionsInternal(final boolean shouldDelay,
                final boolean forStartInput) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            if (!latinIme.mSettings.getCurrent().isSuggestionsEnabledPerUserSettings()) {
                return;
            }
            removeMessages(MSG_RESUME_SUGGESTIONS);
            removeMessages(MSG_RESUME_SUGGESTIONS_FOR_START_INPUT);
            final int message = forStartInput ? MSG_RESUME_SUGGESTIONS_FOR_START_INPUT
                    : MSG_RESUME_SUGGESTIONS;
            if (shouldDelay) {
                sendMessageDelayed(obtainMessage(message),
                        mDelayInMillisecondsToUpdateSuggestions);
            } else {
                sendMessage(obtainMessage(message));
            }
        }

        public void postResumeSuggestions(final boolean shouldDelay) {
            postResumeSuggestionsInternal(shouldDelay, false /* forStartInput */);
        }

        public void postResumeSuggestionsForStartInput(final boolean shouldDelay) {
            postResumeSuggestionsInternal(shouldDelay, true /* forStartInput */);
        }

        public void postResetCaches(final boolean tryResumeSuggestions, final int remainingTries) {
            removeMessages(MSG_RESET_CACHES);
            sendMessage(obtainMessage(MSG_RESET_CACHES, tryResumeSuggestions ? 1 : 0,
                    remainingTries, null));
        }

        public void postWaitForDictionaryLoad() {
            sendMessageDelayed(obtainMessage(MSG_WAIT_FOR_DICTIONARY_LOAD),
                    DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS);
        }

        public void cancelWaitForDictionaryLoad() {
            removeMessages(MSG_WAIT_FOR_DICTIONARY_LOAD);
        }

        public boolean hasPendingWaitForDictionaryLoad() {
            return hasMessages(MSG_WAIT_FOR_DICTIONARY_LOAD);
        }

        public void cancelUpdateSuggestionStrip() {
            removeMessages(MSG_UPDATE_SUGGESTION_STRIP);
        }

        public boolean hasPendingUpdateSuggestions() {
            return hasMessages(MSG_UPDATE_SUGGESTION_STRIP);
        }

        public boolean hasPendingReopenDictionaries() {
            return hasMessages(MSG_REOPEN_DICTIONARIES);
        }

        public void postUpdateShiftState() {
            removeMessages(MSG_UPDATE_SHIFT_STATE);
            sendMessageDelayed(obtainMessage(MSG_UPDATE_SHIFT_STATE),
                    mDelayInMillisecondsToUpdateShiftState);
        }

        public void postDeallocateMemory() {
            sendMessageDelayed(obtainMessage(MSG_DEALLOCATE_MEMORY),
                    DELAY_DEALLOCATE_MEMORY_MILLIS);
        }

        public void cancelDeallocateMemory() {
            removeMessages(MSG_DEALLOCATE_MEMORY);
        }

        public boolean hasPendingDeallocateMemory() {
            return hasMessages(MSG_DEALLOCATE_MEMORY);
        }

        @UsedForTesting
        public void removeAllMessages() {
            for (int i = 0; i <= MSG_LAST; ++i) {
                removeMessages(i);
            }
        }

        public void showGesturePreviewAndSuggestionStrip(final SuggestedWords suggestedWords,
                final boolean dismissGestureFloatingPreviewText) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP);
            final int arg1 = dismissGestureFloatingPreviewText
                    ? ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT
                    : ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT;
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP, arg1,
                    ARG2_UNUSED, suggestedWords).sendToTarget();
        }

        public void showSuggestionStrip(final SuggestedWords suggestedWords) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP);
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SUGGESTION_STRIP,
                    ARG1_NOT_GESTURE_INPUT, ARG2_UNUSED, suggestedWords).sendToTarget();
        }

        public void showTailBatchInputResult(final SuggestedWords suggestedWords) {
            obtainMessage(MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED, suggestedWords).sendToTarget();
        }

        public void postSwitchLanguage(final InputMethodSubtype subtype) {
            obtainMessage(MSG_SWITCH_LANGUAGE_AUTOMATICALLY, subtype).sendToTarget();
        }

        // Working variables for the following methods.
        private boolean mIsOrientationChanging;
        private boolean mPendingSuccessiveImsCallback;
        private boolean mHasPendingStartInput;
        private boolean mHasPendingFinishInputView;
        private boolean mHasPendingFinishInput;
        private EditorInfo mAppliedEditorInfo;

        public void startOrientationChanging() {
            removeMessages(MSG_PENDING_IMS_CALLBACK);
            resetPendingImsCallback();
            mIsOrientationChanging = true;
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            if (latinIme.isInputViewShown()) {
                latinIme.mKeyboardSwitcher.saveKeyboardState();
            }
        }

        private void resetPendingImsCallback() {
            mHasPendingFinishInputView = false;
            mHasPendingFinishInput = false;
            mHasPendingStartInput = false;
        }

        private void executePendingImsCallback(final LatinIME latinIme, final EditorInfo editorInfo,
                boolean restarting) {
            if (mHasPendingFinishInputView) {
                latinIme.onFinishInputViewInternal(mHasPendingFinishInput);
            }
            if (mHasPendingFinishInput) {
                latinIme.onFinishInputInternal();
            }
            if (mHasPendingStartInput) {
                latinIme.onStartInputInternal(editorInfo, restarting);
            }
            resetPendingImsCallback();
        }

        public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the second onStartInput after orientation changed.
                mHasPendingStartInput = true;
            } else {
                if (mIsOrientationChanging && restarting) {
                    // This is the first onStartInput after orientation changed.
                    mIsOrientationChanging = false;
                    mPendingSuccessiveImsCallback = true;
                }
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting);
                    latinIme.onStartInputInternal(editorInfo, restarting);
                }
            }
        }

        public void onStartInputView(final EditorInfo editorInfo, final boolean restarting) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)
                    && KeyboardId.equivalentEditorInfoForKeyboard(editorInfo, mAppliedEditorInfo)) {
                // Typically this is the second onStartInputView after orientation changed.
                resetPendingImsCallback();
            } else {
                if (mPendingSuccessiveImsCallback) {
                    // This is the first onStartInputView after orientation changed.
                    mPendingSuccessiveImsCallback = false;
                    resetPendingImsCallback();
                    sendMessageDelayed(obtainMessage(MSG_PENDING_IMS_CALLBACK),
                            PENDING_IMS_CALLBACK_DURATION_MILLIS);
                }
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, editorInfo, restarting);
                    latinIme.onStartInputViewInternal(editorInfo, restarting);
                    mAppliedEditorInfo = editorInfo;
                }
                cancelDeallocateMemory();
            }
        }

        public void onFinishInputView(final boolean finishingInput) {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the first onFinishInputView after orientation changed.
                mHasPendingFinishInputView = true;
            } else {
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    latinIme.onFinishInputViewInternal(finishingInput);
                    mAppliedEditorInfo = null;
                }
                if (!hasPendingDeallocateMemory()) {
                    postDeallocateMemory();
                }
            }
        }

        public void onFinishInput() {
            if (hasMessages(MSG_PENDING_IMS_CALLBACK)) {
                // Typically this is the first onFinishInput after orientation changed.
                mHasPendingFinishInput = true;
            } else {
                final LatinIME latinIme = getOwnerInstance();
                if (latinIme != null) {
                    executePendingImsCallback(latinIme, null, false);
                    latinIme.onFinishInputInternal();
                }
            }
        }
    }

    static final class SubtypeState {
        private InputMethodSubtype mLastActiveSubtype;
        private boolean mCurrentSubtypeHasBeenUsed;

        public void setCurrentSubtypeHasBeenUsed() {
            mCurrentSubtypeHasBeenUsed = true;
        }

        public void switchSubtype(final IBinder token, final RichInputMethodManager richImm) {
            final InputMethodSubtype currentSubtype = richImm.getInputMethodManager()
                    .getCurrentInputMethodSubtype();
            final InputMethodSubtype lastActiveSubtype = mLastActiveSubtype;
            final boolean currentSubtypeHasBeenUsed = mCurrentSubtypeHasBeenUsed;
            if (currentSubtypeHasBeenUsed) {
                mLastActiveSubtype = currentSubtype;
                mCurrentSubtypeHasBeenUsed = false;
            }
            if (currentSubtypeHasBeenUsed
                    && richImm.checkIfSubtypeBelongsToThisImeAndEnabled(lastActiveSubtype)
                    && !currentSubtype.equals(lastActiveSubtype)) {
                richImm.setInputMethodAndSubtype(token, lastActiveSubtype);
                return;
            }
            richImm.switchToNextSubtypeInThisIme(token);
        }
    }

    // Loading the native library eagerly to avoid unexpected UnsatisfiedLinkError at the initial
    // JNI call as much as possible.
    static {
        JniUtils.loadNativeLibrary();
    }

    public LatinIME() {
        super();
        mSettings = Settings.getInstance();
        mKeyboardSwitcher = KeyboardSwitcher.getInstance();
        mStatsUtilsManager = StatsUtilsManager.getInstance();
        // Hardware accelerated drawing is always enabled since API 21.
        mIsHardwareAcceleratedDrawingEnabled = true;
    }

    private boolean mLanguagePacksDeferred;

    /**
     * Make sure every already-enabled language has its downloadable pack (dictionary, and varnam
     * data where applicable). New users get packs via onboarding and the per-language settings
     * auto-download; this covers users upgrading from a build that bundled the dictionaries.
     * The manager no-ops once it has run for this app version or when nothing is missing.
     */
    private void ensureLanguagePacksForEnabledSubtypes() {
        if (UserManagerCompatUtils.getUserLockState(this)
                == UserManagerCompatUtils.LOCK_STATE_LOCKED) {
            mLanguagePacksDeferred = true;
            return;
        }
        mLanguagePacksDeferred = false;
        final List<String> langCodes = new ArrayList<>();
        for (final InputMethodSubtype subtype : mRichImm.getMyEnabledInputMethodSubtypeList(true)) {
            final String code = SubtypeLocaleUtils.getSubtypeLocale(subtype).getLanguage();
            if (!code.isEmpty() && !langCodes.contains(code)) {
                langCodes.add(code);
            }
        }
        if (langCodes.isEmpty()) {
            return;
        }
        int versionCode = 0;
        try {
            versionCode = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (final PackageManager.NameNotFoundException e) {
            // Leave at 0; the migration still runs once.
        }
        new LanguagePackDownloadManager(this)
                .downloadMissingForEnabledLanguages(versionCode, langCodes);
    }

    private void migrateToMaterialThemeOnUpgrade() {
        final SharedPreferences prefs = PreferenceManagerCompat.getDeviceSharedPreferences(this);
        if (prefs.getBoolean(Settings.PREF_DID_MD3_MIGRATION, false)) {
            return;
        }
        boolean isUpgrade = false;
        try {
            final PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            isUpgrade = info.lastUpdateTime > info.firstInstallTime;
        } catch (final PackageManager.NameNotFoundException e) {
            // Treat as a fresh install: leave the default theme untouched.
        }
        if (isUpgrade) {
            KeyboardTheme.saveKeyboardThemeId(KeyboardTheme.THEME_ID_MD3_DYNAMIC, prefs);
        }
        prefs.edit().putBoolean(Settings.PREF_DID_MD3_MIGRATION, true).apply();
    }

    @Override
    public void onCreate() {
        Settings.init(this);
        DebugFlags.init(PreferenceManagerCompat.getDeviceSharedPreferences(this));
        migrateToMaterialThemeOnUpgrade();
        RichInputMethodManager.init(this);
        mRichImm = RichInputMethodManager.getInstance();
        mDisplayContext = getDisplayContext();
        KeyboardSwitcher.init(this);
        AudioAndHapticFeedbackManager.init(this);
        AccessibilityUtils.init(this);
        mStatsUtilsManager.onCreate(this /* context */, mDictionaryFacilitator);
        mClipboardHistoryManager = ClipboardHistoryManager.init(this);
        mClipboardHistoryManager.startListening();
        checkForTransliteration();
        super.onCreate();

        mHandler.onCreate();

        // TODO: Resolve mutual dependencies of {@link #loadSettings()} and
        // {@link #resetDictionaryFacilitatorIfNecessary()}.
        loadSettings();
        resetDictionaryFacilitatorIfNecessary();
        ensureLanguagePacksForEnabledSubtypes();

        // Register to receive ringer mode change.
        final IntentFilter filter = new IntentFilter();
        filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        registerReceiver(mRingerModeChangeReceiver, filter);

        // Register to receive installation and removal of a dictionary pack.
        final IntentFilter packageFilter = new IntentFilter();
        packageFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        packageFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        packageFilter.addDataScheme(SCHEME_PACKAGE);
        registerReceiver(mDictionaryPackInstallReceiver, packageFilter);

        final IntentFilter newDictFilter = new IntentFilter();
        newDictFilter.addAction(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mDictionaryPackInstallReceiver, newDictFilter,
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mDictionaryPackInstallReceiver, newDictFilter);
        }

        final IntentFilter dictDumpFilter = new IntentFilter();
        dictDumpFilter.addAction(DictionaryDumpBroadcastReceiver.DICTIONARY_DUMP_INTENT_ACTION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mDictionaryDumpBroadcastReceiver, dictDumpFilter,
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mDictionaryDumpBroadcastReceiver, dictDumpFilter);
        }

        final IntentFilter hideSoftInputFilter = new IntentFilter();
        hideSoftInputFilter.addAction(ACTION_HIDE_SOFT_INPUT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mHideSoftInputReceiver, hideSoftInputFilter,
                    PERMISSION_HIDE_SOFT_INPUT, null /* scheduler */, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(mHideSoftInputReceiver, hideSoftInputFilter,
                    PERMISSION_HIDE_SOFT_INPUT, null /* scheduler */);
        }

        StatsUtils.onCreate(mSettings.getCurrent(), mRichImm);
    }

    private boolean checkForTransliteration() {
        Locale locale = mRichImm.getCurrentSubtypeLocale();

        if (!locale.getLanguage().equals("en")) {
            mInputLogic.setIndic(true);
        } else {
            mInputLogic.setIndic(false);
        }

        InputMethodSubtype currentSubtype = mRichImm.getCurrentSubtype().getRawSubtype();
        if(currentSubtype.containsExtraValueKey(TRANSLITERATION_METHOD)) {
            try {
                String transliterationName = currentSubtype.getExtraValueOf(TRANSLITERATION_METHOD);
                mInputLogic.enableTransliteration(transliterationName, getApplicationContext());
                mInputLogic.setGestureXlitDictionary(getApplicationContext(), locale,
                        "qwerty".equals(currentSubtype.getExtraValueOf(
                                Constants.Subtype.ExtraValue.KEYBOARD_LAYOUT_SET)));
                mInputLogic.disableCompanionVarnam(getApplicationContext());
                if (mSuggestionStripView != null) {
                    mSuggestionStripView.setCompanionKeyState(false, "", false);
                }
                Log.d("IndicKeyboard", "-------------transliteration enabled-----------");
                return true;
            } catch (Exception e) {
                e.printStackTrace();
                throw new RuntimeException(e);
            }
        }
        mInputLogic.disableTransliteration(getApplicationContext());
        mInputLogic.setGestureXlitDictionary(getApplicationContext(), null,
                false /* isLatinLayout */);
        updateCompanionVarnam(locale);
        Log.d("IndicKeyboard", "-------------transliteration disabled----------------");
        return false;
    }

    private void updateCompanionVarnam(final Locale locale) {
        final SharedPreferences prefs = PreferenceManagerCompat.getDeviceSharedPreferences(this);
        final String lang = Settings.readCompanionLanguage(prefs);
        final boolean enabled = Settings.readCompanionEnabled(prefs);
        final boolean englishLayout = "en".equals(locale.getLanguage());
        if (!lang.isEmpty() && enabled && englishLayout) {
            mInputLogic.enableCompanionVarnam(lang, getApplicationContext());
        } else {
            mInputLogic.disableCompanionVarnam(getApplicationContext());
        }
        if (mSuggestionStripView != null) {
            mSuggestionStripView.setCompanionKeyState(englishLayout, lang, enabled);
        }
    }

    // Has to be package-visible for unit tests
    @UsedForTesting
    void loadSettings() {
        final Locale locale = mRichImm.getCurrentSubtypeLocale();
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        final InputAttributes inputAttributes = new InputAttributes(
                editorInfo, isFullscreenMode(), getPackageName());
        mSettings.loadSettings(this, locale, inputAttributes);
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        AudioAndHapticFeedbackManager.getInstance().onSettingsChanged(currentSettingsValues);
        // This method is called on startup and language switch, before the new layout has
        // been displayed. Opening dictionaries never affects responsivity as dictionaries are
        // asynchronously loaded.
        if (!mHandler.hasPendingReopenDictionaries()) {
            resetDictionaryFacilitator(locale);
        }
        refreshPersonalizationDictionarySession(currentSettingsValues);
        resetDictionaryFacilitatorIfNecessary();
        mStatsUtilsManager.onLoadSettings(this /* context */, currentSettingsValues);
    }

    private void refreshPersonalizationDictionarySession(
            final SettingsValues currentSettingsValues) {
        if (!currentSettingsValues.mUsePersonalizedDicts) {
            // Remove user history dictionaries.
            PersonalizationHelper.removeAllUserHistoryDictionaries(this);
            mDictionaryFacilitator.clearUserHistoryDictionary(this);
        }
    }

    // Note that this method is called from a non-UI thread.
    @Override
    public void onUpdateMainDictionaryAvailability(final boolean isMainDictionaryAvailable) {
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.setMainDictionaryAvailability(isMainDictionaryAvailable);
        }
        if (mHandler.hasPendingWaitForDictionaryLoad()) {
            mHandler.cancelWaitForDictionaryLoad();
            mHandler.postResumeSuggestions(false /* shouldDelay */);
        }
    }

    void resetDictionaryFacilitatorIfNecessary() {
        final Locale subtypeSwitcherLocale = mRichImm.getCurrentSubtypeLocale();
        final Locale subtypeLocale;
        if (subtypeSwitcherLocale == null) {
            // This happens in very rare corner cases - for example, immediately after a switch
            // to LatinIME has been requested, about a frame later another switch happens. In this
            // case, we are about to go down but we still don't know it, however the system tells
            // us there is no current subtype.
            Log.e(TAG, "System is reporting no current subtype.");
            subtypeLocale = getResources().getConfiguration().locale;
        } else {
            subtypeLocale = subtypeSwitcherLocale;
        }
        if (mDictionaryFacilitator.isForLocale(subtypeLocale)
                && mDictionaryFacilitator.isForAccount(mSettings.getCurrent().mAccount)) {
            return;
        }
        resetDictionaryFacilitator(subtypeLocale);
    }

    /**
     * Reset the facilitator by loading dictionaries for the given locale and
     * the current settings values.
     *
     * @param locale the locale
     */
    // TODO: make sure the current settings always have the right locales, and read from them.
    private void resetDictionaryFacilitator(final Locale locale) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mDictionaryFacilitator.resetDictionaries(this /* context */, locale,
                settingsValues.mUseContactsDict, settingsValues.mUsePersonalizedDicts,
                false /* forceReloadMainDictionary */,
                settingsValues.mAccount, "" /* dictNamePrefix */,
                this /* DictionaryInitializationListener */);
        if (settingsValues.mAutoCorrectionEnabledPerUserSettings) {
            mInputLogic.mSuggest.setAutoCorrectionThreshold(
                    settingsValues.mAutoCorrectionThreshold);
        }
        mInputLogic.mSuggest.setPlausibilityThreshold(settingsValues.mPlausibilityThreshold);
    }

    /**
     * Reset suggest by loading the main dictionary of the current locale.
     */
    /* package private */ void resetSuggestMainDict() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mDictionaryFacilitator.resetDictionaries(this /* context */,
                mDictionaryFacilitator.getLocale(), settingsValues.mUseContactsDict,
                settingsValues.mUsePersonalizedDicts,
                true /* forceReloadMainDictionary */,
                settingsValues.mAccount, "" /* dictNamePrefix */,
                this /* DictionaryInitializationListener */);
    }

    @Override
    public void onDestroy() {
        dismissVoicePrompt();
        if (mLocalVoice != null) mLocalVoice.destroy();
        mClipboardHistoryManager.stopListening();
        mDictionaryFacilitator.closeDictionaries();
        mSettings.onDestroy();
        unregisterReceiver(mHideSoftInputReceiver);
        unregisterReceiver(mRingerModeChangeReceiver);
        unregisterReceiver(mDictionaryPackInstallReceiver);
        unregisterReceiver(mDictionaryDumpBroadcastReceiver);
        mStatsUtilsManager.onDestroy(this /* context */);
        super.onDestroy();
    }

    @UsedForTesting
    public void recycle() {
        unregisterReceiver(mDictionaryPackInstallReceiver);
        unregisterReceiver(mDictionaryDumpBroadcastReceiver);
        unregisterReceiver(mRingerModeChangeReceiver);
        mInputLogic.recycle();
    }

    private boolean isImeSuppressedByHardwareKeyboard() {
        final KeyboardSwitcher switcher = KeyboardSwitcher.getInstance();
        return !onEvaluateInputViewShown() && switcher.isImeSuppressedByHardwareKeyboard(
                mSettings.getCurrent(), switcher.getKeyboardSwitchState());
    }

    @Override
    public void onConfigurationChanged(final Configuration conf) {
        SettingsValues settingsValues = mSettings.getCurrent();
        if (settingsValues.mDisplayOrientation != conf.orientation) {
            mHandler.startOrientationChanging();
            mInputLogic.onOrientationChange(mSettings.getCurrent());
        }
        if (settingsValues.mHasHardwareKeyboard != Settings.readHasHardwareKeyboard(conf)) {
            // If the state of having a hardware keyboard changed, then we want to reload the
            // settings to adjust for that.
            // TODO: we should probably do this unconditionally here, rather than only when we
            // have a change in hardware keyboard configuration.
            loadSettings();
            settingsValues = mSettings.getCurrent();
            mKeyboardSwitcher.setHardwareKeyboardExpanded(false);
            pushHardwareToggleState();
            if (isImeSuppressedByHardwareKeyboard()) {
                // We call cleanupInternalStateForFinishInput() because it's the right thing to do;
                // however, it seems at the moment the framework is passing us a seemingly valid
                // but actually non-functional InputConnection object. So if this bug ever gets
                // fixed we'll be able to remove the composition, but until it is this code is
                // actually not doing much.
                cleanupInternalStateForFinishInput();
            }
        }
        super.onConfigurationChanged(conf);
    }

    @Override
    public void onInitializeInterface() {
        mDisplayContext = getDisplayContext();
        mKeyboardSwitcher.updateKeyboardTheme(mDisplayContext);
    }

    /**
     * Returns the context object whose resources are adjusted to match the metrics of the display.
     *
     * Note that the context object has to return with re-creating the display context according
     * the metrics of the display in runtime.
     *
     * Starts from {@link android.os.Build.VERSION_CODES#S_V2}, the returning context object has
     * became to IME context self since it ends up capable of updating its resources internally.
     *
     * @see android.content.Context#createDisplayContext(android.view.Display)
     */
    private Context getDisplayContext() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            // IME context sources is now managed by WindowProviderService from Android 12L.
            return this;
        }
        // An issue in Q that non-activity components Resources / DisplayMetrics in
        // Context doesn't well updated when the IME window moving to external display.
        // Currently we do a workaround is to create new display context directly and re-init
        // keyboard layout with this context.
        final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        return createDisplayContext(wm.getDefaultDisplay());
    }

    @Override
    public View onCreateInputView() {
        StatsUtils.onCreateInputView();
        return mKeyboardSwitcher.onCreateInputView(mDisplayContext,
                mIsHardwareAcceleratedDrawingEnabled);
    }

    @Override
    public void setInputView(final View view) {
        super.setInputView(view);
        mInputView = view;
        mInsetsUpdater = ViewOutlineProviderCompatUtils.setInsetsOutlineProvider(view);
        updateSoftInputWindowLayoutParameters();
        mSuggestionStripView = (SuggestionStripView)view.findViewById(R.id.suggestion_strip_view);
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setListener(this, view);
        }
        mEmojiSearchBar = view.findViewById(R.id.emoji_search_bar);
        mEmojiSuggestionStrip = view.findViewById(R.id.emoji_suggestion_strip);
        // Keep the emoji search bar and its results strip within the same content-width cap +
        // centering gutters as the keyboard and suggestion strip (otherwise they span full width
        // on tablets).
        final int gutter = ResourceUtils.getKeyboardGutterWidth(this);
        if (mEmojiSearchBar != null) {
            mEmojiSearchBar.setPadding(gutter, mEmojiSearchBar.getPaddingTop(),
                    gutter, mEmojiSearchBar.getPaddingBottom());
        }
        if (mEmojiSuggestionStrip != null) {
            mEmojiSuggestionStrip.setPadding(gutter, mEmojiSuggestionStrip.getPaddingTop(),
                    gutter, mEmojiSuggestionStrip.getPaddingBottom());
        }
        if (mEmojiSearchBar != null && hasSuggestionStripView()) {
            mEmojiSearchController = new EmojiSearchController(
                    this, mKeyboardSwitcher, mSuggestionStripView, mEmojiSearchBar);
            mKeyboardSwitcher.setEmojiSearchController(mEmojiSearchController);
        }
    }

    @Override
    public void setCandidatesView(final View view) {
        // To ensure that CandidatesView will never be set.
    }

    @Override
    public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {
        cancelLocalVoice();
        dismissVoicePrompt();
        if (mLanguagePacksDeferred) {
            ensureLanguagePacksForEnabledSubtypes();
        }
        mHandler.onStartInput(editorInfo, restarting);
    }

    @Override
    public void onStartInputView(final EditorInfo editorInfo, final boolean restarting) {
        if (hasSuggestionStripView()) {
            mSuggestionStripView.onStartInputView();
        }
        mHandler.onStartInputView(editorInfo, restarting);
        mStatsUtilsManager.onStartInputView();
    }

    @Override
    public void onFinishInputView(final boolean finishingInput) {
        cancelLocalVoice();
        dismissVoicePrompt();
        StatsUtils.onFinishInputView();
        mHandler.onFinishInputView(finishingInput);
        mStatsUtilsManager.onFinishInputView();
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
    }

    @Override
    public void onFinishInput() {
        dismissVoicePrompt();
        cancelLocalVoice();
        mHandler.onFinishInput();
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    @Override
    public InlineSuggestionsRequest onCreateInlineSuggestionsRequest(final android.os.Bundle
            uiExtras) {
        final View keyboardView = mKeyboardSwitcher.getMainKeyboardView();
        return InlineAutofillUtils.createRequest(
                keyboardView != null ? keyboardView.getContext() : this);
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    @Override
    public boolean onInlineSuggestionsResponse(final InlineSuggestionsResponse response) {
        return hasSuggestionStripView()
                && mSuggestionStripView.onInlineSuggestionsResponse(response);
    }

    @Override
    public void onCurrentInputMethodSubtypeChanged(final InputMethodSubtype subtype) {
        cancelLocalVoice();
        dismissVoicePrompt();
        // Note that the calling sequence of onCreate() and onCurrentInputMethodSubtypeChanged()
        // is not guaranteed. It may even be called at the same time on a different thread.
        InputMethodSubtype oldSubtype = mRichImm.getCurrentSubtype().getRawSubtype();
        StatsUtils.onSubtypeChanged(oldSubtype, subtype);
        mRichImm.onSubtypeChanged(subtype);
        mInputLogic.onSubtypeChanged(SubtypeLocaleUtils.getCombiningRulesExtraValue(subtype),
                mSettings.getCurrent());
        checkForTransliteration();
        loadKeyboard();
    }

    void onStartInputInternal(final EditorInfo editorInfo, final boolean restarting) {
        super.onStartInput(editorInfo, restarting);

        // If the primary hint language does not match the current subtype language, then try
        // to switch to the primary hint language.
        // TODO: Support all the locales in EditorInfo#hintLocales.
        final Locale primaryHintLocale = EditorInfoCompatUtils.getPrimaryHintLocale(editorInfo);
        if (primaryHintLocale == null) {
            return;
        }
        final InputMethodSubtype newSubtype = mRichImm.findSubtypeByLocale(primaryHintLocale);
        if (newSubtype == null || newSubtype.equals(mRichImm.getCurrentSubtype().getRawSubtype())) {
            return;
        }
        mHandler.postSwitchLanguage(newSubtype);
    }

    @SuppressWarnings("deprecation")
    void onStartInputViewInternal(final EditorInfo editorInfo, final boolean restarting) {
        super.onStartInputView(editorInfo, restarting);

        mDictionaryFacilitator.onStartInput();
        // Switch to the null consumer to handle cases leading to early exit below, for which we
        // also wouldn't be consuming gesture data.
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
        mRichImm.refreshSubtypeCaches();
        if (!restarting) {
            mRichImm.ensureCurrentSubtypeEnabled(
                    getWindow().getWindow().getAttributes().token);
        }
        final KeyboardSwitcher switcher = mKeyboardSwitcher;
        switcher.updateKeyboardTheme(mDisplayContext);
        pushHardwareToggleState();
        // The companion language pref can change in settings while the IME stays alive, so
        // re-evaluate on every field focus; enableCompanionVarnam no-ops when unchanged.
        if (!mRichImm.getCurrentSubtype().getRawSubtype()
                .containsExtraValueKey(TRANSLITERATION_METHOD)) {
            updateCompanionVarnam(mRichImm.getCurrentSubtypeLocale());
        }
        final MainKeyboardView mainKeyboardView = switcher.getMainKeyboardView();
        // If we are starting input in a different text field from before, we'll have to reload
        // settings, so currentSettingsValues can't be final.
        SettingsValues currentSettingsValues = mSettings.getCurrent();

        if (editorInfo == null) {
            Log.e(TAG, "Null EditorInfo in onStartInputView()");
            if (DebugFlags.DEBUG_ENABLED) {
                throw new NullPointerException("Null EditorInfo in onStartInputView()");
            }
            return;
        }
        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(TAG, "onStartInputView: editorInfo:"
                    + String.format("inputType=0x%08x imeOptions=0x%08x",
                            editorInfo.inputType, editorInfo.imeOptions));
            Log.d(TAG, "All caps = "
                    + ((editorInfo.inputType & InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0)
                    + ", sentence caps = "
                    + ((editorInfo.inputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0)
                    + ", word caps = "
                    + ((editorInfo.inputType & InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0));
        }
        Log.i(TAG, "Starting input. Cursor position = "
                + editorInfo.initialSelStart + "," + editorInfo.initialSelEnd);
        // TODO: Consolidate these checks with {@link InputAttributes}.
        if (InputAttributes.inPrivateImeOptions(null, NO_MICROPHONE_COMPAT, editorInfo)) {
            Log.w(TAG, "Deprecated private IME option specified: " + editorInfo.privateImeOptions);
            Log.w(TAG, "Use " + getPackageName() + "." + NO_MICROPHONE + " instead");
        }
        if (InputAttributes.inPrivateImeOptions(getPackageName(), FORCE_ASCII, editorInfo)) {
            Log.w(TAG, "Deprecated private IME option specified: " + editorInfo.privateImeOptions);
            Log.w(TAG, "Use EditorInfo.IME_FLAG_FORCE_ASCII flag instead");
        }

        // In landscape mode, this method gets called without the input view being created.
        if (mainKeyboardView == null) {
            return;
        }

        // Update to a gesture consumer with the current editor and IME state.
        mGestureConsumer = GestureConsumer.newInstance(editorInfo,
                mInputLogic.getPrivateCommandPerformer(),
                mRichImm.getCurrentSubtypeLocale(),
                switcher.getKeyboard());

        // Forward this event to the accessibility utilities, if enabled.
        final AccessibilityUtils accessUtils = AccessibilityUtils.getInstance();
        if (accessUtils.isTouchExplorationEnabled()) {
            accessUtils.onStartInputViewInternal(mainKeyboardView, editorInfo, restarting);
        }

        final boolean inputTypeChanged = !currentSettingsValues.isSameInputType(editorInfo);
        final boolean isDifferentTextField = !restarting || inputTypeChanged;

        StatsUtils.onStartInputView(editorInfo.inputType,
                Settings.getInstance().getCurrent().mDisplayOrientation,
                !isDifferentTextField);

        // The EditorInfo might have a flag that affects fullscreen mode.
        // Note: This call should be done by InputMethodService?
        updateFullscreenMode();

        // ALERT: settings have not been reloaded and there is a chance they may be stale.
        // In the practice, if it is, we should have gotten onConfigurationChanged so it should
        // be fine, but this is horribly confusing and must be fixed AS SOON AS POSSIBLE.

        // In some cases the input connection has not been reset yet and we can't access it. In
        // this case we will need to call loadKeyboard() later, when it's accessible, so that we
        // can go into the correct mode, so we need to do some housekeeping here.
        final boolean needToCallLoadKeyboardLater;
        final Suggest suggest = mInputLogic.mSuggest;
        if (!isImeSuppressedByHardwareKeyboard()) {
            // The app calling setText() has the effect of clearing the composing
            // span, so we should reset our state unconditionally, even if restarting is true.
            // We also tell the input logic about the combining rules for the current subtype, so
            // it can adjust its combiners if needed.
            mInputLogic.startInput(mRichImm.getCombiningRulesExtraValueOfCurrentSubtype(),
                    currentSettingsValues);

            resetDictionaryFacilitatorIfNecessary();

            // TODO[IL]: Can the following be moved to InputLogic#startInput?
            if (!mInputLogic.mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                    editorInfo.initialSelStart, editorInfo.initialSelEnd,
                    false /* shouldFinishComposition */)) {
                // Sometimes, while rotating, for some reason the framework tells the app we are not
                // connected to it and that means we can't refresh the cache. In this case, schedule
                // a refresh later.
                // We try resetting the caches up to 5 times before giving up.
                mHandler.postResetCaches(isDifferentTextField, 5 /* remainingTries */);
                // mLastSelection{Start,End} are reset later in this method, no need to do it here
                needToCallLoadKeyboardLater = true;
            } else {
                // When rotating, and when input is starting again in a field from where the focus
                // didn't move (the keyboard having been closed with the back key),
                // initialSelStart and initialSelEnd sometimes are lying. Make a best effort to
                // work around this bug.
                mInputLogic.mConnection.tryFixLyingCursorPosition();
                mHandler.postResumeSuggestionsForStartInput(true /* shouldDelay */);
                needToCallLoadKeyboardLater = false;
            }
        } else {
            // If we have a hardware keyboard we don't need to call loadKeyboard later anyway.
            needToCallLoadKeyboardLater = false;
        }

        if (isDifferentTextField ||
                !currentSettingsValues.hasSameOrientation(getResources().getConfiguration())) {
            loadSettings();
        }
        if (isDifferentTextField) {
            mainKeyboardView.closing();
            currentSettingsValues = mSettings.getCurrent();

            if (currentSettingsValues.mAutoCorrectionEnabledPerUserSettings) {
                suggest.setAutoCorrectionThreshold(
                        currentSettingsValues.mAutoCorrectionThreshold);
            }
            suggest.setPlausibilityThreshold(currentSettingsValues.mPlausibilityThreshold);

            switcher.loadKeyboard(editorInfo, currentSettingsValues, getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
            if (needToCallLoadKeyboardLater) {
                // If we need to call loadKeyboard again later, we need to save its state now. The
                // later call will be done in #retryResetCaches.
                switcher.saveKeyboardState();
            }
        } else if (restarting) {
            // TODO: Come up with a more comprehensive way to reset the keyboard layout when
            // a keyboard layout set doesn't get reloaded in this method.
            switcher.resetKeyboardStateToAlphabet(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
            // In apps like Talk, we come here when the text is sent and the field gets emptied and
            // we need to re-evaluate the shift state, but not the whole layout which would be
            // disruptive.
            // Space state must be updated before calling updateShiftState
            switcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
        }
        // A leftover chip would block the neutral strip update below; re-shown right after if
        // still eligible for this editor.
        if (hasSuggestionStripView()) {
            mSuggestionStripView.dismissClipboardChip();
        }
        // This will set the punctuation suggestions if next word suggestion is off;
        // otherwise it will clear the suggestion strip.
        setNeutralSuggestionStrip();
        maybeShowRecentClipboardChip();

        mHandler.cancelUpdateSuggestionStrip();

        mainKeyboardView.setMainDictionaryAvailability(
                mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary());
        mainKeyboardView.setKeyPreviewPopupEnabled(currentSettingsValues.mKeyPreviewPopupOn);
        mainKeyboardView.setSlidingKeyInputPreviewEnabled(
                currentSettingsValues.mSlidingKeyInputPreviewEnabled);
        mainKeyboardView.setGestureHandlingEnabledByUser(
                currentSettingsValues.mGestureInputEnabled,
                currentSettingsValues.mGestureTrailEnabled,
                currentSettingsValues.mGestureFloatingPreviewTextEnabled);

        if (TRACE) Debug.startMethodTracing("/data/trace/latinime");
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        setNavigationBarVisibility(isInputViewShown());
    }

    @Override
    public void onWindowHidden() {
        cancelLocalVoice();
        dismissVoicePrompt();
        super.onWindowHidden();
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        if (hasSuggestionStripView()) {
            mSuggestionStripView.onWindowHidden();
        }
        setNavigationBarVisibility(false);
    }

    void onFinishInputInternal() {
        super.onFinishInput();

        mDictionaryFacilitator.onFinishInput(this);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
    }

    void onFinishInputViewInternal(final boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        cleanupInternalStateForFinishInput();
    }

    private void cleanupInternalStateForFinishInput() {
        if (mEmojiSearchController != null) {
            mEmojiSearchController.reset();
        }
        // Remove pending messages related to update suggestions
        mHandler.cancelUpdateSuggestionStrip();
        // Should do the following in onFinishInputInternal but until JB MR2 it's not called :(
        mInputLogic.finishInput();
    }

    protected void deallocateMemory() {
        mKeyboardSwitcher.deallocateMemory();
    }

    @Override
    public void onUpdateSelection(final int oldSelStart, final int oldSelEnd,
            final int newSelStart, final int newSelEnd,
            final int composingSpanStart, final int composingSpanEnd) {
        if (mLocalVoice != null && (oldSelStart != newSelStart || oldSelEnd != newSelEnd))
            mLocalVoice.selectionChanged(newSelStart, newSelEnd);
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                composingSpanStart, composingSpanEnd);
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "onUpdateSelection: oss=" + oldSelStart + ", ose=" + oldSelEnd
                    + ", nss=" + newSelStart + ", nse=" + newSelEnd
                    + ", cs=" + composingSpanStart + ", ce=" + composingSpanEnd);
        }

        if (mLocalVoice != null && mLocalVoice.isActive()) return;
        // This call happens whether our view is displayed or not, but if it's not then we should
        // not attempt recorrection. This is true even with a hardware keyboard connected: if the
        // view is not displayed we have no means of showing suggestions anyway, and if it is then
        // we want to show suggestions anyway.
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (isInputViewShown()
                && mInputLogic.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                        settingsValues)) {
            if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
                mEmojiSearchController.exitSearch();
            } else {
                mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                        getCurrentRecapitalizeState());
            }
        }
    }

    /**
     * This is called when the user has clicked on the extracted text view,
     * when running in fullscreen mode.  The default implementation hides
     * the suggestions view when this happens, but only if the extracted text
     * editor has a vertical scroll bar because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction could
     * cause the suggestions strip to disappear and re-appear.
     */
    @Override
    public void onExtractedTextClicked() {
        if (mSettings.getCurrent().needsToLookupSuggestions()) {
            return;
        }

        super.onExtractedTextClicked();
    }

    /**
     * This is called when the user has performed a cursor movement in the
     * extracted text view, when it is running in fullscreen mode.  The default
     * implementation hides the suggestions view when a vertical movement
     * happens, but only if the extracted text editor has a vertical scroll bar
     * because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction could
     * cause the suggestions strip to disappear and re-appear.
     */
    @Override
    public void onExtractedCursorMovement(final int dx, final int dy) {
        if (mSettings.getCurrent().needsToLookupSuggestions()) {
            return;
        }

        super.onExtractedCursorMovement(dx, dy);
    }

    @Override
    public void hideWindow() {
        mKeyboardSwitcher.onHideWindow();

        if (TRACE) Debug.stopMethodTracing();
        if (isShowingOptionDialog()) {
            mOptionsDialog.dismiss();
            mOptionsDialog = null;
        }
        super.hideWindow();
    }

    @Override
    public void onDisplayCompletions(final CompletionInfo[] applicationSpecifiedCompletions) {
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "Received completions:");
            if (applicationSpecifiedCompletions != null) {
                for (int i = 0; i < applicationSpecifiedCompletions.length; i++) {
                    Log.i(TAG, "  #" + i + ": " + applicationSpecifiedCompletions[i]);
                }
            }
        }
        if (!mSettings.getCurrent().isApplicationSpecifiedCompletionsOn()) {
            return;
        }
        // If we have an update request in flight, we need to cancel it so it does not override
        // these completions.
        mHandler.cancelUpdateSuggestionStrip();
        if (applicationSpecifiedCompletions == null) {
            setNeutralSuggestionStrip();
            return;
        }

        final ArrayList<SuggestedWords.SuggestedWordInfo> applicationSuggestedWords =
                SuggestedWords.getFromApplicationSpecifiedCompletions(
                        applicationSpecifiedCompletions);
        final SuggestedWords suggestedWords = new SuggestedWords(applicationSuggestedWords,
                null /* rawSuggestions */,
                null /* typedWord */,
                false /* typedWordValid */,
                false /* willAutoCorrect */,
                false /* isObsoleteSuggestions */,
                SuggestedWords.INPUT_STYLE_APPLICATION_SPECIFIED /* inputStyle */,
                SuggestedWords.NOT_A_SEQUENCE_NUMBER);
        // When in fullscreen mode, show completions generated by the application forcibly
        setSuggestedWords(suggestedWords);
    }

    @Override
    public void onComputeInsets(final InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        // This method may be called before {@link #setInputView(View)}.
        if (mInputView == null) {
            return;
        }
        final SettingsValues settingsValues = mSettings.getCurrent();
        final View visibleKeyboardView = mKeyboardSwitcher.getVisibleKeyboardView();
        if (visibleKeyboardView == null || !hasSuggestionStripView()) {
            return;
        }
        final int inputHeight = mInputView.getHeight();
        if (isImeSuppressedByHardwareKeyboard() && !visibleKeyboardView.isShown()) {
            // If there is a hardware keyboard and a visible software keyboard view has been hidden,
            // no visual element will be shown on the screen.
            outInsets.contentTopInsets = inputHeight;
            outInsets.visibleTopInsets = inputHeight;
            mInsetsUpdater.setInsets(outInsets);
            return;
        }
        // In the hardware-keyboard strip-only bar, visibleKeyboardView (the key grid) is GONE
        // rather than shown-and-empty: a GONE view keeps its last-measured size instead of
        // collapsing to zero, so its own getWidth()/getHeight() can't be trusted here. Treat its
        // footprint as zero, but keep the nav-bar clearance that would normally be baked into the
        // grid's own bottom padding — that clearance now lives on the grid's parent frame (see
        // InputView#applyInsets) since the strip must keep its full fixed height.
        final boolean keyboardGridShown = visibleKeyboardView.isShown();
        final int keyboardHeight = keyboardGridShown
                ? visibleKeyboardView.getHeight()
                : ((View) visibleKeyboardView.getParent()).getPaddingBottom();
        final int suggestionsHeight = (!mKeyboardSwitcher.isShowingEmojiPalettes()
                && !mKeyboardSwitcher.isShowingClipboardHistory()
                && mSuggestionStripView.getVisibility() == View.VISIBLE)
                ? mSuggestionStripView.getHeight() : 0;
        final int searchBarHeight = (mEmojiSearchBar != null
                && mEmojiSearchBar.getVisibility() == View.VISIBLE)
                ? mEmojiSearchBar.getHeight() : 0;
        final int emojiSuggestionsHeight = (mEmojiSuggestionStrip != null
                && mEmojiSuggestionStrip.getVisibility() == View.VISIBLE)
                ? mEmojiSuggestionStrip.getHeight() : 0;
        final int bottomInset = mInputView.getPaddingBottom();
        final int visibleTopY = inputHeight - bottomInset - keyboardHeight
                - suggestionsHeight - searchBarHeight - emojiSuggestionsHeight;
        mSuggestionStripView.setMoreSuggestionsHeight(visibleTopY);
        final int touchLeft = 0;
        final int touchTop = mKeyboardSwitcher.isShowingMoreKeysPanel() ? 0 : visibleTopY;
        final int touchRight = keyboardGridShown
                ? visibleKeyboardView.getWidth() : mInputView.getWidth();
        final int touchBottom = inputHeight;
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
        outInsets.touchableRegion.set(touchLeft, touchTop, touchRight, touchBottom);
        outInsets.contentTopInsets = visibleTopY;
        outInsets.visibleTopInsets = visibleTopY;
        mInsetsUpdater.setInsets(outInsets);
    }

    public void startShowingInputView(final boolean needsToLoadKeyboard) {
        mIsExecutingStartShowingInputView = true;
        // This {@link #showWindow(boolean)} will eventually call back
        // {@link #onEvaluateInputViewShown()}.
        showWindow(true /* showInput */);
        mIsExecutingStartShowingInputView = false;
        if (needsToLoadKeyboard) {
            loadKeyboard();
        }
    }

    public void stopShowingInputView() {
        showWindow(false /* showInput */);
    }

    @Override
    public boolean onShowInputRequested(final int flags, final boolean configChange) {
        if (isImeSuppressedByHardwareKeyboard()) {
            return true;
        }
        return super.onShowInputRequested(flags, configChange);
    }

    @Override
    public boolean onEvaluateInputViewShown() {
        if (mIsExecutingStartShowingInputView) {
            return true;
        }
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (settingsValues != null && settingsValues.mPhysicalKeyboardEnabled
                && settingsValues.mHasHardwareKeyboard) {
            // The framework hides the input view when a hardware keyboard is active; we keep
            // it up as the suggestion-strip bar.
            return true;
        }
        return super.onEvaluateInputViewShown();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (settingsValues.mHasHardwareKeyboard) {
            // Never go fullscreen with a hardware keyboard attached: isImeSuppressedByHardwareKeyboard()
            // is false in strip-only mode (the input view is deliberately kept shown), so it can't be
            // used as the fullscreen guard here.
            return false;
        }
        // Reread resource value here, because this method is called by the framework as needed.
        final boolean isFullscreenModeAllowed = Settings.readUseFullscreenMode(getResources());
        if (super.onEvaluateFullscreenMode() && isFullscreenModeAllowed) {
            // TODO: Remove this hack. Actually we should not really assume NO_EXTRACT_UI
            // implies NO_FULLSCREEN. However, the framework mistakenly does.  i.e. NO_EXTRACT_UI
            // without NO_FULLSCREEN doesn't work as expected. Because of this we need this
            // hack for now.  Let's get rid of this once the framework gets fixed.
            final EditorInfo ei = getCurrentInputEditorInfo();
            return !(ei != null && ((ei.imeOptions & EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0));
        }
        return false;
    }

    @Override
    public void updateFullscreenMode() {
        super.updateFullscreenMode();
        updateSoftInputWindowLayoutParameters();
    }

    private void updateSoftInputWindowLayoutParameters() {
        // Override layout parameters to expand {@link SoftInputWindow} to the entire screen.
        // See {@link InputMethodService#setinputView(View)} and
        // {@link SoftInputWindow#updateWidthHeight(WindowManager.LayoutParams)}.
        final Window window = getWindow().getWindow();
        ViewLayoutUtils.updateLayoutHeightOf(window, LayoutParams.MATCH_PARENT);
        // This method may be called before {@link #setInputView(View)}.
        if (mInputView != null) {
            // In non-fullscreen mode, {@link InputView} and its parent inputArea should expand to
            // the entire screen and be placed at the bottom of {@link SoftInputWindow}.
            // In fullscreen mode, these shouldn't expand to the entire screen and should be
            // coexistent with {@link #mExtractedArea} above.
            // See {@link InputMethodService#setInputView(View) and
            // com.android.internal.R.layout.input_method.xml.
            final int layoutHeight = isFullscreenMode()
                    ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT;
            final View inputArea = window.findViewById(android.R.id.inputArea);
            ViewLayoutUtils.updateLayoutHeightOf(inputArea, layoutHeight);
            ViewLayoutUtils.updateLayoutGravityOf(inputArea, Gravity.BOTTOM);
            ViewLayoutUtils.updateLayoutHeightOf(mInputView, layoutHeight);
        }
    }

    int getCurrentAutoCapsState() {
        return mInputLogic.getCurrentAutoCapsState(mSettings.getCurrent());
    }

    int getCurrentRecapitalizeState() {
        return mInputLogic.getCurrentRecapitalizeState();
    }

    /**
     * @param codePoints code points to get coordinates for.
     * @return x,y coordinates for this keyboard, as a flattened array.
     */
    public int[] getCoordinatesForCurrentKeyboard(final int[] codePoints) {
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        if (null == keyboard) {
            return CoordinateUtils.newCoordinateArray(codePoints.length,
                    Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE);
        }
        return keyboard.getCoordinates(codePoints);
    }

    // Callback for the {@link SuggestionStripView}, to call when the important notice strip is
    // pressed.
    @Override
    public void showImportantNoticeContents() {
        PermissionsManager.get(this).requestPermissions(
                this /* PermissionsResultCallback */,
                null /* activity */, permission.READ_CONTACTS);
    }

    @Override
    public void onRequestPermissionsResult(boolean allGranted) {
        ImportantNoticeUtils.updateContactsNoticeShown(this /* context */);
        setNeutralSuggestionStrip();
    }

    public void displaySettingsDialog() {
        if (isShowingOptionDialog()) {
            return;
        }
        showSubtypeSelectorAndSettings();
    }

    @Override
    public boolean onCustomRequest(final int requestCode) {
        if (isShowingOptionDialog()) return false;
        switch (requestCode) {
        case Constants.CUSTOM_CODE_SHOW_INPUT_METHOD_PICKER:
            final List<InputMethodSubtype> enabledSubtypes =
                    mRichImm.getMyEnabledInputMethodSubtypeList(true /* allowsImplicit */);
            final boolean hasOtherImes =
                    mRichImm.getInputMethodManager().getEnabledInputMethodList().size() > 1;
            if (enabledSubtypes.size() > 1 || hasOtherImes) {
                showEnabledSubtypePicker(enabledSubtypes, hasOtherImes);
                return true;
            }
            return false;
        }
        return false;
    }

    @Override
    public void onMovePointer(final int steps) {
        if (0 == steps) {
            return;
        }
        mInputLogic.finishInput();
        final RichInputConnection connection = mInputLogic.mConnection;
        final int selectionStart = connection.getExpectedSelectionStart();
        final int selectionEnd = connection.getExpectedSelectionEnd();
        if (selectionStart < 0 || selectionEnd < 0) {
            for (int i = steps; i < 0; i++) {
                mInputLogic.sendDownUpKeyEvent(KeyEvent.KEYCODE_DPAD_LEFT);
            }
            for (int i = steps; i > 0; i--) {
                mInputLogic.sendDownUpKeyEvent(KeyEvent.KEYCODE_DPAD_RIGHT);
            }
            return;
        }
        final int origin = steps < 0 ? selectionStart : selectionEnd;
        final int position = origin + charactersForSteps(connection, steps);
        connection.setSelection(position, position);
    }

    private static int charactersForSteps(final RichInputConnection connection, final int steps) {
        final int count = Math.abs(steps);
        int offset = 0;
        if (steps < 0) {
            final CharSequence before = connection.getTextBeforeCursor(count * 2, 0);
            if (null == before) {
                return steps;
            }
            for (int i = 0; i < count && offset < before.length(); i++) {
                final int last = before.length() - offset - 1;
                offset += (last > 0 && Character.isSurrogatePair(
                        before.charAt(last - 1), before.charAt(last))) ? 2 : 1;
            }
            return -offset;
        }
        final CharSequence after = connection.getTextAfterCursor(count * 2, 0);
        if (null == after) {
            return steps;
        }
        for (int i = 0; i < count && offset < after.length(); i++) {
            offset += (offset + 1 < after.length() && Character.isSurrogatePair(
                    after.charAt(offset), after.charAt(offset + 1))) ? 2 : 1;
        }
        return offset;
    }

    @Override
    public void onMoveDeletePointer(int steps) {
        int end = mInputLogic.mConnection.getExpectedSelectionEnd();
        int start = mInputLogic.mConnection.getExpectedSelectionStart() + steps;
        if (start > end)
            return;
        mInputLogic.mConnection.setSelection(start, end);
    }

    @Override
    public void onUpWithDeletePointerActive() {
        if (mInputLogic.mConnection.hasSelection()) {
            mInputLogic.sendDownUpKeyEvent(KeyEvent.KEYCODE_DEL);
            mInputLogic.finishInput();
        }
    }

    private boolean isShowingOptionDialog() {
        return mOptionsDialog != null && mOptionsDialog.isShowing();
    }

    public void switchLanguage(final InputMethodSubtype subtype) {
        final IBinder token = getWindow().getWindow().getAttributes().token;
        mRichImm.setInputMethodAndSubtype(token, subtype);
    }

    public void switchToNextSubtype() {
        final IBinder token = getWindow().getWindow().getAttributes().token;
        // The framework's should-offer hint is unreliable (always true on some OEMs), so the
        // user preference alone decides whether the globe key may leave this keyboard.
        if (mSettings.getCurrent().mIncludesOtherImesInLanguageSwitchList) {
            mRichImm.switchToNextInputMethod(token, false /* onlyCurrentIme */);
            return;
        }
        mSubtypeState.switchSubtype(token, mRichImm);
    }

    // TODO: Instead of checking for alphabetic keyboard here, separate keycodes for
    // alphabetic shift and shift while in symbol layout and get rid of this method.
    private int getCodePointForKeyboard(final int codePoint) {
        if (Constants.CODE_SHIFT == codePoint) {
            final Keyboard currentKeyboard = mKeyboardSwitcher.getKeyboard();
            if (null != currentKeyboard && currentKeyboard.mId.isAlphabetKeyboard()) {
                return codePoint;
            }
            return Constants.CODE_SYMBOL_SHIFT;
        }
        return codePoint;
    }

    // Implementation of {@link KeyboardActionListener}.
    @Override
    public void onCodeInput(final int codePoint, final int x, final int y,
            final boolean isKeyRepeat) {
        cancelLocalVoice();
        // TODO: this processing does not belong inside LatinIME, the caller should be doing this.
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (codePoint == Constants.CODE_FUNCTION_MENU) {
            if (mainKeyboardView != null) {
                mainKeyboardView.showFunctionMenu();
            }
            return;
        }
        // x and y include some padding, but everything down the line (especially native
        // code) needs the coordinates in the keyboard frame.
        // TODO: We should reconsider which coordinate system should be used to represent
        // keyboard event. Also we should pull this up -- LatinIME has no business doing
        // this transformation, it should be done already before calling onEvent.
        final int keyX = mainKeyboardView.getKeyX(x);
        final int keyY = mainKeyboardView.getKeyY(y);
        final Event event = createSoftwareKeypressEvent(getCodePointForKeyboard(codePoint),
                keyX, keyY, isKeyRepeat);
        onEvent(event);
    }

    // This method is public for testability of LatinIME, but also in the future it should
    // completely replace #onCodeInput.
    public void onEvent(@Nonnull final Event event) {
        if (Constants.CODE_SHORTCUT == event.mKeyCode) {
            handleVoiceKey();
            return;
        }
        if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
            if (event.mKeyCode == Constants.CODE_EMOJI) {
                mEmojiSearchController.exitSearch();
                return;
            }
            // The clipboard panel is not reachable while the emoji search owns the keyboard.
            if (event.mKeyCode == Constants.CODE_CLIPBOARD) {
                return;
            }
            // The language key on the search keyboard returns to the user's previous layout.
            if (event.mKeyCode == Constants.CODE_LANGUAGE_SWITCH) {
                mEmojiSearchController.exitToKeyboard();
                return;
            }
            // While searching, keys feed the in-keyboard query (never the host editor), but still
            // drive the qwerty keyboard's shift/symbol state.
            mEmojiSearchController.handleEvent(event);
            mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
            return;
        }
        if (hasSuggestionStripView()) {
            mSuggestionStripView.onCodeInputEvent(event);
        }
        final InputTransaction completeInputTransaction =
                mInputLogic.onCodeInput(mSettings.getCurrent(), event,
                        mKeyboardSwitcher.getKeyboardShiftMode(),
                        mKeyboardSwitcher.getCurrentKeyboardScriptId(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    // A helper method to split the code point and the key code. Ultimately, they should not be
    // squashed into the same variable, and this method should be removed.
    // public for testing, as we don't want to copy the same logic into test code
    @Nonnull
    public static Event createSoftwareKeypressEvent(final int keyCodeOrCodePoint, final int keyX,
             final int keyY, final boolean isKeyRepeat) {
        final int keyCode;
        final int codePoint;
        if (keyCodeOrCodePoint <= 0) {
            keyCode = keyCodeOrCodePoint;
            codePoint = Event.NOT_A_CODE_POINT;
        } else {
            keyCode = Event.NOT_A_KEY_CODE;
            codePoint = keyCodeOrCodePoint;
        }
        return Event.createSoftwareKeypressEvent(codePoint, keyCode, keyX, keyY, isKeyRepeat);
    }

    // Called from PointerTracker through the KeyboardActionListener interface
    @Override
    public void onTextInput(final String rawText) {
        if (mLocalVoice == null || !mLocalVoice.isInserting()) cancelLocalVoice();
        if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
            mEmojiSearchController.handleTextInput(rawText);
            return;
        }
        if (hasSuggestionStripView()) {
            mSuggestionStripView.dismissTransientStrips();
        }
        // TODO: have the keyboard pass the correct key code when we need it.
        final Event event = Event.createSoftwareTextEvent(rawText, Constants.CODE_OUTPUT_TEXT);
        final InputTransaction completeInputTransaction =
                mInputLogic.onTextInput(mSettings.getCurrent(), event,
                        mKeyboardSwitcher.getKeyboardShiftMode(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    @Override
    public void onStartBatchInput() {
        cancelLocalVoice();
        if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
            return;
        }
        if (hasSuggestionStripView()) {
            mSuggestionStripView.dismissTransientStrips();
        }
        mInputLogic.onStartBatchInput(mSettings.getCurrent(), mKeyboardSwitcher, mHandler);
        mGestureConsumer.onGestureStarted(
                mRichImm.getCurrentSubtypeLocale(),
                mKeyboardSwitcher.getKeyboard());
    }

    @Override
    public void onUpdateBatchInput(final InputPointers batchPointers) {
        if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
            return;
        }
        mInputLogic.onUpdateBatchInput(batchPointers);
    }

    @Override
    public void onEndBatchInput(final InputPointers batchPointers) {
        if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
            return;
        }
        mInputLogic.onEndBatchInput(batchPointers);
        mGestureConsumer.onGestureCompleted(batchPointers);
    }

    @Override
    public void onCancelBatchInput() {
        mInputLogic.onCancelBatchInput(mHandler);
        mGestureConsumer.onGestureCanceled();
    }

    /**
     * To be called after the InputLogic has gotten a chance to act on the suggested words by the
     * IME for the full gesture, possibly updating the TextView to reflect the first suggestion.
     * <p>
     * This method must be run on the UI Thread.
     * @param suggestedWords suggested words by the IME for the full gesture.
     */
    public void onTailBatchInputResultShown(final SuggestedWords suggestedWords) {
        mGestureConsumer.onImeSuggestionsProcessed(suggestedWords,
                mInputLogic.getComposingStart(), mInputLogic.getComposingLength(),
                mDictionaryFacilitator);
    }

    // This method must run on the UI Thread.
    void showGesturePreviewAndSuggestionStrip(@Nonnull final SuggestedWords suggestedWords,
            final boolean dismissGestureFloatingPreviewText) {
        showSuggestionStrip(suggestedWords);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        mainKeyboardView.showGestureFloatingPreviewText(suggestedWords,
                dismissGestureFloatingPreviewText /* dismissDelayed */);
    }

    // Called from PointerTracker through the KeyboardActionListener interface
    @Override
    public void onFinishSlidingInput() {
        // User finished sliding input.
        mKeyboardSwitcher.onFinishSlidingInput(getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
    }

    // Called from PointerTracker through the KeyboardActionListener interface
    @Override
    public void onCancelInput() {
        // User released a finger outside any key
        // Nothing to do so far.
    }

    public boolean hasSuggestionStripView() {
        return null != mSuggestionStripView;
    }

    private void setSuggestedWords(final SuggestedWords suggestedWordsArg) {
        // While emoji search is active the controller owns the strip (query results / recents).
        // Suppress normal suggestion updates so a committed emoji's async update can't clobber it.
        if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
            return;
        }
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        SuggestedWords suggestedWords = suggestedWordsArg;
        final Keyboard currentKeyboard = mKeyboardSwitcher.getKeyboard();
        if (currentKeyboard != null && !currentKeyboard.mId.isAlphabetKeyboard()
                && !suggestedWords.isEmpty() && !suggestedWords.isPunctuationSuggestions()
                && !currentSettingsValues.isApplicationSpecifiedCompletionsOn()) {
            suggestedWords = SuggestedWords.getEmptyInstance();
        }
        mInputLogic.setSuggestedWords(suggestedWords);
        // TODO: Modify this when we support suggestions with hard keyboard
        if (!hasSuggestionStripView()) {
            return;
        }
        if (!onEvaluateInputViewShown()) {
            return;
        }

        final boolean shouldShowImportantNotice =
                ImportantNoticeUtils.shouldShowImportantNotice(this, currentSettingsValues);
        mSuggestionStripView.updateVisibility(true, isFullscreenMode());

        final boolean isEmptyApplicationSpecifiedCompletions =
                currentSettingsValues.isApplicationSpecifiedCompletionsOn()
                && suggestedWords.isEmpty();
        final boolean noSuggestionsFromDictionaries = suggestedWords.isEmpty()
                || suggestedWords.isPunctuationSuggestions()
                || isEmptyApplicationSpecifiedCompletions;
        final boolean isBeginningOfSentencePrediction = (suggestedWords.mInputStyle
                == SuggestedWords.INPUT_STYLE_BEGINNING_OF_SENTENCE_PREDICTION);
        final boolean noSuggestionsToOverrideImportantNotice = noSuggestionsFromDictionaries
                || isBeginningOfSentencePrediction;
        if (shouldShowImportantNotice && noSuggestionsToOverrideImportantNotice) {
            if (mSuggestionStripView.maybeShowImportantNoticeTitle()) {
                return;
            }
        }
        if (mSuggestionStripView.isShowingClipboardChip()) {
            // Keep the chip even over the resumed-word suggestions of a pre-filled field; it is
            // dismissed on any key event, on tap, or when the keyboard opens again.
            return;
        }

        if (currentSettingsValues.isSuggestionsEnabledPerUserSettings()
                || currentSettingsValues.isApplicationSpecifiedCompletionsOn()
                || mInputLogic.isVarnamActive()
                // We should clear the contextual strip if there is no suggestion from dictionaries.
                || noSuggestionsFromDictionaries) {
            mSuggestionStripView.setSuggestions(suggestedWords,
                    mRichImm.getCurrentSubtype().isRtlSubtype());
        }
    }

    // TODO[IL]: Move this out of LatinIME.
    public void getSuggestedWords(final int inputStyle, final int sequenceNumber,
            final OnGetSuggestedWordsCallback callback) {
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        if (keyboard == null) {
            callback.onGetSuggestedWords(SuggestedWords.getEmptyInstance());
            return;
        }
        mInputLogic.getSuggestedWords(mSettings.getCurrent(), keyboard,
                mKeyboardSwitcher.getKeyboardShiftMode(), inputStyle, sequenceNumber, callback);
    }

    @Override
    public void showSuggestionStrip(final SuggestedWords suggestedWords) {
        if (suggestedWords.isEmpty()) {
            setNeutralSuggestionStrip();
        } else {
            setSuggestedWords(mInputLogic.withRawTypedWordFirst(
                    mSettings.getCurrent(), suggestedWords));
        }
        // Cache the auto-correction in accessibility code so we can speak it if the user
        // touches a key that will insert it.
        AccessibilityUtils.getInstance().setAutoCorrection(suggestedWords);
    }

    // Called from {@link SuggestionStripView} through the {@link SuggestionStripView#Listener}
    // interface
    @Override
    public void pickSuggestionManually(final SuggestedWordInfo suggestionInfo) {
        if (mEmojiSearchController != null && mEmojiSearchController.isActive()) {
            mEmojiSearchController.commitPicked(suggestionInfo);
            return;
        }
        final InputTransaction completeInputTransaction = mInputLogic.onPickSuggestionManually(
                mSettings.getCurrent(), suggestionInfo,
                mKeyboardSwitcher.getKeyboardShiftMode(),
                mKeyboardSwitcher.getCurrentKeyboardScriptId(),
                mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
    }

    public void clearSuggestionStrip() {
        if (mSuggestionStripView != null) {
            mSuggestionStripView.setSuggestions(SuggestedWords.getEmptyInstance(), false);
        }
    }

    public void onKeyboardAlphabetnessChanged(final boolean isAlphabetKeyboard) {
        if (isAlphabetKeyboard) {
            mHandler.postResumeSuggestions(true /* shouldDelay */);
        } else {
            clearSuggestionStrip();
        }
    }

    private static final long RECENT_CLIPBOARD_CHIP_WINDOW_MILLIS = TimeUnit.MINUTES.toMillis(1);

    private void maybeShowRecentClipboardChip() {
        if (!hasSuggestionStripView() || !onEvaluateInputViewShown()) {
            return;
        }
        final SettingsValues currentSettings = mSettings.getCurrent();
        if (!currentSettings.mClipboardEnabled || !currentSettings.mClipboardRecentChipEnabled
                || currentSettings.mInputAttributes.mIsPasswordField) {
            return;
        }
        final ClipboardHistoryEntry entry =
                mClipboardHistoryManager.getRecentEntry(RECENT_CLIPBOARD_CHIP_WINDOW_MILLIS);
        if (entry == null) {
            return;
        }
        if (entry.isImage() && !editorSupportsImagePaste(entry.mMimeType)) {
            return;
        }
        mSuggestionStripView.updateVisibility(true, isFullscreenMode());
        mSuggestionStripView.showClipboardChip(entry);
    }

    // Called from {@link SuggestionStripView} through the {@link SuggestionStripView#Listener}
    // interface
    @Override
    public void onClipboardChipClicked(final ClipboardHistoryEntry entry) {
        pasteClipboardEntry(entry);
    }

    // Called from {@link ClipboardHistoryView} through the
    // {@link ClipboardHistoryView.OnClipboardEntryClickedListener} interface
    @Override
    public void onClipboardEntryClicked(final ClipboardHistoryEntry entry) {
        pasteClipboardEntry(entry);
        if (mKeyboardSwitcher.isShowingClipboardHistory()) {
            onCodeInput(Constants.CODE_ALPHA_FROM_CLIPBOARD, Constants.NOT_A_COORDINATE,
                    Constants.NOT_A_COORDINATE, false /* isKeyRepeat */);
        }
    }

    private void pasteClipboardEntry(final ClipboardHistoryEntry entry) {
        if (hasSuggestionStripView()) {
            mSuggestionStripView.dismissClipboardChip();
        }
        if (entry.isImage()) {
            commitClipboardImage(entry);
        } else if (entry.mText != null) {
            mInputLogic.onPasteClipboardText(mSettings.getCurrent(), entry.mText, mHandler);
        }
    }

    private boolean editorSupportsImagePaste(final String mimeType) {
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        if (editorInfo == null || mimeType == null) {
            return false;
        }
        for (final String supported : EditorInfoCompat.getContentMimeTypes(editorInfo)) {
            if (ClipDescription.compareMimeTypes(mimeType, supported)) {
                return true;
            }
        }
        return false;
    }

    private void commitClipboardImage(final ClipboardHistoryEntry entry) {
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        final InputConnection inputConnection = getCurrentInputConnection();
        if (editorInfo == null || inputConnection == null) {
            return;
        }
        final Uri contentUri = mClipboardHistoryManager.contentUriFor(entry);
        final InputContentInfoCompat inputContentInfo = new InputContentInfoCompat(contentUri,
                new ClipDescription(getString(R.string.clipboard_image_description),
                        new String[] { entry.mMimeType }),
                null /* linkUri */);
        int flags = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            flags |= InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION;
        } else {
            // Below API 25 the androidx protocol cannot grant on our behalf.
            grantUriPermission(editorInfo.packageName, contentUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        InputConnectionCompat.commitContent(inputConnection, editorInfo, inputContentInfo, flags,
                null /* opts */);
    }

    // This will show either an empty suggestion strip (if prediction is enabled) or
    // punctuation suggestions (if it's disabled).
    @Override
    public void setNeutralSuggestionStrip() {
        final SettingsValues currentSettings = mSettings.getCurrent();
        final SuggestedWords neutralSuggestions = currentSettings.mBigramPredictionEnabled
                ? SuggestedWords.getEmptyInstance()
                : currentSettings.mSpacingAndPunctuations.mSuggestPuncList;
        setSuggestedWords(neutralSuggestions);
    }

    public void invalidateHardwareInscriptMap() {
        mHardwareInscriptMap = null;
    }

    // Outside LatinIME, only used by the {@link InputTestsBase} test suite.
    @UsedForTesting
    void loadKeyboard() {
        // Since we are switching languages, the most urgent thing is to let the keyboard graphics
        // update. LoadKeyboard does that, but we need to wait for buffer flip for it to be on
        // the screen. Anything we do right now will delay this, so wait until the next frame
        // before we do the rest, like reopening dictionaries and updating suggestions. So we
        // post a message.
        mHandler.postReopenDictionaries();
        loadSettings();
        if (mKeyboardSwitcher.getMainKeyboardView() != null) {
            // Reload keyboard because the current language has been changed.
            mKeyboardSwitcher.loadKeyboard(getCurrentInputEditorInfo(), mSettings.getCurrent(),
                    getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        }
    }

    /**
     * After an input transaction has been executed, some state must be updated. This includes
     * the shift state of the keyboard and suggestions. This method looks at the finished
     * inputTransaction to find out what is necessary and updates the state accordingly.
     * @param inputTransaction The transaction that has been executed.
     */
    private void updateStateAfterInputTransaction(final InputTransaction inputTransaction) {
        switch (inputTransaction.getRequiredShiftUpdate()) {
        case InputTransaction.SHIFT_UPDATE_LATER:
            mHandler.postUpdateShiftState();
            break;
        case InputTransaction.SHIFT_UPDATE_NOW:
            mKeyboardSwitcher.requestUpdatingShiftState(getCurrentAutoCapsState(),
                    getCurrentRecapitalizeState());
            break;
        default: // SHIFT_NO_UPDATE
        }
        if (inputTransaction.requiresUpdateSuggestions()) {
            final int inputStyle;
            if (inputTransaction.mEvent.isSuggestionStripPress()) {
                // Suggestion strip press: no input.
                inputStyle = SuggestedWords.INPUT_STYLE_NONE;
            } else if (inputTransaction.mEvent.isGesture()) {
                inputStyle = SuggestedWords.INPUT_STYLE_TAIL_BATCH;
            } else {
                inputStyle = SuggestedWords.INPUT_STYLE_TYPING;
            }
            mHandler.postUpdateSuggestionStrip(inputStyle);
        }
        if (inputTransaction.didAffectContents()) {
            mSubtypeState.setCurrentSubtypeHasBeenUsed();
        }
    }

    private void hapticAndAudioFeedback(final int code, final int repeatCount) {
        final MainKeyboardView keyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (keyboardView != null && keyboardView.isInDraggingFinger()) {
            // No need to feedback while finger is dragging.
            return;
        }
        if (repeatCount > 0) {
            if (code == Constants.CODE_DELETE && !mInputLogic.mConnection.canDeleteCharacters()) {
                // No need to feedback when repeat delete key will have no effect.
                return;
            }
            // TODO: Use event time that the last feedback has been generated instead of relying on
            // a repeat count to thin out feedback.
            if (repeatCount % PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT == 0) {
                return;
            }
        }
        final AudioAndHapticFeedbackManager feedbackManager =
                AudioAndHapticFeedbackManager.getInstance();
        if (repeatCount == 0) {
            // TODO: Reconsider how to perform haptic feedback when repeating key.
            feedbackManager.performHapticFeedback(keyboardView);
        }
        feedbackManager.performAudioFeedback(code);
    }

    // Callback of the {@link KeyboardActionListener}. This is called when a key is depressed;
    // release matching call is {@link #onReleaseKey(int,boolean)} below.
    @Override
    public void onPressKey(final int primaryCode, final int repeatCount,
            final boolean isSinglePointer) {
        mKeyboardSwitcher.onPressKey(primaryCode, isSinglePointer, getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
        hapticAndAudioFeedback(primaryCode, repeatCount);
    }

    // Callback of the {@link KeyboardActionListener}. This is called when a key is released;
    // press matching call is {@link #onPressKey(int,int,boolean)} above.
    @Override
    public void onReleaseKey(final int primaryCode, final boolean withSliding) {
        mKeyboardSwitcher.onReleaseKey(primaryCode, withSliding, getCurrentAutoCapsState(),
                getCurrentRecapitalizeState());
    }

    private HardwareEventDecoder getHardwareKeyEventDecoder(final int deviceId) {
        final HardwareEventDecoder decoder = mHardwareEventDecoders.get(deviceId);
        if (null != decoder) return decoder;
        // TODO: create the decoder according to the specification
        final HardwareEventDecoder newDecoder = new HardwareKeyboardEventDecoder(deviceId);
        mHardwareEventDecoders.put(deviceId, newDecoder);
        return newDecoder;
    }

    // Hooks for hardware keyboard
    @Override
    public boolean onKeyDown(final int keyCode, final KeyEvent keyEvent) {
        if (mEmojiAltPhysicalKeyDetector == null) {
            mEmojiAltPhysicalKeyDetector = new EmojiAltPhysicalKeyDetector(
                    getApplicationContext().getResources());
        }
        mEmojiAltPhysicalKeyDetector.onKeyDown(keyEvent);
        if (!mSettings.getCurrent().mPhysicalKeyboardEnabled) {
            return super.onKeyDown(keyCode, keyEvent);
        }
        if (keyCode == KeyEvent.KEYCODE_SPACE && keyEvent.isCtrlPressed()) {
            switchToNextSubtype();
            return true;
        }
        Event event = getHardwareKeyEventDecoder(
                keyEvent.getDeviceId()).decodeHardwareKey(keyEvent);
        final String layoutSet = mRichImm.getCurrentSubtype().getKeyboardLayoutSetName();
        if (layoutSet != null && layoutSet.contains("inscript")
                && event.mCodePoint > 0 && keyCode != KeyEvent.KEYCODE_ENTER
                && !keyEvent.isCtrlPressed() && !keyEvent.isAltPressed()) {
            if (mHardwareInscriptMap == null) {
                mHardwareInscriptMap = new HardwareInscriptMap(
                        mKeyboardSwitcher.getKeyboardForAlphabetElement(),
                        mKeyboardSwitcher.getKeyboardForShiftedElement());
            }
            final int mapped = mHardwareInscriptMap.map(keyCode, keyEvent.isShiftPressed());
            if (mapped != Event.NOT_A_CODE_POINT) {
                event = Event.createHardwareKeypressEvent(mapped, keyCode, null /* next */,
                        keyEvent.getRepeatCount() != 0);
            }
        }
        // If the event is not handled by LatinIME, we just pass it to the parent implementation.
        // If it's handled, we return true because we did handle it.
        if (event.isHandled()) {
            final InputTransaction completeInputTransaction =
                    mInputLogic.onCodeInput(mSettings.getCurrent(), event,
                            mKeyboardSwitcher.getKeyboardShiftMode(),
                            // TODO: this is not necessarily correct for a hardware keyboard right now
                            mKeyboardSwitcher.getCurrentKeyboardScriptId(),
                            mHandler);
            updateStateAfterInputTransaction(completeInputTransaction);
            return true;
        }
        return super.onKeyDown(keyCode, keyEvent);
    }

    @Override
    public boolean onKeyUp(final int keyCode, final KeyEvent keyEvent) {
        if (mEmojiAltPhysicalKeyDetector == null) {
            mEmojiAltPhysicalKeyDetector = new EmojiAltPhysicalKeyDetector(
                    getApplicationContext().getResources());
        }
        mEmojiAltPhysicalKeyDetector.onKeyUp(keyEvent);
        if (!mSettings.getCurrent().mPhysicalKeyboardEnabled) {
            return super.onKeyUp(keyCode, keyEvent);
        }
        final long keyIdentifier = keyEvent.getDeviceId() << 32 + keyEvent.getKeyCode();
        if (mInputLogic.mCurrentlyPressedHardwareKeys.remove(keyIdentifier)) {
            return true;
        }
        return super.onKeyUp(keyCode, keyEvent);
    }

    // onKeyDown and onKeyUp are the main events we are interested in. There are two more events
    // related to handling of hardware key events that we may want to implement in the future:
    // boolean onKeyLongPress(final int keyCode, final KeyEvent event);
    // boolean onKeyMultiple(final int keyCode, final int count, final KeyEvent event);

    // receive ringer mode change.
    private final BroadcastReceiver mRingerModeChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            final String action = intent.getAction();
            if (action.equals(AudioManager.RINGER_MODE_CHANGED_ACTION)) {
                AudioAndHapticFeedbackManager.getInstance().onRingerModeChanged();
            }
        }
    };

    @Override
    public void launchSettings() {
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        requestHideSelf(0);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        final Intent intent = new Intent();
        intent.setClass(LatinIME.this, SettingsActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivityOnTheSameDisplay(intent);
    }

    @Override
    public void onCompanionToggleClicked() {
        final SharedPreferences prefs = PreferenceManagerCompat.getDeviceSharedPreferences(this);
        Settings.writeCompanionEnabled(prefs, !Settings.readCompanionEnabled(prefs));
        updateCompanionVarnam(mRichImm.getCurrentSubtypeLocale());
    }

    @Override
    public void onHardwareKeyboardToggleClicked() {
        final boolean expanded = !mKeyboardSwitcher.isHardwareKeyboardExpanded();
        mKeyboardSwitcher.setHardwareKeyboardExpanded(expanded);
        mKeyboardSwitcher.loadKeyboard(getCurrentInputEditorInfo(), mSettings.getCurrent(),
                getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        pushHardwareToggleState();
    }

    private void pushHardwareToggleState() {
        if (mSuggestionStripView == null) {
            return;
        }
        final SettingsValues settingsValues = mSettings.getCurrent();
        final boolean visible = settingsValues.mPhysicalKeyboardEnabled
                && settingsValues.mHasHardwareKeyboard;
        mSuggestionStripView.setHardwareToggleState(
                visible, mKeyboardSwitcher.isHardwareKeyboardExpanded());
    }

    @Override
    public void launchCompanionSettings() {
        launchSettingsScreen(LanguageSettingsFragment.class);
    }

    private void launchSettingsScreen(Class<?> screen) {
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        requestHideSelf(0);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        final Intent intent = new Intent(LatinIME.this, SettingsActivity.class);
        intent.putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT,
                screen.getName());
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivityOnTheSameDisplay(intent);
    }

    /**
     * Starts {@link android.app.Activity} on the same display where the IME is shown.
     *
     * @param intent {@link Intent} to be used to start {@link android.app.Activity}.
     */
    private void startActivityOnTheSameDisplay(Intent intent) {
        // Note that WindowManager#getDefaultDisplay() returns the display ID associated with the
        // Context from which the WindowManager instance was obtained. Therefore the following code
        // returns the display ID for the window where the IME is shown.
        final int currentDisplayId = ((WindowManager) getSystemService(Context.WINDOW_SERVICE))
                .getDefaultDisplay().getDisplayId();

        startActivity(intent,
                ActivityOptions.makeBasic().setLaunchDisplayId(currentDisplayId).toBundle());
    }

    private void dismissVoicePrompt() {
        if (mVoicePrompt != null) {
            mVoicePrompt.dismiss();
            mVoicePrompt = null;
        }
    }

    public boolean useLocalVoiceInput() {
        return VoiceTyping.Companion.getPREVIEW() && !"system".equals(
                PreferenceManagerCompat.getDeviceSharedPreferences(this)
                        .getString(Settings.PREF_VOICE_PROVIDER, "local"));
    }

    private void handleVoiceKey() {
        if (!isInputViewShown() || isShowingOptionDialog()
                || !mSettings.getCurrent().mShowsVoiceInputKey) return;
        if (!useLocalVoiceInput()) {
            if (mRichImm.isShortcutImeReady()) {
                mRichImm.switchToShortcutIme(this);
            } else {
                android.widget.Toast.makeText(this, R.string.voice_input_disabled_summary,
                        android.widget.Toast.LENGTH_LONG).show();
            }
            return;
        }
        final Locale locale = mRichImm.getCurrentSubtypeLocale();
        final String code = locale.getLanguage();
        final VoiceTyping voice = VoiceTyping.forLanguage(code);
        if (voice == null) {
            android.widget.Toast.makeText(this, R.string.voice_unsupported,
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (VoiceDownloads.state(code).getInstalled() > 0) {
            launchLocalVoice(code);
            return;
        }

        final EditorInfo editor = getCurrentInputEditorInfo();
        final android.view.inputmethod.InputConnection connection = getCurrentInputConnection();
        if (editor == null || connection == null) return;
        final String message = getString(VoiceDownloads.needsReplacement(code)
                ? R.string.voice_replace_prompt : R.string.voice_download_prompt, voice.getSizeMb());
        final androidx.appcompat.app.AlertDialog prompt = new MaterialAlertDialogBuilder(pickerDialogContext())
                .setTitle(getString(R.string.voice_prompt_title, locale.getDisplayLanguage()))
                .setMessage(message)
                .setNegativeButton(R.string.voice_not_now, null)
                .setPositiveButton(R.string.language_pack_download, null)
                .setNeutralButton(R.string.go_to_settings, (dialog, which) -> {
                    dismissVoicePrompt();
                    launchSettingsScreen(org.smc.inputmethod.indic.settings.VoiceSettingsFragment.class);
                }).create();
        prompt.getWindow().setGravity(Gravity.BOTTOM);

        // Only this still-open microphone request may start recording. Never start
        // from a background download, a replaced editor or a dismissed dialog.
        final Runnable start = () -> {
            if (mVoicePrompt != prompt || !prompt.isShowing()) return;
            dismissVoicePrompt();
            if (isInputViewShown() && editor == getCurrentInputEditorInfo()
                    && connection == getCurrentInputConnection() && useLocalVoiceInput()
                    && mSettings.getCurrent().mShowsVoiceInputKey
                    && code.equals(mRichImm.getCurrentSubtypeLocale().getLanguage())
                    && VoiceDownloads.state(code).getInstalled() > 0) {
                launchLocalVoice(code);
            }
        };
        final Runnable refresh = () -> {
            if (mVoicePrompt != prompt || !prompt.isShowing()) return;
            final VoiceDownloads.State state = VoiceDownloads.state(code);
            final boolean busy = state.getBusy();
            final boolean ready = !busy && state.getInstalled() > 0;
            final android.widget.Button action = prompt.getButton(DialogInterface.BUTTON_POSITIVE);
            prompt.getButton(DialogInterface.BUTTON_NEUTRAL).setVisibility(busy ? View.VISIBLE : View.GONE);
            prompt.getButton(DialogInterface.BUTTON_NEGATIVE).setVisibility(
                    busy || ready ? View.GONE : View.VISIBLE);

            action.setText(busy ? R.string.cancel : state.getFailed()
                    ? R.string.voice_retry : R.string.language_pack_download);
            if (ready) {
                prompt.setMessage(getString(R.string.voice_prompt_ready));
                if (action.getVisibility() == View.VISIBLE) {
                    action.setVisibility(View.GONE);
                    mHandler.postDelayed(start, 600);
                }
            } else {
                action.setVisibility(View.VISIBLE);
                mHandler.removeCallbacks(start);
                prompt.setMessage(busy || state.getFailed() ? state.status(this) : message);
            }
        };
        prompt.setOnShowListener(dialog -> {
            prompt.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (VoiceDownloads.state(code).getBusy()) {
                    dismissVoicePrompt();
                    VoiceDownloads.cancel(code);
                } else {
                    VoiceDownloads.request(code);
                }
            });
            VoiceDownloads.observe(refresh);
            refresh.run();
        });
        prompt.setOnDismissListener(dialog -> {
            mHandler.removeCallbacks(start);
            VoiceDownloads.detach(refresh);
            if (mVoicePrompt == prompt) mVoicePrompt = null;
            if (mOptionsDialog == prompt) mOptionsDialog = null;
        });
        mVoicePrompt = prompt;
        showOptionDialog(prompt);
    }

    private Context pickerDialogContext() {
        final Context kbContext = mKeyboardSwitcher.getThemeContext();
        final TypedValue value = new TypedValue();
        if (kbContext != null
                && kbContext.getTheme().resolveAttribute(R.attr.md3Primary, value, true)) {
            return new ContextThemeWrapper(kbContext, R.style.Theme_IndicKeyboard_Picker);
        }
        return new ContextThemeWrapper(this, R.style.Theme_IndicKeyboard_Settings);
    }

    private void showEnabledSubtypePicker(final List<InputMethodSubtype> subtypes,
            final boolean hasOtherImes) {
        final MaterialAlertDialogBuilder builder =
                new MaterialAlertDialogBuilder(pickerDialogContext());
        final Context context = builder.getContext();
        final IBinder token = getWindow().getWindow().getAttributes().token;
        final InputMethodSubtype current =
                mRichImm.getInputMethodManager().getCurrentInputMethodSubtype();
        final String currentKey =
                (current != null) ? SubtypeLocaleUtils.getSubtypeKey(current) : null;

        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPaddingRelative(0, dpToPx(context, 12), 0, 0);
        final ScrollView scrollView = new ScrollView(context);
        scrollView.addView(content);

        final Dialog dialog = builder
                .setTitle(R.string.language_selection_title)
                .setView(scrollView)
                .create();

        for (final InputMethodSubtype subtype : subtypes) {
            content.addView(createPickerRow(context,
                    KeyboardLanguages.getNativeDisplayName(this, subtype),
                    SubtypeLocaleUtils.getSubtypeKey(subtype).equals(currentKey),
                    false /* indented */,
                    new SubtypeSwitcher(dialog, token, null /* this ime */, subtype)));
        }

        final TextView addRow = createPickerRow(context, getString(R.string.add_more_languages),
                false /* checked */, false /* indented */, new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                dialog.dismiss();
                final Intent intent = new Intent(LatinIME.this, SettingsActivity.class);
                intent.putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT,
                        LanguageSettingsFragment.class.getName());
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
            }
        });
        final Drawable addIcon = context.getDrawable(R.drawable.ic_add).mutate();
        addIcon.setTint(addRow.getCurrentTextColor());
        addRow.setCompoundDrawablePadding(dpToPx(context, 16));
        addRow.setCompoundDrawablesRelativeWithIntrinsicBounds(addIcon, null, null, null);
        content.addView(addRow);

        if (hasOtherImes) {
            final LinearLayout othersContainer = new LinearLayout(context);
            othersContainer.setOrientation(LinearLayout.VERTICAL);
            othersContainer.setVisibility(View.GONE);
            final ImageView caret = new ImageView(context);
            caret.setImageResource(R.drawable.ic_expand_more);
            final View expander = createExpanderRow(context,
                    getString(R.string.switch_other_keyboards), caret);
            expander.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(final View v) {
                    final boolean show = othersContainer.getVisibility() != View.VISIBLE;
                    if (show && othersContainer.getChildCount() == 0) {
                        addOtherImeRows(context, othersContainer, dialog, token);
                    }
                    othersContainer.setVisibility(show ? View.VISIBLE : View.GONE);
                    caret.setRotation(show ? 180f : 0f);
                }
            });
            content.addView(expander);
            content.addView(othersContainer);
        }

        dialog.setCancelable(true /* cancelable */);
        dialog.setCanceledOnTouchOutside(true /* cancelable */);
        showOptionDialog(dialog);
    }

    private void addOtherImeRows(final Context context, final LinearLayout container,
            final Dialog dialog, final IBinder token) {
        final InputMethodManager imm = mRichImm.getInputMethodManager();
        final String myId = mRichImm.getInputMethodIdOfThisIme();
        for (final InputMethodInfo imi : imm.getEnabledInputMethodList()) {
            if (imi.getId().equals(myId)) {
                continue;
            }
            final CharSequence imeLabel = imi.loadLabel(getPackageManager());
            container.addView(createHeaderRow(context, imeLabel));
            final List<InputMethodSubtype> imeSubtypes =
                    imm.getEnabledInputMethodSubtypeList(imi, true /* allowsImplicit */);
            // Subtypes without a display name can't be told apart, so they collapse into a
            // single row that switches to the IME and lets it pick the subtype.
            boolean addedSubtypeRow = false;
            for (final InputMethodSubtype subtype : imeSubtypes) {
                final CharSequence name = subtype.getDisplayName(
                        context, imi.getPackageName(), imi.getServiceInfo().applicationInfo);
                if (TextUtils.isEmpty(name) || name.toString().trim().isEmpty()) {
                    continue;
                }
                container.addView(createPickerRow(context, name, false /* checked */,
                        true /* indented */,
                        new SubtypeSwitcher(dialog, token, imi.getId(), subtype)));
                addedSubtypeRow = true;
            }
            if (!addedSubtypeRow) {
                container.addView(createPickerRow(context, imeLabel, false /* checked */,
                        true /* indented */,
                        new SubtypeSwitcher(dialog, token, imi.getId(), null /* no subtype */)));
            }
        }
    }

    private final class SubtypeSwitcher implements View.OnClickListener {
        private final Dialog mDialog;
        private final IBinder mToken;
        private final String mImiId; // null means this IME
        private final InputMethodSubtype mSubtype; // null means switch IME without a subtype

        SubtypeSwitcher(final Dialog dialog, final IBinder token, final String imiId,
                final InputMethodSubtype subtype) {
            mDialog = dialog;
            mToken = token;
            mImiId = imiId;
            mSubtype = subtype;
        }

        @Override
        public void onClick(final View v) {
            mDialog.dismiss();
            final InputMethodManager imm = mRichImm.getInputMethodManager();
            final String id = (mImiId != null) ? mImiId : mRichImm.getInputMethodIdOfThisIme();
            if (mSubtype != null) {
                imm.setInputMethodAndSubtype(mToken, id, mSubtype);
            } else {
                imm.setInputMethod(mToken, id);
            }
        }
    }

    private static TextView createPickerRow(final Context context, final CharSequence text,
            final boolean checked, final boolean indented, final View.OnClickListener onClick) {
        final TextView row = new TextView(context);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        row.setText(text);
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(dpToPx(context, 72));
        row.setPaddingRelative(dpToPx(context, indented ? 40 : 24), dpToPx(context, 20),
                dpToPx(context, 24), dpToPx(context, 20));
        row.setClickable(true);
        if (checked) {
            final int accent = resolveColor(context, androidx.appcompat.R.attr.colorPrimary);
            final GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dpToPx(context, 12));
            background.setColor((accent & 0x00FFFFFF) | 0x33000000 /* ~20% alpha */);
            row.setBackground(background);
            row.setTextColor(accent);
            final Drawable check = context.getDrawable(R.drawable.ic_check).mutate();
            check.setTint(accent);
            row.setCompoundDrawablePadding(dpToPx(context, 12));
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, check, null);
        } else {
            row.setTextColor(resolveColor(context,
                    com.google.android.material.R.attr.colorOnSurface));
            row.setBackgroundResource(
                    resolveAttr(context, android.R.attr.selectableItemBackground));
        }
        row.setOnClickListener(onClick);
        return row;
    }

    private static View createExpanderRow(final Context context, final CharSequence text,
            final ImageView caret) {
        final LinearLayout row = new LinearLayout(context);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setBackgroundResource(resolveAttr(context, android.R.attr.selectableItemBackground));
        row.setMinimumHeight(dpToPx(context, 72));
        row.setPaddingRelative(dpToPx(context, 24), dpToPx(context, 20),
                dpToPx(context, 16), dpToPx(context, 20));
        final TextView label = new TextView(context);
        label.setText(text);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        label.setTextColor(resolveColor(context,
                com.google.android.material.R.attr.colorOnSurface));
        row.addView(label, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        caret.setColorFilter(label.getCurrentTextColor());
        row.addView(caret);
        return row;
    }

    private static TextView createHeaderRow(final Context context, final CharSequence text) {
        final TextView header = new TextView(context);
        header.setLayoutParams(new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        header.setText(text);
        header.setAllCaps(true);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        header.setTextColor(resolveColor(context, androidx.appcompat.R.attr.colorPrimary));
        header.setPaddingRelative(dpToPx(context, 24), dpToPx(context, 14),
                dpToPx(context, 24), dpToPx(context, 4));
        return header;
    }

    private static int dpToPx(final Context context, final int dp) {
        return Math.round(dp * context.getResources().getDisplayMetrics().density);
    }

    private static int resolveAttr(final Context context, final int attr) {
        final TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attr, value, true);
        return value.resourceId;
    }

    @SuppressWarnings("deprecation")
    private static int resolveColor(final Context context, final int attr) {
        final TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attr, value, true);
        if (value.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && value.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return value.data;
        }
        return context.getResources().getColor(value.resourceId);
    }

    private org.smc.inputmethod.indic.voice.LocalVoiceInput mLocalVoice;

    private void cancelLocalVoice() {
        if (mLocalVoice != null) mLocalVoice.cancel();
    }

    private void setLocalVoiceScreenAwake(boolean awake) {
        // Scoped to the visible IME window: no wake lock, permission or system timeout change.
        final android.app.Dialog dialog = getWindow();
        final android.view.Window window = dialog == null ? null : dialog.getWindow();
        if (window == null) return;
        if (awake) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void launchLocalVoice(String code) {
        if (mSuggestionStripView == null) return;
        if (mLocalVoice == null) mLocalVoice = new org.smc.inputmethod.indic.voice.LocalVoiceInput(this,
                new org.smc.inputmethod.indic.voice.LocalVoiceInput.Host() {
            public EditorInfo editor() { return getCurrentInputEditorInfo(); }
            public android.view.inputmethod.InputConnection connection() { return getCurrentInputConnection(); }
            public void status(String text, boolean canStop, Runnable stop, Runnable cancel) { }
            public void toolbar(org.smc.inputmethod.indic.voice.LocalVoiceInput.State state, Runnable stop, Runnable pause) {
                setLocalVoiceScreenAwake(state != org.smc.inputmethod.indic.voice.LocalVoiceInput.State.PAUSED
                        && state != org.smc.inputmethod.indic.voice.LocalVoiceInput.State.FINISHING);
                if (mSuggestionStripView != null) mSuggestionStripView.showLocalVoiceStatus(state,stop,pause);
            }
            public void level(float level) {
                if (mSuggestionStripView != null) mSuggestionStripView.setLocalVoiceLevel(level);
            }
            public void prepareComposition() { mInputLogic.finishInput(); }
            public void compositionEnded() {
                android.view.inputmethod.InputConnection c=getCurrentInputConnection();
                if(c==null)return;
                android.view.inputmethod.ExtractedText t=c.getExtractedText(new android.view.inputmethod.ExtractedTextRequest(),0);
                if(t!=null)mInputLogic.mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                        t.startOffset+t.selectionStart,t.startOffset+t.selectionEnd,false);
            }
            public void hideStatus() {
                setLocalVoiceScreenAwake(false);
                if (mSuggestionStripView != null) mSuggestionStripView.hideLocalVoiceStatus();
            }
            public void insert(String text) { onTextInput(text); }
        });
        mLocalVoice.start(code);
    }

    private void showSubtypeSelectorAndSettings() {
        final MaterialAlertDialogBuilder builder =
                new MaterialAlertDialogBuilder(pickerDialogContext());
        final Context context = builder.getContext();

        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPaddingRelative(0, dpToPx(context, 12), 0, 0);
        final ScrollView scrollView = new ScrollView(context);
        scrollView.addView(content);

        final Dialog dialog = builder
                .setTitle(R.string.english_ime_input_options)
                .setView(scrollView)
                .create();

        content.addView(createPickerRow(context, getString(R.string.language_selection_title),
                false /* checked */, false /* indented */, new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                dialog.dismiss();
                final Intent intent = new Intent(LatinIME.this, SettingsActivity.class);
                intent.putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT,
                        LanguageSettingsFragment.class.getName());
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
            }
        }));
        content.addView(createPickerRow(context, getString(R.string.settings_screen_theme),
                false /* checked */, false /* indented */, new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                dialog.dismiss();
                final Intent intent = new Intent(LatinIME.this, SettingsActivity.class);
                intent.putExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT,
                        ThemeSettingsFragment.class.getName());
                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
            }
        }));
        content.addView(createPickerRow(context,
                getString(ApplicationUtils.getActivityTitleResId(this, SettingsActivity.class)),
                false /* checked */, false /* indented */, new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                dialog.dismiss();
                launchSettings();
            }
        }));

        dialog.setCancelable(true /* cancelable */);
        dialog.setCanceledOnTouchOutside(true /* cancelable */);
        showOptionDialog(dialog);
    }

    // TODO: Move this method out of {@link LatinIME}.
    private void showOptionDialog(final Dialog dialog) {
        final IBinder windowToken = mKeyboardSwitcher.getMainKeyboardView().getWindowToken();
        if (windowToken == null) {
            return;
        }

        final Window window = dialog.getWindow();
        final WindowManager.LayoutParams lp = window.getAttributes();
        lp.token = windowToken;
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        window.setAttributes(lp);
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);

        mOptionsDialog = dialog;
        dialog.show();
    }

    @UsedForTesting
    SuggestedWords getSuggestedWordsForTest() {
        // You may not use this method for anything else than debug
        return DebugFlags.DEBUG_ENABLED ? mInputLogic.mSuggestedWords : null;
    }

    // DO NOT USE THIS for any other purpose than testing. This is information private to LatinIME.
    @UsedForTesting
    void waitForLoadingDictionaries(final long timeout, final TimeUnit unit)
            throws InterruptedException {
        mDictionaryFacilitator.waitForLoadingDictionariesForTesting(timeout, unit);
    }

    // DO NOT USE THIS for any other purpose than testing. This can break the keyboard badly.
    @UsedForTesting
    void replaceDictionariesForTest(final Locale locale) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mDictionaryFacilitator.resetDictionaries(this, locale,
            settingsValues.mUseContactsDict, settingsValues.mUsePersonalizedDicts,
            false /* forceReloadMainDictionary */,
            settingsValues.mAccount, "", /* dictionaryNamePrefix */
            this /* DictionaryInitializationListener */);
    }

    // DO NOT USE THIS for any other purpose than testing.
    @UsedForTesting
    void clearPersonalizedDictionariesForTest() {
        mDictionaryFacilitator.clearUserHistoryDictionary(this);
    }

    @UsedForTesting
    List<InputMethodSubtype> getEnabledSubtypesForTest() {
        return (mRichImm != null) ? mRichImm.getMyEnabledInputMethodSubtypeList(
                true /* allowsImplicitlySelectedSubtypes */) : new ArrayList<InputMethodSubtype>();
    }

    public void dumpDictionaryForDebug(final String dictName) {
        if (!mDictionaryFacilitator.isActive()) {
            resetDictionaryFacilitatorIfNecessary();
        }
        mDictionaryFacilitator.dumpDictionaryForDebug(dictName);
    }

    public void debugDumpStateAndCrashWithException(final String context) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        final StringBuilder s = new StringBuilder(settingsValues.toString());
        s.append("\nAttributes : ").append(settingsValues.mInputAttributes)
                .append("\nContext : ").append(context);
        throw new RuntimeException(s.toString());
    }

    @Override
    protected void dump(final FileDescriptor fd, final PrintWriter fout, final String[] args) {
        super.dump(fd, fout, args);

        final Printer p = new PrintWriterPrinter(fout);
        p.println("LatinIME state :");
        p.println("  VersionCode = " + ApplicationUtils.getVersionCode(this));
        p.println("  VersionName = " + ApplicationUtils.getVersionName(this));
        final Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        final int keyboardMode = keyboard != null ? keyboard.mId.mMode : -1;
        p.println("  Keyboard mode = " + keyboardMode);
        final SettingsValues settingsValues = mSettings.getCurrent();
        p.println(settingsValues.dump());
        p.println(mDictionaryFacilitator.dump(this /* context */));
        // TODO: Dump all settings values
    }

    public boolean shouldSwitchToOtherInputMethods() {
        // TODO: Revisit here to reorganize the settings. Probably we can/should use different
        // strategy once the implementation of
        // {@link InputMethodManager#shouldOfferSwitchingToNextInputMethod} is defined well.
        final boolean fallbackValue = mSettings.getCurrent().mIncludesOtherImesInLanguageSwitchList;
        final IBinder token = getWindow().getWindow().getAttributes().token;
        if (token == null) {
            return fallbackValue;
        }
        return mRichImm.shouldOfferSwitchingToNextInputMethod(token, fallbackValue);
    }

    public boolean shouldShowLanguageSwitchKey() {
        return mSettings.getCurrent().isLanguageSwitchKeyEnabled();
    }

    public boolean shouldShowEmojiSwitchKey() {
        final boolean value = mSettings.getCurrent().isEmojiSwitchKeyEnabled();

        return value;
    }

    public boolean shouldShowNumberRow() {
        final boolean value = mSettings.getCurrent().isNumberRowEnabled();

        return value;
    }

    private void setNavigationBarVisibility(final boolean visible) {
        int color = visible ? Color.BLACK : Color.TRANSPARENT;
        Window window = getWindow().getWindow();
        // The window can be shown before the keyboard view is created, e.g. when the system
        // shows the IME window early on recent Android versions.
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        Drawable background = mainKeyboardView != null ? mainKeyboardView.getBackground() : null;
        if (background instanceof ColorDrawable) {
            window.setNavigationBarColor(((ColorDrawable) background).getColor());
        } else {
            window.setNavigationBarColor(color);
        }
        final View view = window.getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        view.setSystemUiVisibility(flags);
    }

    public void commitEmojiFromSearch(final String emoji) {
        final Event event = Event.createSoftwareTextEvent(emoji, Constants.CODE_OUTPUT_TEXT);
        final InputTransaction completeInputTransaction =
                mInputLogic.onTextInput(mSettings.getCurrent(), event,
                        mKeyboardSwitcher.getKeyboardShiftMode(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        addEmojiToRecentKeys(emoji);
    }

    public void addEmojiToRecentKeys(String emoji) {
        Settings.addEmojiToRecentKeys(PreferenceManagerCompat.getDeviceSharedPreferences(getBaseContext()), emoji);
        mKeyboardSwitcher.refreshRecentEmojis();
    }
}
