/*
 * Copyright (C) 2008 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.PowerManager;
import android.os.Message;
import android.os.Process;
import android.util.PrintWriterPrinter;
import android.util.Printer;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InlineSuggestion;
import android.view.inputmethod.InlineSuggestionsRequest;
import android.view.inputmethod.InlineSuggestionsResponse;
import android.view.inputmethod.InputMethodSubtype;

import helium314.keyboard.accessibility.AccessibilityUtils;
import helium314.keyboard.compat.ConfigurationCompatKt;
import helium314.keyboard.compat.EditorInfoCompatUtils;
import helium314.keyboard.compat.ImeCompat;
import helium314.keyboard.latin.vibevoice.PermissionActivity;
import helium314.keyboard.latin.vibevoice.VibeVoiceClient;
import helium314.keyboard.latin.vibevoice.VoiceSession;
import helium314.keyboard.latin.vibevoice.VibeVoiceDebugLogger;
import helium314.keyboard.latin.vibevoice.VibeVoiceListener;
import helium314.keyboard.latin.vibevoice.VoiceOverlay;
import helium314.keyboard.latin.vibevoice.VoiceSessionService;
import helium314.keyboard.latin.vibevoice.VoiceWaveView;
import helium314.keyboard.event.HapticEvent;
import helium314.keyboard.keyboard.KeyboardActionListener;
import helium314.keyboard.keyboard.KeyboardActionListenerImpl;
import helium314.keyboard.keyboard.KeyboardMode;
import helium314.keyboard.keyboard.emoji.EmojiPalettesView;
import helium314.keyboard.keyboard.emoji.EmojiSearchActivity;
import helium314.keyboard.keyboard.emoji.EmojiSearchActivityKt;
import helium314.keyboard.keyboard.internal.KeyboardIconsSet;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.common.InsetsOutlineProvider;
import helium314.keyboard.dictionarypack.DictionaryPackConstants;
import helium314.keyboard.event.Event;
import helium314.keyboard.event.InputTransaction;
import helium314.keyboard.keyboard.Keyboard;
import helium314.keyboard.keyboard.KeyboardId;
import helium314.keyboard.keyboard.KeyboardLayoutSet;
import helium314.keyboard.keyboard.KeyboardSwitcher;
import helium314.keyboard.keyboard.MainKeyboardView;
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo;
import helium314.keyboard.latin.common.ColorType;
import helium314.keyboard.latin.common.Constants;
import helium314.keyboard.latin.common.CoordinateUtils;
import helium314.keyboard.latin.common.InputPointers;
import helium314.keyboard.latin.common.ViewOutlineProviderUtilsKt;
import helium314.keyboard.latin.define.DebugFlags;
import helium314.keyboard.latin.inputlogic.InputLogic;
import helium314.keyboard.latin.personalization.PersonalizationHelper;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.settings.SettingsValues;
import helium314.keyboard.latin.suggestions.SuggestionStripView;
import helium314.keyboard.latin.suggestions.SuggestionStripViewAccessor;
import helium314.keyboard.latin.touchinputconsumer.GestureConsumer;
import helium314.keyboard.latin.utils.ColorUtilKt;
import helium314.keyboard.latin.utils.FloatingKeyboardUtils;
import helium314.keyboard.latin.utils.FoldableUtils;
import helium314.keyboard.latin.utils.GestureDataGatheringKt;
import helium314.keyboard.latin.utils.GestureDataGatheringSettings;
import helium314.keyboard.latin.utils.InlineAutofillUtils;
import helium314.keyboard.latin.utils.InputMethodPickerKt;
import helium314.keyboard.latin.utils.InputTypeUtils;
import helium314.keyboard.latin.utils.JniUtils;
import helium314.keyboard.latin.utils.KtxKt;
import helium314.keyboard.latin.utils.LeakGuardHandlerWrapper;
import helium314.keyboard.latin.utils.Log;
import helium314.keyboard.latin.utils.BackgroundGatheringCache;
import helium314.keyboard.latin.utils.RecapitalizeMode;
import helium314.keyboard.latin.utils.StatsUtils;
import helium314.keyboard.latin.utils.StatsUtilsManager;
import helium314.keyboard.latin.utils.SubtypeLocaleUtils;
import helium314.keyboard.latin.utils.SubtypeSettings;
import helium314.keyboard.latin.utils.SubtypeState;
import helium314.keyboard.latin.utils.ToolbarMode;
import helium314.keyboard.settings.SettingsActivity2;
import kotlin.Unit;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

/**
 * Input method implementation for Qwerty'ish keyboard.
 */
public class LatinIME extends InputMethodService implements
        SuggestionStripView.Listener, SuggestionStripViewAccessor,
        DictionaryFacilitator.DictionaryInitializationListener {
    static final String TAG = LatinIME.class.getSimpleName();
    private static final boolean TRACE = false;

    private static final int EXTENDED_TOUCHABLE_REGION_HEIGHT = 100;
    private static final int PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT = 2;
    private static final int PENDING_IMS_CALLBACK_DURATION_MILLIS = 800;
    /** An empty result after at least this much recording is reported; below it, it was a tap. */
    private static final long EMPTY_RESULT_WARN_MS = 3000L;
    static final long DELAY_WAIT_FOR_DICTIONARY_LOAD_MILLIS = TimeUnit.SECONDS.toMillis(2);
    static final long DELAY_DEALLOCATE_MEMORY_MILLIS = TimeUnit.SECONDS.toMillis(10);

    /**
     * The name of the scheme used by the Package Manager to warn of a new package
     * installation,
     * replacement or removal.
     */
    private static final String SCHEME_PACKAGE = "package";

    final Settings mSettings;
    public final KeyboardActionListener mKeyboardActionListener;
    private int mOriginalNavBarColor = 0;
    private int mOriginalNavBarFlags = 0;

    // UIHandler is needed when creating InputLogic
    public final UIHandler mHandler = new UIHandler(this);
    private DictionaryFacilitator mDictionaryFacilitator = // non-final for active gesture data gathering, revert when
                                                           // data gathering phase is done (end of 2026 latest)
            DictionaryFacilitatorProvider.getDictionaryFacilitator(false);
    private final DictionaryFacilitator mOriginalDictionaryFacilitator = mDictionaryFacilitator;
    final InputLogic mInputLogic = new InputLogic(this, this, mDictionaryFacilitator);

    // TODO: Move these {@link View}s to {@link KeyboardSwitcher}.
    private View mInputView;
    private InsetsOutlineProvider mInsetsUpdater;
    private SuggestionStripView mSuggestionStripView;

    private RichInputMethodManager mRichImm;
    final KeyboardSwitcher mKeyboardSwitcher;
    private final SubtypeState mSubtypeState = new SubtypeState((InputMethodSubtype subtype) -> {
        switchToSubtype(subtype);
        return Unit.INSTANCE;
    });
    private final StatsUtilsManager mStatsUtilsManager;
    // Working variable for {@link #startShowingInputView()} and
    // {@link #onEvaluateInputViewShown()}.
    private boolean mIsExecutingStartShowingInputView;

    // Used for re-initialize keyboard layout after onConfigurationChange.
    @Nullable
    private Context mDisplayContext;

    // Object for reacting to adding/removing a dictionary pack.
    private final BroadcastReceiver mDictionaryPackInstallReceiver = new DictionaryPackInstallBroadcastReceiver(this);

    private final BroadcastReceiver mDictionaryDumpBroadcastReceiver = new DictionaryDumpBroadcastReceiver(this);

    FoldableUtils.FoldableObserver foldableObserver;

    private final BroadcastReceiver mEmojiSearchReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            onEmojiSearchDone(intent);
        }
    };

    final static class RestartAfterDeviceUnlockReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            final String action = intent.getAction();
            // Restart the keyboard if credential encrypted storage is unlocked. This
            // reloads the
            // dictionary and other data from credential-encrypted storage (with the
            // onCreate()
            // method).
            if (Intent.ACTION_USER_UNLOCKED.equals(action)) {
                final int myPid = Process.myPid();
                Log.i(TAG, "Killing my process: pid=" + myPid);
                Process.killProcess(myPid);
            } else {
                Log.e(TAG, "Unexpected intent " + intent);
            }
        }
    }

    final RestartAfterDeviceUnlockReceiver mRestartAfterDeviceUnlockReceiver = new RestartAfterDeviceUnlockReceiver();

    private AlertDialog mOptionsDialog;

    private final boolean mIsHardwareAcceleratedDrawingEnabled;

    private GestureConsumer mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;

    private final ClipboardHistoryManager mClipboardHistoryManager = new ClipboardHistoryManager(this);

    public static final class UIHandler extends LeakGuardHandlerWrapper<LatinIME> {
        private static final int MSG_UPDATE_SHIFT_STATE = 0;
        private static final int MSG_PENDING_IMS_CALLBACK = 1;
        private static final int MSG_UPDATE_SUGGESTION_STRIP = 2;
        private static final int MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS = 3;
        private static final int MSG_RESUME_SUGGESTIONS = 4;
        private static final int MSG_REOPEN_DICTIONARIES = 5;
        private static final int MSG_UPDATE_TAIL_BATCH_INPUT_COMPLETED = 6;
        private static final int MSG_RESET_CACHES = 7;
        private static final int MSG_WAIT_FOR_DICTIONARY_LOAD = 8;
        private static final int MSG_DEALLOCATE_MEMORY = 9;
        private static final int MSG_SWITCH_LANGUAGE_AUTOMATICALLY = 10;
        // Update this when adding new messages
        private static final int MSG_LAST = MSG_SWITCH_LANGUAGE_AUTOMATICALLY;

        private static final int ARG1_NOT_GESTURE_INPUT = 0;
        private static final int ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT = 1;
        private static final int ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT = 2;
        private static final int ARG2_UNUSED = 0;
        private static final int ARG1_TRUE = 1;

        private int mDelayInMillisecondsToUpdateSuggestions;
        private int mDelayInMillisecondsToUpdateShiftState;

        public UIHandler(@NonNull final LatinIME ownerInstance) {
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
        public void handleMessage(@NonNull final Message msg) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            switch (msg.what) {
                case MSG_UPDATE_SUGGESTION_STRIP:
                    cancelUpdateSuggestionStrip();
                    latinIme.mInputLogic.performUpdateSuggestionStripSync(
                            latinIme.mSettings.getCurrent(), msg.arg1 /* inputStyle */);
                    break;
                case MSG_UPDATE_SHIFT_STATE:
                    latinIme.mKeyboardSwitcher.updateShiftState(latinIme.getCurrentAutoCapsState(),
                            latinIme.getCurrentRecapitalizeState());
                    break;
                case MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS:
                    if (msg.arg1 == ARG1_NOT_GESTURE_INPUT) {
                        final SuggestedWords suggestedWords = (SuggestedWords) msg.obj;
                        latinIme.setSuggestedWords(suggestedWords);
                    } else {
                        latinIme.showGesturePreviewAndSetSuggestions((SuggestedWords) msg.obj,
                                msg.arg1 == ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT);
                    }
                    break;
                case MSG_RESUME_SUGGESTIONS:
                    latinIme.mInputLogic.restartSuggestionsOnWordTouchedByCursor(
                            latinIme.mSettings.getCurrent(),
                            latinIme.mKeyboardSwitcher.getCurrentKeyboardScript());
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
                        latinIme.mKeyboardSwitcher.reloadMainKeyboard();
                    }
                    break;
                case MSG_WAIT_FOR_DICTIONARY_LOAD:
                    Log.i(TAG, "Timeout waiting for dictionary load");
                    break;
                case MSG_DEALLOCATE_MEMORY:
                    latinIme.deallocateMemory();
                    break;
                case MSG_SWITCH_LANGUAGE_AUTOMATICALLY:
                    latinIme.switchToSubtype((InputMethodSubtype) msg.obj);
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

        public void postResumeSuggestions(final boolean shouldDelay) {
            final LatinIME latinIme = getOwnerInstance();
            if (latinIme == null) {
                return;
            }
            if (!latinIme.mSettings.getCurrent().needsToLookupSuggestions()) {
                return;
            }
            removeMessages(MSG_RESUME_SUGGESTIONS);
            final int message = MSG_RESUME_SUGGESTIONS;
            if (shouldDelay) {
                sendMessageDelayed(obtainMessage(message),
                        mDelayInMillisecondsToUpdateSuggestions);
            } else {
                sendMessage(obtainMessage(message));
            }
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

        public void cancelResumeSuggestions() {
            removeMessages(MSG_RESUME_SUGGESTIONS);
        }

        public boolean hasPendingUpdateSuggestions() {
            return hasMessages(MSG_UPDATE_SUGGESTION_STRIP);
        }

        public boolean hasPendingResumeSuggestions() {
            return hasMessages(MSG_RESUME_SUGGESTIONS);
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

        public void removeAllMessages() {
            for (int i = 0; i <= MSG_LAST; ++i) {
                removeMessages(i);
            }
        }

        public void showGesturePreviewAndSetSuggestions(final SuggestedWords suggestedWords,
                final boolean dismissGestureFloatingPreviewText) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS);
            final int arg1 = dismissGestureFloatingPreviewText
                    ? ARG1_DISMISS_GESTURE_FLOATING_PREVIEW_TEXT
                    : ARG1_SHOW_GESTURE_FLOATING_PREVIEW_TEXT;
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS, arg1,
                    ARG2_UNUSED, suggestedWords).sendToTarget();
        }

        public void setSuggestions(final SuggestedWords suggestedWords) {
            removeMessages(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS);
            obtainMessage(MSG_SHOW_GESTURE_PREVIEW_AND_SET_SUGGESTIONS,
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
                    && KeyboardId.Companion.equivalentEditorInfoForKeyboard(editorInfo, mAppliedEditorInfo)) {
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

    // Loading the native library eagerly to avoid unexpected UnsatisfiedLinkError
    // at the initial
    // JNI call as much as possible.
    static {
        JniUtils.loadNativeLibrary();
    }

    public LatinIME() {
        super();
        mSettings = Settings.getInstance();
        mKeyboardSwitcher = KeyboardSwitcher.getInstance();
        mStatsUtilsManager = StatsUtilsManager.getInstance();
        mKeyboardActionListener = new KeyboardActionListenerImpl(this, mInputLogic);
        mIsHardwareAcceleratedDrawingEnabled = this.enableHardwareAcceleration();
        Log.i(TAG, "Hardware accelerated drawing: " + mIsHardwareAcceleratedDrawingEnabled);
    }

    @Override
    public void onCreate() {
        mSettings.startListener();
        KeyboardIconsSet.Companion.getInstance().loadIcons(this);
        mRichImm = RichInputMethodManager.getInstance();
        VibeVoiceDebugLogger.init(this);
        AudioAndHapticFeedbackManager.init(this);
        AccessibilityUtils.init(this);
        mStatsUtilsManager.onCreate(this, mDictionaryFacilitator);
        mDisplayContext = KtxKt.getDisplayContext(this);
        KeyboardSwitcher.init(this);
        super.onCreate();

        loadSettings();
        mClipboardHistoryManager.onCreate();
        mHandler.onCreate();
        if (FoldableUtils.INSTANCE.isFoldable())
            foldableObserver = new FoldableUtils.FoldableObserver(this);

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
        // RECEIVER_EXPORTED is necessary because apparently Android 15 (and others?) don't recognize if the sender and receiver are the same app, see https://github.com/HeliBorg/HeliBoard/pull/1756
        ContextCompat.registerReceiver(this, mDictionaryPackInstallReceiver, newDictFilter, ContextCompat.RECEIVER_EXPORTED);

        final IntentFilter dictDumpFilter = new IntentFilter();
        dictDumpFilter.addAction(DictionaryDumpBroadcastReceiver.DICTIONARY_DUMP_INTENT_ACTION);
        ContextCompat.registerReceiver(this, mDictionaryDumpBroadcastReceiver, dictDumpFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED);

        final IntentFilter restartAfterUnlockFilter = new IntentFilter();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            restartAfterUnlockFilter.addAction(Intent.ACTION_USER_UNLOCKED);
        registerReceiver(mRestartAfterDeviceUnlockReceiver, restartAfterUnlockFilter);

        final IntentFilter emojiSearchFilter = new IntentFilter();
        emojiSearchFilter.addAction(EmojiSearchActivity.EMOJI_SEARCH_DONE_ACTION);
        ContextCompat.registerReceiver(this, mEmojiSearchReceiver, emojiSearchFilter, ContextCompat.RECEIVER_NOT_EXPORTED);

        StatsUtils.onCreate(mSettings.getCurrent(), mRichImm);
    }

    private void loadSettings() {
        final Locale locale = mRichImm.getCurrentSubtypeLocale();
        final EditorInfo editorInfo = getCurrentInputEditorInfo();
        final InputAttributes inputAttributes = new InputAttributes(
                editorInfo, isFullscreenMode(), getPackageName());
        mSettings.loadSettings(this, locale, inputAttributes);
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        AudioAndHapticFeedbackManager.getInstance().onSettingsChanged(currentSettingsValues);
        // This method is called on startup and language switch, before the new layout
        // has
        // been displayed. Opening dictionaries never affects responsivity as
        // dictionaries are
        // asynchronously loaded.
        if (!mHandler.hasPendingReopenDictionaries()) {
            resetDictionaryFacilitatorIfNecessary();
        }
        refreshPersonalizationDictionarySession(currentSettingsValues);
        mInputLogic.mSuggest.clearNextWordSuggestionsCache();
        mInputLogic.updateEmojiDictionary(locale);
        mStatsUtilsManager.onLoadSettings(this, currentSettingsValues);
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
            // This happens in very rare corner cases - for example, immediately after a
            // switch
            // to LatinIME has been requested, about a frame later another switch happens.
            // In this
            // case, we are about to go down but we still don't know it, however the system
            // tells
            // us there is no current subtype.
            Log.e(TAG, "System is reporting no current subtype.");
            subtypeLocale = ConfigurationCompatKt.locale(getResources().getConfiguration());
        } else {
            subtypeLocale = subtypeSwitcherLocale;
        }
        final ArrayList<Locale> locales = new ArrayList<>();
        locales.add(subtypeLocale);
        locales.addAll(mSettings.getCurrent().mSecondaryLocales);
        if (mDictionaryFacilitator.usesSameSettings(
                locales,
                mSettings.getCurrent().mUseContactsDictionary,
                mSettings.getCurrent().mUseAppsDictionary,
                mSettings.getCurrent().mUsePersonalizedDicts)) {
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
    // TODO: make sure the current settings always have the right locales, and read
    // from them.
    private void resetDictionaryFacilitator(@NonNull final Locale locale) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        try {
            mDictionaryFacilitator.resetDictionaries(this, locale,
                    settingsValues.mUseContactsDictionary, settingsValues.mUseAppsDictionary,
                    settingsValues.mUsePersonalizedDicts, false, "", this);
        } catch (Throwable e) {
            // this should not happen, but in case it does we at least want to show a
            // keyboard
            Log.e(TAG, "Could not reset dictionary facilitator, please fix ASAP", e);
        }
        mInputLogic.mSuggest.setAutoCorrectionThreshold(settingsValues.mAutoCorrectionThreshold);
    }

    /**
     * Reset suggest by loading the main dictionary of the current locale.
     */
    /* package private */ void resetSuggestMainDict() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        mDictionaryFacilitator.resetDictionaries(this, mDictionaryFacilitator.getMainLocale(),
                settingsValues.mUseContactsDictionary, settingsValues.mUseAppsDictionary,
                settingsValues.mUsePersonalizedDicts, true, "", this);
        mKeyboardSwitcher.setThemeNeedsReload(); // necessary for emoji search
        EmojiPalettesView.closeDictionaryFacilitator();
        EmojiSearchActivity.Companion.closeDictionaryFacilitator();
    }

    // used for debug
    public String getLocaleAndConfidenceInfo() {
        return mDictionaryFacilitator.localesAndConfidences();
    }

    @Override
    public void onDestroy() {
        mClipboardHistoryManager.onDestroy();
        mDictionaryFacilitator.closeDictionaries();
        mSettings.onDestroy();
        if (foldableObserver != null)
            foldableObserver.unregister(this);
        unregisterReceiver(mRingerModeChangeReceiver);
        unregisterReceiver(mDictionaryPackInstallReceiver);
        unregisterReceiver(mDictionaryDumpBroadcastReceiver);
        unregisterReceiver(mRestartAfterDeviceUnlockReceiver);
        unregisterReceiver(mEmojiSearchReceiver);
        mStatsUtilsManager.onDestroy(this /* context */);
        if (mVibeVoiceClient != null) {
            mVibeVoiceClient.cancel();
            mVibeVoiceClient = null;
            VoiceOverlay.hide(this);
            VoiceSessionService.detach(this);
        }
        // onDestroy does not go through finishVoiceSession, so it is the one teardown path that
        // never reaches updateVoiceInputState. onDetachedFromWindow normally catches this, but the
        // order of window teardown and service destruction is not ours to rely on, and a surviving
        // frame callback would poll a cancelled client.
        mIsRecordingVoice = false;
        if (mKeyboardSwitcher != null && mKeyboardSwitcher.getVoiceWaveView() != null) {
            mKeyboardSwitcher.getVoiceWaveView().stop();
        }
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);
        deallocateMemory();
    }

    private boolean isImeSuppressedByHardwareKeyboard() {
        return !onEvaluateInputViewShown() && mKeyboardSwitcher.isImeSuppressedByHardwareKeyboard(
                mSettings.getCurrent(), mKeyboardSwitcher.getKeyboardSwitchState());
    }

    @Override
    public void onConfigurationChanged(final Configuration conf) {
        SettingsValues settingsValues = mSettings.getCurrent();
        Log.i(TAG, "onConfigurationChanged");
        SubtypeSettings.INSTANCE.reloadSystemLocales(this);
        if (settingsValues.mDisplayOrientation != conf.orientation) {
            mHandler.startOrientationChanging();
            mInputLogic.onOrientationChange(mSettings.getCurrent());
        }
        if (settingsValues.mHasHardwareKeyboard != Settings.readHasHardwareKeyboard(conf)) {
            // If the state of having a hardware keyboard changed, then we want to reload
            // the
            // settings to adjust for that.
            // TODO: we should probably do this unconditionally here, rather than only when
            // we
            // have a change in hardware keyboard configuration.
            loadSettings();
            if (isImeSuppressedByHardwareKeyboard()) {
                // We call cleanupInternalStateForFinishInput() because it's the right thing to
                // do;
                // however, it seems at the moment the framework is passing us a seemingly valid
                // but actually non-functional InputConnection object. So if this bug ever gets
                // fixed we'll be able to remove the composition, but until it is this code is
                // actually not doing much.
                cleanupInternalStateForFinishInput();
            }
        }
        // KeyboardSwitcher will check by itself if theme update is necessary
        mKeyboardSwitcher.updateKeyboardTheme(KtxKt.getDisplayContext(this));
        super.onConfigurationChanged(conf);
    }

    @Override
    public void onInitializeInterface() {
        mDisplayContext = KtxKt.getDisplayContext(this);
        Log.d(TAG, "onInitializeInterface");
        mKeyboardSwitcher.updateKeyboardTheme(mDisplayContext);
    }

    @Override
    public View onCreateInputView() {
        StatsUtils.onCreateInputView();
        return mKeyboardSwitcher.onCreateInputView(KtxKt.getDisplayContext(this), mIsHardwareAcceleratedDrawingEnabled);
    }

    @Override
    public void setInputView(final View view) {
        super.setInputView(view);
        mInputView = view;
        mInsetsUpdater = ViewOutlineProviderUtilsKt.setInsetsOutlineProvider(view);
        KtxKt.updateSoftInputWindowLayoutParameters(this, mInputView);
        updateSuggestionStripView(view);
        // A rotation or theme change re-inflates the input view while the window stays shown, so
        // onWindowShown does not come: the fresh waves and mic key would sit idle through a session
        // that is still recording.
        mUiHandler.post(() -> {
            if (mSuggestionStripView != null) mSuggestionStripView.updateVoiceKey();
            syncVoiceWaves();
        });
    }

    public void updateSuggestionStripView(View view) {
        mSuggestionStripView = mSettings.getCurrent().mToolbarMode == ToolbarMode.HIDDEN || isEmojiSearch() ? null
                : view.findViewById(R.id.suggestion_strip_view);
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setRtl(mRichImm.getCurrentSubtype().isRtlSubtype());
            mSuggestionStripView.setListener(this, view);
        }
    }

    @Override
    public void setCandidatesView(final View view) {
        // To ensure that CandidatesView will never be set.
    }

    @Override
    public void onStartInput(final EditorInfo editorInfo, final boolean restarting) {
        mHandler.onStartInput(editorInfo, restarting);
    }

    @Override
    public void onStartInputView(final EditorInfo editorInfo, final boolean restarting) {
        // Defensive backstop: voice key pulsing belongs only to the setup wizard's practice step.
        // If the keyboard opens for any other package or target, ensure the pulse flag is cleared.
        if (editorInfo == null || !getPackageName().equals(editorInfo.packageName)) {
            helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(this)
                    .edit().putBoolean(Settings.PREF_VOICE_KEY_PULSE, false).apply();
        }
        mHandler.onStartInputView(editorInfo, restarting);
        mStatsUtilsManager.onStartInputView();
    }

    @Override
    public void onFinishInputView(final boolean finishingInput) {
        StatsUtils.onFinishInputView();
        mHandler.onFinishInputView(finishingInput);
        mStatsUtilsManager.onFinishInputView();
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
        BackgroundGatheringCache.saveOrClear(this);
    }

    @Override
    public void onFinishInput() {
        mHandler.onFinishInput();
        BackgroundGatheringCache.saveOrClear(this);
    }

    @Override
    public void onCurrentInputMethodSubtypeChanged(final InputMethodSubtype subtype) {
        // Note that the calling sequence of onCreate() and
        // onCurrentInputMethodSubtypeChanged()
        // is not guaranteed. It may even be called at the same time on a different
        // thread.
        if (subtype.hashCode() == 0x7000000f) {
            // For some reason sometimes the system wants to set the dummy subtype, which
            // messes with the currently enabled subtype.
            // Now that the dummy subtype has a fixed id, we can easily avoid enabling it.
            return;
        }
        InputMethodSubtype oldSubtype = mRichImm.getCurrentSubtype().getRawSubtype();
        if (subtype.equals(oldSubtype)) {
            // onStartInput may be called more than once, resulting in duplicate subtype
            // switches
            return;
        }

        mSubtypeState.onSubtypeChanged(oldSubtype, subtype);
        StatsUtils.onSubtypeChanged(oldSubtype, subtype);
        mRichImm.onSubtypeChanged(subtype);
        mInputLogic.onSubtypeChanged(SubtypeLocaleUtils.getCombiningRulesExtraValue(subtype),
                mSettings.getCurrent());
        loadKeyboard();
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setRtl(mRichImm.getCurrentSubtype().isRtlSubtype());
        }
        mSettings.saveSubtypeForApp(mRichImm.getCurrentSubtype(), getCurrentInputEditorInfo().packageName);
    }

    /**
     * alias to onCurrentInputMethodSubtypeChanged with a better name, as it's also
     * used for internal switching
     */
    public void switchToSubtype(final InputMethodSubtype subtype) {
        onCurrentInputMethodSubtypeChanged(subtype);
    }

    private void onStartInputInternal(final EditorInfo editorInfo, final boolean restarting) {
        super.onStartInput(editorInfo, restarting);

        // Also here, not only in onStartInputView: with a hardware keyboard attached the input view
        // is never shown, and a session would have carried on into a password field.
        if (editorInfo != null && (InputTypeUtils.isAnyPasswordInputType(editorInfo.inputType)
                || (editorInfo.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0)) {
            abortVoiceSession("input started on a password or incognito field");
        }

        // A field again. onStartInputView is the usual place for this, but it only runs when the
        // keyboard is actually shown -- with a hardware keyboard, or when the field is focused
        // while the floating mark has the session, it never comes.
        if (mIsRecordingVoice) {
            VibeVoiceDebugLogger.log("onStartInput while dictating, restarting=" + restarting
                    + " (" + voiceFieldState() + ")");
            // Posted, not called: isInputViewShown() is settled by the framework around these
            // callbacks, and a flush that asks too early refuses itself and leaves the words
            // waiting for the next segment.
            mUiHandler.post(() -> { if (mIsRecordingVoice) flushPendingVoiceText(); });
        }

        final RichInputMethodSubtype subtypeForApp = editorInfo == null
                ? null
                : mSettings.getSubtypeForApp(editorInfo.packageName);
        final List<Locale> hintLocales = EditorInfoCompatUtils.getHintLocales(editorInfo);
        final InputMethodSubtype subtypeForLocales = mSubtypeState.getSubtypeForLocales(mRichImm, hintLocales,
                subtypeForApp);
        if (subtypeForLocales != null) {
            // found a better subtype using hint locales and saved-per-app subtype, that we
            // should switch to.
            mHandler.postSwitchLanguage(subtypeForLocales);
        }
    }

    void onStartInputViewInternal(final EditorInfo editorInfo, final boolean restarting) {
        super.onStartInputView(editorInfo, restarting);

        setGestureDataGatheringMode(editorInfo, restarting);

        mDictionaryFacilitator.onStartInput();
        // Switch to the null consumer to handle cases leading to early exit below, for
        // which we
        // also wouldn't be consuming gesture data.
        mGestureConsumer = GestureConsumer.NULL_GESTURE_CONSUMER;
        mRichImm.refreshSubtypeCaches();
        final KeyboardSwitcher switcher = mKeyboardSwitcher;

        // If we are starting input in a different text field from before, we'll have to reload
        // settings, so currentSettingsValues can't be final.
        SettingsValues currentSettingsValues = mSettings.getCurrent();
        boolean inputTypeChanged = !currentSettingsValues.isSameInputType(editorInfo);
        boolean isDifferentTextField = !restarting || inputTypeChanged;

        // we want to reload the settings before calling updateKeyboardTheme, because updateKeyboardTheme reads SettingsValues.mToolbarMode
        if (isDifferentTextField || !currentSettingsValues.hasSameOrientation(getResources().getConfiguration())) {
            loadSettings();
            if (hasSuggestionStripView())
                mSuggestionStripView.updateVoiceKey();
        }

        switcher.updateKeyboardTheme(mDisplayContext);
        MainKeyboardView mainKeyboardView = switcher.getMainKeyboardView();
        currentSettingsValues = mSettings.getCurrent(); // settingsValues may have been reloaded

        if (editorInfo == null) {
            Log.e(TAG, "Null EditorInfo in onStartInputView()");
            if (DebugFlags.DEBUG_ENABLED) {
                throw new NullPointerException("Null EditorInfo in onStartInputView()");
            }
            return;
        }
        Log.i(TAG, (restarting ? "Res" : "S") + "tarting input. Cursor position = " + editorInfo.initialSelStart + ","
                + editorInfo.initialSelEnd);
        if (DebugFlags.DEBUG_ENABLED) {
            EditorInfoCompatUtils.INSTANCE.debugLog(editorInfo, TAG);
        }

        // In landscape mode, this method gets called without the input view being
        // created.
        if (mainKeyboardView == null) {
            return;
        }

        // Update to a gesture consumer with the current editor and IME state.
        mGestureConsumer = GestureConsumer.newInstance(editorInfo,
                mInputLogic.getPrivateCommandPerformer(),
                mRichImm.getCurrentSubtypeLocale(),
                switcher.getKeyboard());

        // Forward this event to the accessibility utilities, if enabled.
        final AccessibilityUtils accessUtils = AccessibilityUtils.Companion.getInstance();
        if (accessUtils.isTouchExplorationEnabled()) {
            accessUtils.onStartInputViewInternal(mainKeyboardView, editorInfo, restarting);
        }

        StatsUtils.onStartInputView(editorInfo.inputType,
                Settings.getValues().mDisplayOrientation,
                !isDifferentTextField);

        // The EditorInfo might have a flag that affects fullscreen mode.
        // Note: This call should be done by InputMethodService?
        updateFullscreenMode();

        // ALERT: settings have not been reloaded and there is a chance they may be stale.
        // In the practice, if it is, we should have gotten onConfigurationChanged so it should
        // be fine, but this is horribly confusing and must be fixed AS SOON AS POSSIBLE.

        // In some cases the input connection has not been reset yet and we can't access
        // it. In
        // this case we will need to call loadKeyboard() later, when it's accessible, so
        // that we
        // can go into the correct mode, so we need to do some housekeeping here.
        final boolean needToCallLoadKeyboardLater;
        final Suggest suggest = mInputLogic.mSuggest;
        if (!isImeSuppressedByHardwareKeyboard()) {
            // The app calling setText() has the effect of clearing the composing
            // span, so we should reset our state unconditionally, even if restarting is
            // true.
            // We also tell the input logic about the combining rules for the current
            // subtype, so
            // it can adjust its combiners if needed.
            mInputLogic.startInput(mRichImm.getCombiningRulesExtraValueOfCurrentSubtype(), currentSettingsValues);

            resetDictionaryFacilitatorIfNecessary();

            // TODO[IL]: Can the following be moved to InputLogic#startInput?
            if (!mInputLogic.mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                    editorInfo.initialSelStart, editorInfo.initialSelEnd,
                    false /* shouldFinishComposition */)) {
                // Sometimes, while rotating, for some reason the framework tells the app we are
                // not
                // connected to it and that means we can't refresh the cache. In this case,
                // schedule
                // a refresh later.
                // We try resetting the caches up to 5 times before giving up.
                mHandler.postResetCaches(isDifferentTextField, 5 /* remainingTries */);
                // mLastSelection{Start,End} are reset later in this method, no need to do it
                // here
                needToCallLoadKeyboardLater = true;
            } else {
                // When rotating, and when input is starting again in a field from where the
                // focus
                // didn't move (the keyboard having been closed with the back key),
                // initialSelStart and initialSelEnd sometimes are lying. Make a best effort to
                // work around this bug.
                mInputLogic.mConnection.tryFixIncorrectCursorPosition();
                if (mInputLogic.mConnection.isCursorTouchingWord(currentSettingsValues.mSpacingAndPunctuations, true)) {
                    mHandler.postResumeSuggestions(true /* shouldDelay */);
                }
                needToCallLoadKeyboardLater = false;
            }
        } else {
            // If we have a hardware keyboard we don't need to call loadKeyboard later
            // anyway.
            needToCallLoadKeyboardLater = false;
        }

        if (isDifferentTextField) {
            // A session survives a move to another field: carrying on speaking and having the
            // words land where the cursor now is, is the point. The exception is a field that must
            // never receive them by accident -- a password field, or an editor asking for no
            // personalized learning, which is what a private browsing tab does.
            final EditorInfo newField = getCurrentInputEditorInfo();
            // mNoLearning, not mIncognitoModeEnabled: the latter also carries the user's own
            // "always incognito" switch, which is about learning words and would switch dictation
            // off everywhere.
            if (newField != null && (InputTypeUtils.isAnyPasswordInputType(newField.inputType)
                    || currentSettingsValues.mInputAttributes.mNoLearning)) {
                abortVoiceSession("focus moved to a password or incognito field");
            }
            mainKeyboardView.closing();
            suggest.setAutoCorrectionThreshold(currentSettingsValues.mAutoCorrectionThreshold);
            switcher.reloadMainKeyboard();
            if (needToCallLoadKeyboardLater) {
                // If we need to call loadKeyboard again later, we need to save its state now.
                // The
                // later call will be done in #retryResetCaches.
                switcher.saveKeyboardState();
            }
        } else if (restarting) {
            // TODO: Come up with a more comprehensive way to reset the keyboard layout when
            // a keyboard layout set doesn't get reloaded in this method.
            switcher.resetKeyboardStateToAlphabet();
            // In apps like Talk, we come here when the text is sent and the field gets emptied and
            // we need to re-evaluate the shift state, but not the whole layout which would be
            // disruptive.
            // Space state must be updated before calling updateShiftState
            switcher.updateShiftState(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        }
        // Set neutral suggestions and show the toolbar if the "Auto show toolbar"
        // setting is enabled.
        if (!mHandler.hasPendingResumeSuggestions()) {
            mHandler.cancelUpdateSuggestionStrip();
            setNeutralSuggestionStrip();
            if (hasSuggestionStripView() && currentSettingsValues.mAutoShowToolbar && !tryShowClipboardSuggestion()) {
                mSuggestionStripView.setToolbarVisibility(true);
            }
        }

        // A field again, and a session may have been talking into nothing while there was none.
        confirmMicGranted();
        if (mIsRecordingVoice) {
            VibeVoiceDebugLogger.log("onStartInputView while dictating, restarting=" + restarting
                    + " (" + voiceFieldState() + ")");
            // The keyboard is on screen on this field, so this is the field the user is looking at
            // and the one the rest of the dictation belongs to. Adopting it is what lets a session
            // carry from one app into the next, and it keeps the guard meaningful if the screen
            // dims again afterwards.
            if (editorInfo != null) {
                mVoiceTargetPackage = editorInfo.packageName;
                mVoiceTargetFieldId = editorInfo.fieldId;
            }
            // Posted, not called: isInputViewShown() is settled by the framework around these
            // callbacks, and a flush that asks too early refuses itself and leaves the words
            // waiting for the next segment.
            mUiHandler.post(() -> { if (mIsRecordingVoice) flushPendingVoiceText(); });
        }

        mainKeyboardView.setMainDictionaryAvailability(mDictionaryFacilitator.hasAtLeastOneInitializedMainDictionary());
        mainKeyboardView.setKeyPreviewPopupEnabled(currentSettingsValues.mKeyPreviewPopupOn);
        mainKeyboardView.setSlidingKeyInputPreviewEnabled(currentSettingsValues.mSlidingKeyInputPreviewEnabled);
        mainKeyboardView.setGestureHandlingEnabledByUser(
                currentSettingsValues.mGestureInputEnabled,
                currentSettingsValues.mGestureTrailEnabled,
                currentSettingsValues.mGestureFloatingPreviewTextEnabled);

        if (TRACE)
            Debug.startMethodTracing("/data/trace/latinime");
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        if (isInputViewShown()) {
            if (mInputView != null && Settings.getValues().mIsFloatingKeyboard)
                FloatingKeyboardUtils.setFloating(mInputView);
            setNavigationBarColor();
            workaroundForHuaweiStatusBarIssue();
        }
        if (hasSuggestionStripView() && mIsRecordingVoice) {
            mSuggestionStripView.updateVoiceKey();
        }
        // The keyboard is back, so the stand-in is not needed. Removed here rather than only at the
        // end of a session, or it would sit over the keyboard that replaced it.
        VoiceOverlay.hide(this);
        syncVoiceWaves();
        confirmMicGranted();
    }

    @Override
    public void onWindowHidden() {
        super.onWindowHidden();
        Log.i(TAG, "onWindowHidden");
        // Hiding the keyboard is not the user saying they are done talking, so with background
        // dictation on the session simply carries on -- VoiceSessionService is already in the
        // foreground and keeps the microphone from being silenced.
        //
        // With it off, this is where a session ends, and it ends gracefully rather than being
        // dropped: the input connection is still usable for the moment it takes the pending final
        // to arrive, so the words spoken before the keyboard went away still get committed.
        if (mIsRecordingVoice && !mIsStoppingVoice && mVibeVoiceClient != null) {
            if (isBackgroundDictationUsable()) {
                // The keyboard is gone but the session is not, and nothing on screen would say so.
                // The mark takes its place: same statement, a fraction of the room. It is ended by
                // dragging it onto the X rather than by tapping it -- getting it out of the way and
                // ending the session are both done in a hurry, and a tap that ended it kept costing
                // transcripts to a slip of the thumb. This callback is that drop, and it goes
                // through the same path as the space key.
                if (mSettings.getCurrent().mVoiceOverlayEnabled) {
                    final int sessionId = mVoiceSessionId;
                    VoiceOverlay.show(this, mVibeVoiceClient, (toClipboard) -> mUiHandler.post(() -> {
                        if (sessionId != mVoiceSessionId) return;
                        // Dropped on the clipboard rather than the X: there may be no text field to
                        // put the words in -- that is the whole reason the second target exists --
                        // so they go to the clipboard instead of into whatever happens to have focus.
                        mVoiceFinishToClipboard = toClipboard;
                        mVoiceFinishDiscard = !toClipboard;
                        handleVoiceInput();
                    }));
                }
            } else {
                VibeVoiceDebugLogger.log("Keyboard hidden and background dictation is off: stopping");
                mIsStoppingVoice = true;
                VoiceSessionService.showFinishing();
                mVibeVoiceClient.stopStreaming();
                // Said once, here, and not in the setup wizard: nobody understands what background
                // dictation is for until the first time a session ends because they closed the
                // keyboard. A wizard is read once and never again -- this is the moment the
                // question actually occurs to someone.
                final android.content.SharedPreferences prefs =
                        helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(this);
                if (!prefs.getBoolean(Settings.PREF_BG_HINT_SHOWN,
                        helium314.keyboard.latin.settings.Defaults.PREF_BG_HINT_SHOWN)) {
                    prefs.edit().putBoolean(Settings.PREF_BG_HINT_SHOWN, true).apply();
                    android.widget.Toast
                            .makeText(this, R.string.vibevoice_background_hint, android.widget.Toast.LENGTH_LONG)
                            .show();
                }
            }
        }
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        clearNavigationBarColor();
    }

    void onFinishInputInternal() {
        // Committed before super clears the input state, while the field being left is still there.
        if (mIsRecordingVoice) {
            commitPendingVoiceText();
            VibeVoiceDebugLogger.log("onFinishInput while dictating (" + voiceFieldState() + ")");
        }
        super.onFinishInput();
        Log.i(TAG, "onFinishInput");

        mDictionaryFacilitator.onFinishInput();
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
    }

    void onFinishInputViewInternal(final boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        Log.i(TAG, "onFinishInputView");
        if (mIsRecordingVoice)
            VibeVoiceDebugLogger.log("onFinishInputView while dictating, finishingInput=" + finishingInput
                    + " (" + voiceFieldState() + ")");
        // The connection is still the field being left. A session carries on into the next field,
        // and the piece on display would otherwise be committed there by the next segment -- landing
        // twice, once left behind as composing text here and once in the new field.
        commitPendingVoiceText();
        cleanupInternalStateForFinishInput();
    }

    private void cleanupInternalStateForFinishInput() {
        // Remove pending messages related to update suggestions
        mHandler.cancelUpdateSuggestionStrip();
        // Should do the following in onFinishInputInternal but until JB MR2 it's not
        // called :(
        mInputLogic.finishInput();
        mKeyboardActionListener.resetMetaState();
    }

    protected void deallocateMemory() {
        mKeyboardSwitcher.deallocateMemory();
    }

    @Override
    public void onUpdateSelection(final int oldSelStart, final int oldSelEnd,
            final int newSelStart, final int newSelEnd,
            final int composingSpanStart, final int composingSpanEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                composingSpanStart, composingSpanEnd);
        if (DebugFlags.DEBUG_ENABLED) {
            Log.i(TAG, "onUpdateSelection: oss=" + oldSelStart + ", ose=" + oldSelEnd
                    + ", nss=" + newSelStart + ", nse=" + newSelEnd
                    + ", cs=" + composingSpanStart + ", ce=" + composingSpanEnd);
        }
        if (mIsRecordingVoice) {
            // The editor's own account of where the cursor went. A commit that arrived moves it;
            // one that was dropped does not, and this is where that shows without any inference.
            VibeVoiceDebugLogger.log("onUpdateSelection while dictating: " + oldSelStart + "/" + oldSelEnd
                    + " -> " + newSelStart + "/" + newSelEnd
                    + " composing=" + composingSpanStart + "/" + composingSpanEnd);
        }

        // This call happens whether our view is displayed or not, but if it's not then
        // we should
        // not attempt recorrection. This is true even with a hardware keyboard
        // connected: if the
        // view is not displayed we have no means of showing suggestions anyway, and if
        // it is then
        // we want to show suggestions anyway.
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (isInputViewShown()
                && mInputLogic.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                        composingSpanStart, composingSpanEnd, settingsValues)) {
            // we don't want to update a manually set shift state if selection changed
            // towards one side
            // because this may end the manual shift, which is unwanted in case of shift +
            // arrow keys for changing selection
            // todo: this is not fully implemented yet, and maybe should be behind a setting
            if (mKeyboardSwitcher.getKeyboard() != null && mKeyboardSwitcher.getKeyboard().mId.getElement().isAlphabetShiftedManually()
                && ((oldSelEnd == newSelEnd && oldSelStart != newSelStart) || (oldSelEnd != newSelEnd && oldSelStart == newSelStart)))
                return;
            mKeyboardSwitcher.updateShiftState(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
        }
    }

    /**
     * This is called when the user has clicked on the extracted text view,
     * when running in fullscreen mode. The default implementation hides
     * the suggestions view when this happens, but only if the extracted text
     * editor has a vertical scroll bar because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction
     * could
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
     * extracted text view, when it is running in fullscreen mode. The default
     * implementation hides the suggestions view when a vertical movement
     * happens, but only if the extracted text editor has a vertical scroll bar
     * because its text doesn't fit.
     * Here we override the behavior due to the possibility that a re-correction
     * could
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
        Log.i(TAG, "hideWindow");
        if (hasSuggestionStripView() && mSettings.getCurrent().mToolbarMode == ToolbarMode.EXPANDABLE)
            mSuggestionStripView.setToolbarVisibility(false);
        mKeyboardSwitcher.onHideWindow();

        if (TRACE)
            Debug.stopMethodTracing();
        if (isShowingOptionDialog()) {
            mOptionsDialog.dismiss();
            mOptionsDialog = null;
        }
        super.hideWindow();
    }

    @Override
    public void requestHideSelf(int flags) {
        super.requestHideSelf(flags);
        Log.i(TAG, "requestHideSelf: " + flags);
    }

    @Override
    public void onSwipeDownOnToolbar() {
        requestHideSelf(0);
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
        if (!mSettings.getCurrent().mInputAttributes.mApplicationSpecifiedCompletionOn) {
            return;
        }
        // If we have an update request in flight, we need to cancel it so it does not
        // override
        // these completions.
        mHandler.cancelUpdateSuggestionStrip();
        if (applicationSpecifiedCompletions == null) {
            setNeutralSuggestionStrip();
            return;
        }

        final ArrayList<SuggestedWords.SuggestedWordInfo> applicationSuggestedWords = SuggestedWords
                .getFromApplicationSpecifiedCompletions(
                        applicationSpecifiedCompletions);
        final SuggestedWords suggestedWords = new SuggestedWords(applicationSuggestedWords,
                null /* rawSuggestions */,
                null /* typedWord */,
                false /* typedWordValid */,
                false /* willAutoCorrect */,
                false /* isObsoleteSuggestions */,
                SuggestedWords.INPUT_STYLE_APPLICATION_SPECIFIED /* inputStyle */,
                SuggestedWords.NOT_A_SEQUENCE_NUMBER);
        // When in fullscreen mode, show completions generated by the application
        // forcibly
        setSuggestedWords(suggestedWords);
    }

    @Override
    public void onComputeInsets(final InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        // This method may be called before {@link #setInputView(View)}.
        if (mInputView == null) {
            return;
        }
        final View visibleKeyboardView = mKeyboardSwitcher.getWrapperView();
        if (visibleKeyboardView == null) {
            return;
        }
        final int inputHeight = mInputView.getHeight();
        if (isImeSuppressedByHardwareKeyboard() && !visibleKeyboardView.isShown()) {
            // If there is a hardware keyboard and a visible software keyboard view has been
            // hidden,
            // no visual element will be shown on the screen.
            // for some reason setting contentTopInsets and visibleTopInsets broke somewhere along the
            // way from OpenBoard to HeliBoard (GH-702, GH-1455), but not setting anything seems to work
            mInsetsUpdater.setInsets(outInsets);
            return;
        }
        final int stripHeight = mKeyboardSwitcher.isShowingStripContainer()
                ? mKeyboardSwitcher.getStripContainer().getHeight()
                : 0;
        int visibleTopY = inputHeight - visibleKeyboardView.getHeight() - stripHeight;
        if (Settings.getValues().mIsFloatingKeyboard)
            visibleTopY = getResources().getDisplayMetrics().heightPixels;

        if (hasSuggestionStripView()) {
            mSuggestionStripView.setMoreSuggestionsHeight(visibleTopY);
        }

        // Need to set expanded touchable region only if a keyboard view is being shown.
        if (visibleKeyboardView.isShown()) {
            int touchLeft = 0;
            int touchTop = mKeyboardSwitcher.isShowingPopupKeysPanel() ? 0 : visibleTopY;
            int touchRight = visibleKeyboardView.getWidth();
            int touchBottom = inputHeight + EXTENDED_TOUCHABLE_REGION_HEIGHT; // Extend touchable region below the keyboard.
            if (mSettings.getCurrent().mIsFloatingKeyboard) {
                var xy = FloatingKeyboardUtils.readPosition(this, Integer.MAX_VALUE, Integer.MAX_VALUE);
                touchLeft = xy.component1();
                touchTop = xy.component2();
                touchRight = touchLeft + mSettings.getCurrent().mFloatingWidth;
                touchBottom = touchTop + mSettings.getCurrent().mFloatingHeight + stripHeight + (int)FloatingKeyboardUtils.getFloatingHandleHeight(getResources());
            }
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION;
            outInsets.touchableRegion.set(touchLeft, touchTop, touchRight, touchBottom);
        }

        // Has to be subtracted after calculating touchableRegion
        visibleTopY -= getEmojiSearchActivityHeight();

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
        return super.onEvaluateInputViewShown();
    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        if (isImeSuppressedByHardwareKeyboard() || mSettings.getCurrent().mIsFloatingKeyboard) {
            // If there is a hardware keyboard or we're floating, disable full screen mode.
            return false;
        }
        // Reread resource value here, because this method is called by the framework as
        // needed.
        final boolean isFullscreenModeAllowed = Settings.readFullscreenModeAllowed(getResources());
        if (super.onEvaluateFullscreenMode() && isFullscreenModeAllowed) {
            // TODO: Remove this hack. Actually we should not really assume NO_EXTRACT_UI
            // implies NO_FULLSCREEN. However, the framework mistakenly does. i.e.
            // NO_EXTRACT_UI
            // without NO_FULLSCREEN doesn't work as expected. Because of this we need this
            // hack for now. Let's get rid of this once the framework gets fixed.
            final EditorInfo ei = getCurrentInputEditorInfo();
            if (ei == null)
                return false;
            final boolean noExtractUi = (ei.imeOptions & EditorInfo.IME_FLAG_NO_EXTRACT_UI) != 0;
            final boolean noFullscreen = (ei.imeOptions & EditorInfo.IME_FLAG_NO_FULLSCREEN) != 0;
            if (noExtractUi || noFullscreen)
                return false;
            if (mKeyboardSwitcher.getVisibleKeyboardView() == null || mSuggestionStripView == null)
                return false;
            final int usedHeight = mKeyboardSwitcher.getVisibleKeyboardView().getHeight()
                    + mSuggestionStripView.getHeight();
            final int availableHeight = getResources().getDisplayMetrics().heightPixels;
            return usedHeight > availableHeight * 0.6; // if we have less than 40% available, use fullscreen mode
        }
        return false;
    }

    @Override
    public void updateFullscreenMode() {
        super.updateFullscreenMode();
        KtxKt.updateSoftInputWindowLayoutParameters(this, mInputView);
    }

    @Override
    @RequiresApi(api = Build.VERSION_CODES.R)
    public InlineSuggestionsRequest onCreateInlineSuggestionsRequest(@NonNull Bundle uiExtras) {
        Log.d(TAG, "onCreateInlineSuggestionsRequest called");
        if (Settings.getValues().mSuggestionStripHiddenPerUserSettings) {
            return null;
        }

        return InlineAutofillUtils.createInlineSuggestionRequest(mDisplayContext);
    }

    @Override
    @RequiresApi(api = Build.VERSION_CODES.R)
    public boolean onInlineSuggestionsResponse(InlineSuggestionsResponse response) {
        Log.d(TAG, "onInlineSuggestionsResponse called");
        if (Settings.getValues().mSuggestionStripHiddenPerUserSettings) {
            return false;
        }

        final List<InlineSuggestion> inlineSuggestions = response.getInlineSuggestions();
        if (inlineSuggestions.isEmpty()) {
            return false;
        }

        final View inlineSuggestionView = InlineAutofillUtils.createView(inlineSuggestions, mDisplayContext);

        // Without this function the inline autofill suggestions will not be visible
        mHandler.cancelResumeSuggestions();

        mSuggestionStripView.setExternalSuggestionView(inlineSuggestionView, true);

        return true;
    }

    public int getCurrentAutoCapsState() {
        return mInputLogic.getCurrentAutoCapsState(mSettings.getCurrent());
    }

    @Nullable
    public RecapitalizeMode getCurrentRecapitalizeState() {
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

    public void displaySettingsDialog() {
        launchSettings();
    }

    public boolean showInputPickerDialog() {
        if (isShowingOptionDialog())
            return false;
        if (mRichImm.hasMultipleEnabledIMEsOrSubtypes(true)) {
            mOptionsDialog = InputMethodPickerKt.createInputMethodPickerDialog(this, mRichImm,
                    mKeyboardSwitcher.getMainKeyboardView().getWindowToken());
            mOptionsDialog.show();
            return true;
        }
        return false;
    }

    private boolean isShowingOptionDialog() {
        return mOptionsDialog != null && mOptionsDialog.isShowing();
    }

    // called when language switch key is pressed (either the keyboard key, or
    // long-press comma)
    public void switchToNextSubtype() {
        final boolean switchSubtype = mSettings.getCurrent().mLanguageSwitchKeyToOtherSubtypes;
        final boolean switchIme = mSettings.getCurrent().mLanguageSwitchKeyToOtherImes;

        // switch IME if wanted and possible
        if (switchIme && !switchSubtype && ImeCompat.INSTANCE.switchInputMethod(this))
            return;
        final boolean hasMoreThanOneSubtype = mRichImm.hasMultipleEnabledSubtypesInThisIme(true);
        // switch subtype if wanted, do nothing if no other subtype is available
        if (switchSubtype && !switchIme) {
            if (hasMoreThanOneSubtype)
                // switch to previous subtype if current one was used, otherwise cycle through
                // list
                mSubtypeState.switchSubtype(mRichImm);
            return;
        }
        // language key set to switch both, or language key is not shown on keyboard ->
        // switch both
        if (hasMoreThanOneSubtype && mSubtypeState.getCurrentSubtypeHasBeenUsed()) {
            mSubtypeState.switchSubtype(mRichImm);
            return;
        }
        if (ImeCompat.INSTANCE.shouldSwitchToOtherInputMethods(this)) {
            final InputMethodSubtype nextSubtype = mRichImm.getNextSubtypeInThisIme(false);
            if (nextSubtype != null) {
                switchToSubtype(nextSubtype);
                return;
            } else if (ImeCompat.INSTANCE.switchInputMethod(this)) {
                return;
            }
        }
        mSubtypeState.switchSubtype(mRichImm);
    }

    // Implementation of {@link SuggestionStripView.Listener}.
    @Override
    public void onCodeInput(final int codePoint, final int x, final int y, final boolean isKeyRepeat) {
        mKeyboardActionListener.onCodeInput(codePoint, x, y, isKeyRepeat);
    }

    // This method is public for testability of LatinIME, but also in the future it
    // should
    // completely replace #onCodeInput.
    public void onEvent(@NonNull final Event event) {
        if (mIsRecordingVoice && event.getCodePoint() == Constants.CODE_SPACE) {
            handleVoiceInput();
            return;
        }
        // Typing during a session: the piece on display goes in first, so the key lands after it
        // instead of being overwritten by the next partial's setComposingText. Only keys that change
        // the text -- a character, or delete. Shift, ?123, language switch and the like used to
        // commit it too, with a trailing space, before anything had been typed.
        if (mIsRecordingVoice && (event.getCodePoint() > 0 || event.getKeyCode() == KeyCode.DELETE))
            commitPendingVoiceText();
        if (KeyCode.VOICE_INPUT == event.getKeyCode()) {
            handleVoiceInput();
            return;
        }
        final InputTransaction completeInputTransaction =
                mInputLogic.onCodeInput(mSettings.getCurrent(), event,
                        mKeyboardSwitcher.getKeyboardCapsMode(),
                        mKeyboardSwitcher.getCurrentKeyboardScript(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    private VoiceSession mVibeVoiceClient;
    private android.os.Handler mUiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private String mVoiceComposingText = "";
    // Everything a session committed so far. Segments are committed to the field as they finalize,
    // and the clipboard entry made at the end has to hold all of them, not the last one alone.
    private final StringBuilder mVoiceSessionText = new StringBuilder();
    /**
     * The part of the segment being spoken that has already been committed as text.
     *
     * A partial carries the whole segment every time, and it is shown as composing text, so a later
     * partial simply replaces it. Committing it early -- the keyboard closes, the user types, the
     * focus moves -- ends the composing region, and the next partial would then insert the same
     * words again after the ones just committed. This is what the next partial has to drop.
     */
    private String mVoiceCommittedPrefix = "";
    /**
     * The current segment exactly as the server last sent it.
     *
     * The prefix above is set from this, not built up from the remainders shown: those have had
     * their leading space stripped, so gluing two of them together produced "helloworld", which
     * matches no partial the server will ever send, and the whole segment was inserted a second time.
     */
    private String mVoiceSegmentFull = "";
    /** Set by a drop on the mark's clipboard target: this session ends in the clipboard, not in a field. */
    private boolean mVoiceFinishToClipboard = false;
    /** Set by a drop on the X: this session ends and what has not been written anywhere is dropped. */
    private boolean mVoiceFinishDiscard = false;
    /**
     * Dictated text with nowhere to go yet.
     *
     * A session outlives the keyboard, and while the keyboard is gone there is no input connection:
     * a commit then reaches nobody, silently. Segments that finalize in that window are held here
     * and written out when a field comes back, rather than being counted as delivered and lost --
     * which is how a whole paragraph could end up in the clipboard history while only its tail
     * reached the field.
     */
    private final StringBuilder mVoicePendingText = new StringBuilder();

    public boolean isRecordingVoice() {
        return mIsRecordingVoice;
    }

    private boolean mIsRecordingVoice = false;
    private boolean mIsStoppingVoice = false;
    /** Incremented per voice session. Callbacks from a previous client must not act on the current
     *  one -- a null check on mVibeVoiceClient does not catch that, because by the time a stale
     *  callback runs the field may already hold a newly started session. */
    private int mVoiceSessionId = 0;
    /** The field the session was started in. Dictation belongs to it, not to whatever has focus. */
    private String mVoiceTargetPackage = null;
    private int mVoiceTargetFieldId = 0;
    /** Whether the keyboard was on screen when the session began. A hardware keyboard means never. */
    private boolean mVoiceStartedWithViewShown = false;
    /** Set when the session ended without the server's end marker; how long went unanswered. -1 = no. */
    private long mVoiceTailMissingMs = -1;
    /** When this session began, for telling an empty result after real talking from a short tap. */
    private long mVoiceSessionStartedAt = 0L;
    /** An error or warning already told the user why this session ended; no second toast. */
    private boolean mVoiceEndExplained = false;
    /** A commit of this session was read back from the field and was not there. */
    private boolean mVoiceCommitLost = false;
    private long mVoiceStartedAt = 0L;
    private volatile boolean mVoiceLinkDegraded = false;

    /** Whether the link is currently too poor to stream into. Read by the space bar. */
    /** Stopped by the user, the last words still on their way. */
    public boolean isStoppingVoice() {
        return mIsStoppingVoice;
    }

    private void redrawSpaceKey() {
        final MainKeyboardView view = mKeyboardSwitcher == null ? null : mKeyboardSwitcher.getMainKeyboardView();
        if (view != null) view.invalidateSpaceKey();
    }

    /** Says that the permission asked for from the voice key is there now, once the keyboard is back. */
    private void confirmMicGranted() {
        mUiHandler.post(() -> {
            final long grantedAt = PermissionActivity.getMicGrantedAt();
            if (grantedAt == 0L) return;
            final boolean stale = android.os.SystemClock.elapsedRealtime() - grantedAt > MIC_GRANTED_MESSAGE_WINDOW_MS;
            if (stale || mKeyboardSwitcher.showVoiceBanner(getString(R.string.vibevoice_mic_on))) {
                PermissionActivity.setMicGrantedAt(0L);
            }
        });
    }

    private static final long MIC_GRANTED_MESSAGE_WINDOW_MS = 60_000L;

    public boolean isVoiceLinkDegraded() {
        return mVoiceLinkDegraded;
    }

    /** Seconds since this dictation session started, for the count on the space bar. */
    public long getVoiceElapsedSeconds() {
        if (mVoiceStartedAt == 0L) return 0L;
        return (android.os.SystemClock.elapsedRealtime() - mVoiceStartedAt) / 1000L;
    }

    /**
     * Redraws the space bar once a second while recording, which is what makes the count move.
     * Only that key: invalidateAllKeys redraws every one of them, and a clock is no reason for
     * that.
     */
    private final Runnable mVoiceTick = new Runnable() {
        @Override
        public void run() {
            if (!mIsRecordingVoice) return;
            final MainKeyboardView view = mKeyboardSwitcher == null ? null : mKeyboardSwitcher.getMainKeyboardView();
            if (view != null) view.invalidateSpaceKey();
            mUiHandler.postDelayed(this, 1000L);
        }
    };

    private void updateVoiceInputState(boolean isRecording) {
        mIsRecordingVoice = isRecording;
        if (isRecording) {
            if (mVoiceStartedAt == 0L) mVoiceStartedAt = android.os.SystemClock.elapsedRealtime();
            mUiHandler.removeCallbacks(mVoiceTick);
            mUiHandler.postDelayed(mVoiceTick, 1000L);
        } else {
            mVoiceStartedAt = 0L;
            mVoiceLinkDegraded = false;
            mUiHandler.removeCallbacks(mVoiceTick);
        }
        mUiHandler.post(() -> {
            if (mSuggestionStripView != null) {
                mSuggestionStripView.updateVoiceKey();
            }
            if (mKeyboardSwitcher != null && mKeyboardSwitcher.getMainKeyboardView() != null) {
                mKeyboardSwitcher.getMainKeyboardView().invalidateAllKeys();
            }
            syncVoiceWaves();
        });
    }

    /**
     * Ends a dictation session without committing anything, for the paths where the text has
     * nowhere safe to go: the keyboard has been dismissed, or the focus has moved to a field the
     * words were not meant for. Deliberately not the graceful stop the user gets -- that one exists
     * to deliver the last transcript, and delivering it is the problem here.
     *
     * <p>Bumping the session id is what makes it stick: callbacks already in flight on the UI
     * handler check it and return, so a late final cannot resurrect the session. Does nothing when
     * no session is running, so it is safe on any path.
     */
    private void abortVoiceSession(final String reason) {
        if (mVibeVoiceClient == null && !mIsRecordingVoice) return;
        VibeVoiceDebugLogger.log("Aborting dictation session: " + reason);
        mVoiceSessionId++;
        mIsStoppingVoice = false;
        mVoiceComposingText = "";
        mVoiceCommittedPrefix = "";
        mVoiceSegmentFull = "";
        mVoicePendingText.setLength(0);
        mVoiceSessionText.setLength(0);
        mVoiceFinishToClipboard = false;
        mVoiceFinishDiscard = false;
        mVoiceTargetPackage = null;
        mVoiceTargetFieldId = 0;
        mVoiceStartedWithViewShown = false;
        final VoiceSession client = mVibeVoiceClient;
        mVibeVoiceClient = null;
        if (client != null) client.cancel();
        VoiceOverlay.hide(this);
        VoiceSessionService.detach(this);
        updateVoiceInputState(false);
    }

    /**
     * Brings the background waves in line with {@link #mIsRecordingVoice}. Called from
     * {@link #updateVoiceInputState} for the state changes themselves, and from
     * {@link #onWindowShown} because the input view is thrown away and re-inflated on an
     * orientation, theme or keyboard-height change: the new VoiceWaveView starts stopped and hidden
     * while the microphone is still running, and nothing else would ever start it again.
     *
     * <p>Must be called on the UI thread.
     */
    private void syncVoiceWaves() {
        if (mKeyboardSwitcher == null || mKeyboardSwitcher.getVoiceWaveView() == null) return;
        final VoiceWaveView waves = mKeyboardSwitcher.getVoiceWaveView();
        // Read the field here rather than capturing it before the post. handleVoiceInput calls
        // updateVoiceInputState(true) *before* it assigns mVibeVoiceClient, so a capture reads null
        // and silently stops the animation instead of starting it. The posted runnable is queued
        // behind the current UI message, so by the time it runs the field is set.
        final VoiceSession client = mVibeVoiceClient;
        // Every path that ends a session -- the user stopping it, the microphone being silenced by
        // another app, recovery running out, the connection dying -- goes through
        // finishVoiceSession and lands here with mIsRecordingVoice false, so none of them can
        // leave an animation running.
        if (mIsRecordingVoice && client != null) {
            waves.start(client);
        } else {
            waves.stop();
        }
    }

    public void handleVoiceInput() {
        VibeVoiceDebugLogger
                .log("handleVoiceInput called, recording=" + mIsRecordingVoice + ", stopping=" + mIsStoppingVoice);
        try {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this,
                    android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                android.content.Intent intent = new android.content.Intent(this, PermissionActivity.class);
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                intent.putExtra(PermissionActivity.EXTRA_FROM_KEYBOARD, true);
                startActivity(intent);
                return;
            }

            if (mVibeVoiceClient != null) {
                if (mIsStoppingVoice) {
                    // Force finish if clicked again during stopping phase
                    finishVoiceSession(mVoiceComposingText, true);
                    return;
                }
                mIsStoppingVoice = true;
                VoiceSessionService.showFinishing();
                mVibeVoiceClient.stopStreaming();
                redrawSpaceKey();
                return;
            }

            // The same fields a running session is aborted for when focus moves into them: nothing
            // spoken should reach a password field or a private tab, so a session does not start there.
            final EditorInfo field = getCurrentInputEditorInfo();
            if ((field != null && InputTypeUtils.isAnyPasswordInputType(field.inputType))
                    || mSettings.getCurrent().mInputAttributes.mNoLearning) {
                showVoiceMessage(R.string.vibevoice_blocked_private_field);
                return;
            }

            // Dictation is a live stream to a server. Without a network the session would record,
            // draw its waves and reach nobody, and the user would find that out half a minute later
            // when the reconnect window ran out -- with everything they said in the meantime gone.
            if (!hasUsableNetwork()) {
                showVoiceMessage(R.string.vibevoice_no_network);
                VibeVoiceDebugLogger.log("Dictation not started: no usable network");
                return;
            }

            String apiKey = VibeVoiceClient.getApiKey(this);
            if (apiKey == null) {
                // The wizard retries the trial key for the user -- but only if it is still
                // listening and the trial is not already spent. Otherwise the mic key falls back
                // to sending the user to settings rather than doing nothing.
                if (VibeVoiceClient.isSetupWizardActive(this)
                        && !VibeVoiceClient.isTrialSpent(this)
                        && VibeVoiceClient.triggerTrialRetry(this)) {
                    VibeVoiceDebugLogger.log("Voice input requested in setup wizard without key: triggered retry");
                    return;
                }
                android.widget.Toast
                        .makeText(this, R.string.vibevoice_not_linked, android.widget.Toast.LENGTH_LONG).show();
                launchSettings("vibevoice");
                return;
            }
            // A trial the server has already refused will refuse this one too. Asking again means a
            // connection, an auth frame and a second of dead air to learn something we were told
            // last time, so the invitation comes straight away instead.
            if (!VibeVoiceClient.isLinked(this) && VibeVoiceClient.isTrialSpent(this)) {
                android.widget.Toast
                        .makeText(this, R.string.vibevoice_trial_over, android.widget.Toast.LENGTH_LONG).show();
                launchSettings("vibevoice");
                return;
            }

            mVoiceComposingText = ""; // Clear state at start
            mVoiceCommittedPrefix = "";
            mVoiceSegmentFull = "";
            mVoicePendingText.setLength(0);
            mVoiceFinishDiscard = false;
            mVoiceSessionText.setLength(0);
            mVoiceTailMissingMs = -1;
            mVoiceSessionStartedAt = android.os.SystemClock.elapsedRealtime();
            mVoiceEndExplained = false;
            mVoiceCommitLost = false;
            mIsStoppingVoice = false;
            final int sessionId = ++mVoiceSessionId;
            final EditorInfo startEditor = getCurrentInputEditorInfo();
            mVoiceTargetPackage = startEditor == null ? null : startEditor.packageName;
            mVoiceTargetFieldId = startEditor == null ? 0 : startEditor.fieldId;
            mVoiceStartedWithViewShown = isInputViewShown();
            VibeVoiceDebugLogger.log("Starting new session in " + voiceFieldState());
            helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(this)
                    .edit().putBoolean(Settings.PREF_VOICE_KEY_PULSE, false).apply();
            updateVoiceInputState(true);

            mVibeVoiceClient = VoiceSession.create(this, apiKey, new VibeVoiceListener() {
                @Override
                public void onCommitComposing() {
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient == null || sessionId != mVoiceSessionId)
                            return;
                        commitPendingVoiceText();
                    });
                }

                @Override
                public void onPartial(@NonNull String text, boolean isNewSegment) {
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient == null || sessionId != mVoiceSessionId)
                            return;
                        if (!text.trim().isEmpty()) {
                            helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(LatinIME.this)
                                    .edit().putBoolean(Settings.PREF_HAS_DICTATED, true).apply();
                        }
                        if (isNewSegment) {
                            if (!mVoiceComposingText.isEmpty()) {
                                commitVoiceSegment(mVoiceComposingText);
                            }
                            mVoiceComposingText = "";
                            mVoiceCommittedPrefix = "";
                        }
                        final String shown = voiceRemainder(text);
                        VibeVoiceDebugLogger.logText("onPartial shown (newSegment=" + isNewSegment
                                + ", " + voiceFieldState() + ")", shown);
                        mVoiceComposingText = shown;
                        VoiceSessionService.showTranscript(text);
                        mInputLogic.mConnection.setComposingText(shown, 1);
                    });
                }

                @Override
                public void onFinal(@NonNull String text, boolean isNewSegment) {
                    if (text.trim().isEmpty()) {
                        VibeVoiceDebugLogger.log("[EMPTY_RESULT] onFinal received empty text");
                    } else {
                        VibeVoiceDebugLogger.log("onFinal received, length=" + text.length());
                    }
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient == null || sessionId != mVoiceSessionId)
                            return;
                        if (!text.trim().isEmpty()) {
                            helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(LatinIME.this)
                                    .edit().putBoolean(Settings.PREF_HAS_DICTATED, true).apply();
                        }
                        // The end-of-stream marker carries empty text by protocol. Reaching it while
                        // stopping is the ordinary end of a session and belongs to finishVoiceSession,
                        // which knows about the discard target and about the newline a multiline field
                        // gets. Reaching it any other way -- the server ending the stream itself, a
                        // quota running out -- has no such owner, and the segment on display was being
                        // wiped instead of written.
                        final boolean endOfStreamMarker = text.trim().isEmpty();
                        if (isNewSegment && !(mIsStoppingVoice && endOfStreamMarker)) {
                             if (!mVoiceComposingText.isEmpty()) {
                                commitVoiceSegment(mVoiceComposingText);
                            }
                            mVoiceComposingText = "";
                            mVoiceCommittedPrefix = "";
                        }
                        final String rest = voiceRemainder(text);
                        if (!mIsStoppingVoice) {
                            // Per the protocol the server may finalize a segment while the stream is
                            // still open -- VibeVoiceClient only closes the socket on a final when it
                            // has stopped streaming. Ending the session here would drop everything the
                            // user says afterwards, so commit the segment and keep recording.
                            if (!rest.trim().isEmpty()) {
                                commitVoiceSegment(rest);
                            }
                            mVoiceComposingText = "";
                            mVoiceCommittedPrefix = "";
                            return;
                        }
                        finishVoiceSession(rest, mIsStoppingVoice);
                    });
                }

                @Override
                public void onError(@NonNull String error) {
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient == null || sessionId != mVoiceSessionId) return;
                        mVoiceEndExplained = true;
                        // Not a fault: the free minutes ran out. The server keeps this code
                        // distinct from invalid_api_key precisely so this branch can exist -- one
                        // is an invitation to link an account, the other is something broken, and
                        // showing "Dictation error: trial_exhausted" would make the first look like
                        // the second.
                        if (VibeVoiceClient.ERR_LINK_LOST.equals(error)) {
                            // Not a fault in the product. The session is over because the radio
                            // went away for longer than the buffer could cover, and everything
                            // transcribed before that is committed rather than dropped.
                            mVoiceLinkDegraded = false;
                            finishVoiceSession(mVoiceComposingText, false);
                            showVoiceMessage(R.string.vibevoice_connection_lost);
                            return;
                        }
                        if (VibeVoiceClient.ERR_TRIAL_EXHAUSTED.equals(error)) {
                            VibeVoiceClient.markTrialSpent(LatinIME.this);
                            finishVoiceSession(mVoiceComposingText, false);
                            android.widget.Toast
                                    .makeText(LatinIME.this, R.string.vibevoice_trial_over, android.widget.Toast.LENGTH_LONG)
                                    .show();
                            launchSettings("vibevoice");
                            return;
                        }
                        showVoiceMessage(getString(R.string.vibevoice_error, error));
                        finishVoiceSession(mVoiceComposingText, false);
                    });
                }

                @Override
                public void onLinkQualityChanged(boolean degraded) {
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient == null || sessionId != mVoiceSessionId) return;
                        if (mVoiceLinkDegraded == degraded) return;
                        mVoiceLinkDegraded = degraded;
                        // The space bar, not a toast. It already carries the running timer, so the
                        // user is looking at it; a toast would cover the text being dictated and
                        // would still be on screen after the connection came back. Redrawn at once
                        // rather than waiting for the next per-second tick: the point of the message
                        // is that it arrives while the user is still talking.
                        final MainKeyboardView spaceView =
                                mKeyboardSwitcher == null ? null : mKeyboardSwitcher.getMainKeyboardView();
                        if (spaceView != null) spaceView.invalidateSpaceKey();
                    });
                }

                @Override
                public void onWarning(@NonNull String code) {
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient == null || sessionId != mVoiceSessionId) return;
                        mVoiceEndExplained = true;
                        final int messageRes = VibeVoiceClient.WARN_MIC_BUSY.equals(code)
                                ? R.string.vibevoice_mic_busy
                                : R.string.vibevoice_mic_unavailable;
                        showVoiceMessage(messageRes);
                        // The client is winding the session down through the normal stop path, so
                        // the pending final result still arrives. Do NOT finish the session here —
                        // doing so is what used to drop the already-transcribed text on the floor.
                        mIsStoppingVoice = true;
                        redrawSpaceKey();
                    });
                }

                @Override
                public void onTailMissing(long unansweredMs) {
                    // Posted on the same handler as onClosed, which the client always calls right
                    // after this, so the flag is in place before finishVoiceSession reads it.
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient != null && sessionId == mVoiceSessionId)
                            mVoiceTailMissingMs = unansweredMs;
                    });
                }

                @Override
                public void onClosed() {
                    mUiHandler.post(() -> {
                        if (mVibeVoiceClient != null && sessionId == mVoiceSessionId) {
                            finishVoiceSession(mVoiceComposingText, mIsStoppingVoice);
                        }
                    });
                }
            });
            // Only when background dictation is on. With it off the session ends with the keyboard
            // anyway, so the service would buy nothing and the notification would announce a
            // capability the user has switched off.
            //
            // Before startStreaming, and while the keyboard is on screen: a microphone-typed
            // foreground service cannot be started from the background, and the whole point of it
            // is to already be running by the time the keyboard is dismissed. The stop callback
            // comes back through handleVoiceInput so the notification's button and the space key
            // end a session by exactly the same path.
            if (isBackgroundDictationUsable()) {
                VoiceSessionService.attach(this, mVibeVoiceClient, () -> mUiHandler.post(() -> {
                    if (sessionId == mVoiceSessionId) handleVoiceInput();
                }));
            }
            mVibeVoiceClient.startStreaming();
        } catch (Exception e) {
            showVoiceMessage(getString(R.string.vibevoice_error, e.getMessage()));
            android.util.Log.e("VibeVoice", "handleVoiceInput error", e);
            mIsStoppingVoice = false;
            updateVoiceInputState(false);
            if (mVibeVoiceClient != null) {
                mVibeVoiceClient.cancel();
                mVibeVoiceClient = null;
                VoiceOverlay.hide(this);
                VoiceSessionService.detach(this);
            }
        }
    }

    /**
     * Background dictation as the setting says, but only while something on screen shows it. That is
     * the notification, or the floating mark: both say a session is running and both can end it.
     * Without either -- POST_NOTIFICATIONS denied on Android 13+ and no mark -- the session would run
     * on with the keyboard gone and nothing saying so. Checked per session, because either
     * permission can be revoked after the switch was turned on.
     *
     * Requiring the notification alone was too strict: it switched background dictation, and with it
     * the mark, off for everyone who allows the mark but not notifications.
     */
    private boolean isBackgroundDictationUsable() {
        final SettingsValues settings = mSettings.getCurrent();
        if (!settings.mVoiceBackgroundEnabled) return false;
        final boolean notificationShows = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU
                || androidx.core.content.ContextCompat.checkSelfPermission(this,
                        android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        final boolean markShows = settings.mVoiceOverlayEnabled && VoiceOverlay.isAllowed(this);
        if (!notificationShows && !markShows) {
            VibeVoiceDebugLogger.log("Background dictation refused: notifications denied and the floating mark is off or not allowed");
            return false;
        }
        return true;
    }

    /**
     * Tells the user something about dictation. In the keyboard when it is on screen, because a
     * toast from the background is dropped on Android 13+ without the notification permission; a
     * toast only when there is no keyboard to show it in.
     */
    private void showVoiceMessage(final CharSequence message) {
        if (mKeyboardSwitcher.showVoiceBanner(message)) return;
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
    }

    private void showVoiceMessage(final int messageRes) {
        showVoiceMessage(getString(messageRes));
    }

    /**
     * Puts a whole dictation into the clipboard, and into the clipboard history with it.
     *
     * The system clipboard rather than the history alone: the history is this keyboard's drawer, and
     * a user who has just dictated into no field at all is usually about to paste somewhere the
     * drawer is not open. Writing it needs no focus here, because an IME is one of the few things
     * Android still lets write to the clipboard without any.
     */
    private void copyVoiceSessionToClipboard(final String text) {
        copyVoiceSessionToClipboard(text, R.string.vibevoice_copied);
    }

    private void copyVoiceSessionToClipboard(final String text, final int messageRes) {
        if (text.isEmpty()) return;
        mClipboardHistoryManager.addTextToHistory(text);
        // Not in incognito, and not out of a password field: addTextToHistory refuses both, and the
        // system clipboard is the more exposed of the two places.
        final EditorInfo field = getCurrentInputEditorInfo();
        if (mSettings.getCurrent().mIncognitoModeEnabled
                || (field != null && InputTypeUtils.isAnyPasswordInputType(field.inputType))) {
            VibeVoiceDebugLogger.log("Dictation not copied: private field or incognito");
            return;
        }
        try {
            final android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard != null)
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("VibeVoice", text));
            showVoiceMessage(messageRes);
        } catch (Exception e) {
            VibeVoiceDebugLogger.log("Could not copy the dictation: " + e.getMessage());
        }
    }

    /**
     * Whether there is a network that has actually reached the internet.
     *
     * This answers "is there a network at all", which is the case worth refusing outright: flight
     * mode, no signal, everything off. A network that is up but useless cannot be told apart from
     * here, and the session's handshake timeout is what catches that one.
     */
    private boolean hasUsableNetwork() {
        try {
            final android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return true; // cannot tell; let the session try
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                final android.net.Network network = cm.getActiveNetwork();
                if (network == null) return false;
                final android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                if (caps == null) return false;
                // INTERNET alone. VALIDATED is the system's own captive-portal probe to Google, and
                // a VPN, a private DNS or an institutional network that blocks it is not offline --
                // refusing there would lock out people whose connection works perfectly. A network
                // that lies is caught by the eight-second handshake timeout instead.
                return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
            }
            final android.net.NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            VibeVoiceDebugLogger.log("Could not read the network state: " + e.getMessage());
            return true;
        }
    }

    /**
     * Reads the field back and says whether what was just written is in it. It never writes again:
     * an app that answers nothing is not proof that nothing arrived, and committing a second time
     * would duplicate text instead of losing it. Only a field that answered and does not hold the
     * text marks the session, so its end puts the dictation on the clipboard -- an app that swaps
     * its field mid-dictation, as the Google search bar does, used to swallow it without a word.
     */
    private void verifyVoiceCommit(final String written) {
        try {
            final InputConnection ic = getCurrentInputConnection();
            if (ic == null) {
                VibeVoiceDebugLogger.log("Commit unverifiable, no connection: " + voiceFieldState());
                return;
            }
            final String tail = written.trim();
            if (tail.isEmpty()) return;
            final int n = Math.min(tail.length(), 32);
            final String needle = tail.substring(tail.length() - n);
            final CharSequence read = ic.getTextBeforeCursor(n + 16, 0);
            if (read == null) {
                VibeVoiceDebugLogger.log("Commit unverifiable, the field did not answer: " + voiceFieldState());
            } else if (read.toString().contains(needle)) {
                VibeVoiceDebugLogger.log("Commit verified in the field (" + voiceFieldState() + ")");
            } else {
                VibeVoiceDebugLogger.logText("COMMIT DID NOT STICK (" + voiceFieldState() + "); the field reads",
                        read.toString());
                mVoiceCommitLost = true;
            }
        } catch (RuntimeException e) {
            VibeVoiceDebugLogger.log("Commit verification threw: " + e);
        }
    }

    /** Commits the dictated piece currently shown as composing text, if a session has one. */
    private void commitPendingVoiceText() {
        if (mVibeVoiceClient == null || mVoiceComposingText.isEmpty()) return;
        commitVoiceSegment(mVoiceComposingText);
        // Held or written, it is off the composing region either way, so the partials that follow
        // must not repeat it.
        mVoiceCommittedPrefix = mVoiceSegmentFull;
        mVoiceComposingText = "";
    }

    /**
     * Whether a commit would actually reach a field -- asked of the app, not of the framework.
     *
     * Every flag that looked like it answered this turned out to answer something else.
     * RichInputConnection.isConnected() reports the connection it was last handed and is never told
     * input finished. getCurrentInputConnection() falls back to the one the binding carries, and the
     * binding outlives the field. getCurrentInputStarted() was the last hope and bug report #10860
     * ended it: with the app swiped away and the floating mark holding the session, the framework
     * reported started=true ic=true editor=true for two minutes while every commit went nowhere.
     *
     * So this asks the only party that knows. Reloading the cache is a round trip into the app's
     * own process; an app that is no longer there to answer fails it, and that is the whole test.
     * It costs an IPC, which is why it is asked once per segment and never per partial.
     */
    private boolean canReachField() {
        if (!getCurrentInputStarted()) return false;
        if (getCurrentInputConnection() == null) return false;
        // Reachable is not the same as right, and the identity of the field is not the test either
        // -- an app whose window went away and came back can hand out the same package and field id
        // over a connection that swallows everything. One signal has been correct in every report:
        // when the keyboard was on screen the text arrived, and when it was not the text was lost,
        // whatever the editor called itself. So that is the rule. Dictation with the keyboard gone
        // waits in the hold buffer, which is what it was built for.
        //
        // Unless there never was a keyboard on screen: with a hardware keyboard attached the input
        // view is never shown, and for that session hidden is its normal state.
        if (mVoiceStartedWithViewShown && !isInputViewShown()) {
            VibeVoiceDebugLogger.log("Field refused, the keyboard is not on screen: " + voiceFieldState());
            return false;
        }
        try {
            // Asking is not enough: the commit goes through RichInputConnection, which caches the
            // connection it was last handed and never refreshes it in commitText. Verifying one
            // connection and then writing to another is how dictation ended up in the app the user
            // had left. resetCaches does both halves -- it re-reads getCurrentInputConnection, so
            // the commit lands where the check looked, and it refills the cache with a round trip
            // that an app which is gone does not answer, which is the honest test.
            return mInputLogic.mConnection.resetCachesUponCursorMoveAndReturnSuccess(
                    mInputLogic.mConnection.getExpectedSelectionStart(),
                    mInputLogic.mConnection.getExpectedSelectionEnd(),
                    false /* shouldFinishComposition */);
        } catch (RuntimeException e) {
            // A process killed mid-transaction throws DeadObjectException through here. Losing the
            // field is the normal case for this code; crashing the keyboard over it is not.
            VibeVoiceDebugLogger.log("Field check failed: " + e);
            return false;
        }
    }

    /** The flags behind the decision, for a log that can be argued with. Cheap: no round trip. */
    private String voiceFieldState() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        final InputConnection ic = getCurrentInputConnection();
        String screen = "?";
        try {
            final PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
            if (power != null) screen = power.isInteractive() ? "on" : "off";
        } catch (Exception ignored) { }
        return "started=" + getCurrentInputStarted()
                + " ic=" + (ic == null ? "null" : Integer.toHexString(System.identityHashCode(ic)))
                + " editor=" + (editor == null ? "null" : editor.packageName + "#" + editor.fieldId)
                + " target=" + mVoiceTargetPackage + "#" + mVoiceTargetFieldId
                + " sameField=" + isVoiceTargetFocused()
                + " viewShown=" + isInputViewShown()
                + " screen=" + screen
                + " held=" + mVoicePendingText.length();
    }

    /**
     * Whether the field with focus is the one this dictation was started in.
     *
     * Bug report of 2026-09-24: the screen dimmed mid-session, input started again on something
     * that was not the user's field -- the log shows started flipping false and back to true while
     * the keyboard stayed hidden -- and that something answered a round trip perfectly well. The
     * segment was committed into it and was never seen again. Reachability is not enough; the text
     * has to go where it was meant to go.
     */
    private boolean isVoiceTargetFocused() {
        final EditorInfo editor = getCurrentInputEditorInfo();
        if (editor == null || mVoiceTargetPackage == null) return false;
        return mVoiceTargetPackage.equals(editor.packageName) && mVoiceTargetFieldId == editor.fieldId;
    }

    /** What is left of a partial once the part already committed within this segment is taken off. */
    private String voiceRemainder(final String text) {
        mVoiceSegmentFull = text;
        if (mVoiceCommittedPrefix.isEmpty()) return text;
        final int matched = matchedPrefixLength(text, mVoiceCommittedPrefix);
        if (matched < 0) {
            // The segment was rewritten rather than extended -- a reconnect replaying audio, or the
            // server revising what it heard. Nothing can be dropped safely, so the prefix is given up.
            VibeVoiceDebugLogger.log("Committed prefix no longer matches the segment; keeping the full text");
            mVoiceCommittedPrefix = "";
            return text;
        }
        // The space after a committed piece is added by commitVoiceSegment.
        return text.substring(matched).replaceFirst("^\\s+", "");
    }

    /**
     * How far into {@code text} the already committed {@code prefix} reaches, or -1 if it does not.
     *
     * Compared letter by letter, ignoring case and anything that is not a letter or digit. A server
     * that finalises "order number" as "Order number 42." has extended the segment, not rewritten
     * it; a plain startsWith called that a rewrite and committed the whole thing a second time.
     */
    private static int matchedPrefixLength(final String text, final String prefix) {
        int i = 0, j = 0;
        while (j < prefix.length()) {
            final char pc = prefix.charAt(j);
            if (!Character.isLetterOrDigit(pc)) { j++; continue; }
            while (i < text.length() && !Character.isLetterOrDigit(text.charAt(i))) i++;
            if (i >= text.length()) return -1;
            if (Character.toLowerCase(text.charAt(i)) != Character.toLowerCase(pc)) return -1;
            i++;
            j++;
        }
        return i;
    }

    private void commitVoiceSegment(String segment) {
        mVoiceSessionText.append(segment).append(' ');
        if (mVoiceFinishDiscard || mVoiceFinishToClipboard) {
            // The mark was dropped on a target and the session is winding down -- the socket takes
            // up to three seconds to close, and a key press or a late final lands in that window.
            // Neither target writes into the field: the X keeps nothing, the clipboard keeps
            // everything, and finishVoiceSession does both from mVoiceSessionText. Writing here
            // would break the one promise the X makes.
            VibeVoiceDebugLogger.logText("Segment not written, the session is ending on a target", segment);
            return;
        }
        if (!canReachField()) {
            // commitText is a no-op without a connection, and says nothing about it.
            mVoicePendingText.append(segment).append(' ');
            VibeVoiceDebugLogger.logText("Segment held, no field (" + voiceFieldState() + ")", segment);
            return;
        }
        // Anything held from before goes in first, or the order of the dictation is scrambled.
        // Written directly rather than through flushPendingVoiceText, which would ask the app a
        // second time what this method just established.
        if (mVoicePendingText.length() > 0) {
            final String held = mVoicePendingText.toString();
            mVoicePendingText.setLength(0);
            VibeVoiceDebugLogger.logText("Flushing held dictation before this segment", held);
            mInputLogic.mConnection.commitText(held, 1);
        }
        mInputLogic.mConnection.commitText(segment + " ", 1);
        VibeVoiceDebugLogger.logText("Segment committed (" + voiceFieldState() + ")", segment);
        verifyVoiceCommit(segment);
    }

    /** Writes out what was dictated while no field was there to take it. */
    private void flushPendingVoiceText() {
        if (mVoicePendingText.length() == 0) return;
        if (!canReachField()) return;
        final String held = mVoicePendingText.toString();
        mVoicePendingText.setLength(0);
        VibeVoiceDebugLogger.logText("Flushing held dictation (" + voiceFieldState() + ")", held);
        mInputLogic.mConnection.commitText(held, 1);
        verifyVoiceCommit(held);
    }

    /**
     * Ends the voice composing region without inserting anything. A plain commitText("") with no
     * composing region replaces the user's selection, so the composing text is only removed when
     * this session actually has some, and the rest is just finishing composition.
     */
    private void clearVoiceComposingRegion() {
        if (!mVoiceComposingText.isEmpty()) mInputLogic.mConnection.setComposingText("", 1);
        mInputLogic.mConnection.finishComposingText();
    }

    private void finishVoiceSession(String text, boolean addNewline) {
        if (mVibeVoiceClient == null)
            return;
        String commitText = text;
        if (commitText.trim().isEmpty() && !mVoiceComposingText.isEmpty()) {
            VibeVoiceDebugLogger.log("[EMPTY_RESULT] final text is empty; falling back to composing text, length=" + mVoiceComposingText.length());
            commitText = mVoiceComposingText;
        }
        // No field to write into -- the keyboard is gone and nothing has focus, which is where a
        // session ended from the notification used to lose its last words silently.
        final boolean noField = !canReachField();
        VibeVoiceDebugLogger.log("finishVoiceSession: " + voiceFieldState() + " toClipboard=" + mVoiceFinishToClipboard
                + " discard=" + mVoiceFinishDiscard + " sessionChars=" + mVoiceSessionText.length());
        if (!mVoiceFinishToClipboard && !mVoiceFinishDiscard && !noField) flushPendingVoiceText();
        if (mVoiceFinishDiscard) {
            // Dropped on the X. What reached a field stays there -- it is already typed -- but
            // nothing further is written, copied or kept in the history. That is what the target says.
            VibeVoiceDebugLogger.log("Session discarded on the X; dropping " + (mVoicePendingText.length() + commitText.length()) + " characters");
            clearVoiceComposingRegion();
        } else if (mVoiceFinishToClipboard || (noField && mVoiceSessionText.length() + commitText.length() > 0)) {
            // Dropped on the clipboard target. Everything this session produced goes there, not into
            // whatever field happens to have focus -- there may well be none, which is the reason the
            // target exists.
            clearVoiceComposingRegion();
            mVoiceSessionText.append(commitText);
            final String all = mVoiceSessionText.toString().trim();
            copyVoiceSessionToClipboard(all);
        } else if (commitText.trim().isEmpty()) {
            VibeVoiceDebugLogger.log("[EMPTY_RESULT] finishVoiceSession: skipping empty commit");
            clearVoiceComposingRegion();
            // The final is empty by protocol whenever every segment was already committed on the way;
            // the session still said something, and the clipboard entry is where it can be found again.
            if (mVoiceSessionText.length() > 0)
                mClipboardHistoryManager.addTextToHistory(mVoiceSessionText.toString().trim());
            // Seconds of recording and not one word back. A short tap does that on purpose; after
            // real talking it means the speech was lost somewhere between the microphone and the
            // server, and ending quietly made the user find out by reading an empty field.
            final long recordedMs = mVoiceSessionStartedAt == 0L
                    ? 0L : android.os.SystemClock.elapsedRealtime() - mVoiceSessionStartedAt;
            final boolean serverUnavailable = mVibeVoiceClient.getServerUnavailable();
            if (mVoiceSessionText.length() == 0 && (recordedMs >= EMPTY_RESULT_WARN_MS || serverUnavailable)
                    && !mVoiceEndExplained && mVoiceTailMissingMs < 0) {
                // A microphone that sent exact zeros is the likelier cause, and the one the user
                // can do something about: another app is holding it.
                final boolean micSilent = mVibeVoiceClient.getMicSilenceSeen();
                VibeVoiceDebugLogger.log("[EMPTY_RESULT] told the user nothing was recognized (" + recordedMs
                        + "ms session, micSilent=" + micSilent + ", serverUnavailable=" + serverUnavailable + ")");
                final String message = micSilent
                        ? getString(R.string.vibevoice_mic_silent)
                        : serverUnavailable ? getString(R.string.vibevoice_server_unavailable)
                        : getString(R.string.vibevoice_nothing_recognized);
                showVoiceMessage(message);
            }
        } else {
            EditorInfo editorInfo = getCurrentInputEditorInfo();
            boolean isMultiline = editorInfo != null &&
                    (editorInfo.inputType & android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
            String suffix = (addNewline && isMultiline) ? "\n" : " ";
            VibeVoiceDebugLogger.logText("finishVoiceSession commit", commitText);
            VibeVoiceDebugLogger.log("finishVoiceSession: length=" + commitText.length() + ", suffix='" + suffix.trim() + "' multiline=" + isMultiline);
            mInputLogic.mConnection.commitText(commitText + suffix, 1);
            verifyVoiceCommit(commitText);
            mVoiceSessionText.append(commitText);
            mClipboardHistoryManager.addTextToHistory(mVoiceSessionText.toString());
            helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(this)
                    .edit().putBoolean(Settings.PREF_HAS_DICTATED, true).apply();
        }
        if (mVoiceCommitLost && !mVoiceFinishDiscard && !mVoiceFinishToClipboard) {
            final String all = mVoiceSessionText.toString().trim();
            VibeVoiceDebugLogger.log("Commit lost in the field; copying " + all.length() + " characters to the clipboard");
            copyVoiceSessionToClipboard(all, R.string.vibevoice_commit_lost);
        }
        mVoiceCommitLost = false;
        if (mVoiceTailMissingMs >= 0 && !mVoiceFinishDiscard) {
            // The server never confirmed the end, so the last stretch may simply not exist as text.
            // That used to be known here and thrown away: the session ended as if it had finished,
            // and the user found out by reading the field. Saying it costs one toast; not saying it
            // costs whatever they said last.
            final long seconds = Math.round(mVoiceTailMissingMs / 1000.0);
            final String message = seconds >= 1
                    ? getString(R.string.vibevoice_tail_missing_seconds, (int) seconds)
                    : getString(R.string.vibevoice_tail_missing);
            VibeVoiceDebugLogger.log("Told the user the tail may be missing (" + mVoiceTailMissingMs + "ms unanswered)");
            showVoiceMessage(message);
        }
        mVoiceTailMissingMs = -1;
        mVoiceComposingText = "";
        mVoiceCommittedPrefix = "";
        mVoicePendingText.setLength(0);
        mVoiceSessionText.setLength(0);
        mVoiceFinishToClipboard = false;
        mVoiceFinishDiscard = false;
        // cancel, not stop: the session is over here. A stop is a no-op on a session that is
        // already stopping, which left a v2 session reconnecting -- and resending buffered audio
        // the keyboard would never show -- for up to a minute after a second tap.
        mVibeVoiceClient.cancel();
        mVibeVoiceClient = null;
        mIsStoppingVoice = false;
        VoiceOverlay.hide(this);
        VoiceSessionService.detach(this);
        updateVoiceInputState(false);
        mKeyboardSwitcher.updateShiftState(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    public void onTextInput(@Nullable String rawText) {
        if (rawText == null) return;
        if (mIsRecordingVoice) commitPendingVoiceText();
        // TODO: have the keyboard pass the correct key code when we need it.
        Event event = Event.createSoftwareTextEvent(rawText, KeyCode.MULTIPLE_CODE_POINTS, null);
        InputTransaction completeInputTransaction = mInputLogic.onTextInput(mSettings.getCurrent(),
            event, mKeyboardSwitcher.getKeyboardCapsMode(), mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
        mInputLogic.restartSuggestionsOnWordTouchedByCursor(mSettings.getCurrent(),
                mKeyboardSwitcher.getCurrentKeyboardScript());
        mKeyboardSwitcher.onEvent(event, getCurrentAutoCapsState(), getCurrentRecapitalizeState());
    }

    public void onStartBatchInput() {
        mInputLogic.onStartBatchInput(mSettings.getCurrent(), mKeyboardSwitcher, mHandler);
        mGestureConsumer.onGestureStarted(mRichImm.getCurrentSubtypeLocale(), mKeyboardSwitcher.getKeyboard());
    }

    public void onUpdateBatchInput(final InputPointers batchPointers) {
        mInputLogic.onUpdateBatchInput(batchPointers);
    }

    public void onEndBatchInput(final InputPointers batchPointers) {
        mInputLogic.onEndBatchInput(batchPointers);
        mGestureConsumer.onGestureCompleted(batchPointers);
    }

    public void onCancelBatchInput() {
        mInputLogic.onCancelBatchInput(mHandler);
        mGestureConsumer.onGestureCanceled();
    }

    /**
     * To be called after the InputLogic has gotten a chance to act on the suggested
     * words by the
     * IME for the full gesture, possibly updating the TextView to reflect the first
     * suggestion.
     * <p>
     * This method must be run on the UI Thread.
     * 
     * @param suggestedWords suggested words by the IME for the full gesture.
     */
    public void onTailBatchInputResultShown(final SuggestedWords suggestedWords) {
        mGestureConsumer.onImeSuggestionsProcessed(suggestedWords,
                mInputLogic.getComposingStart(), mInputLogic.getComposingLength(),
                mDictionaryFacilitator);
    }

    // This method must run on the UI Thread.
    private void showGesturePreviewAndSetSuggestions(@NonNull final SuggestedWords suggestedWords,
            final boolean dismissGestureFloatingPreviewText) {
        setSuggestions(suggestedWords);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        mainKeyboardView.showGestureFloatingPreviewText(suggestedWords,
                dismissGestureFloatingPreviewText /* dismissDelayed */);
    }

    public boolean hasSuggestionStripView() {
        return null != mSuggestionStripView;
    }

    private void setSuggestedWords(final SuggestedWords suggestedWords) {
        final SettingsValues currentSettingsValues = mSettings.getCurrent();
        mInputLogic.setSuggestedWords(suggestedWords);
        // TODO: Modify this when we support suggestions with hard keyboard
        if (!hasSuggestionStripView()) {
            return;
        }
        if (!onEvaluateInputViewShown()) {
            return;
        }

        final boolean isEmptyApplicationSpecifiedCompletions =
                currentSettingsValues.mInputAttributes.mApplicationSpecifiedCompletionOn
                        && suggestedWords.isEmpty();
        final boolean noSuggestionsFromDictionaries = suggestedWords.isEmpty()
                || suggestedWords.isPunctuationSuggestions()
                || isEmptyApplicationSpecifiedCompletions;

        if (currentSettingsValues.mSuggestionsEnabled
                || currentSettingsValues.mInputAttributes.mApplicationSpecifiedCompletionOn
                // We should clear the contextual strip if there is no suggestion from dictionaries.
                || noSuggestionsFromDictionaries) {
            mSuggestionStripView.setSuggestions(suggestedWords,
                    mRichImm.getCurrentSubtype().isRtlSubtype());
            // Auto hide the toolbar if dictionary suggestions are available
            if (currentSettingsValues.mAutoHideToolbar && !noSuggestionsFromDictionaries) {
                mSuggestionStripView.setToolbarVisibility(false);
            }
        }
    }

    @Override
    public void setSuggestions(final SuggestedWords suggestedWords) {
        if (suggestedWords.isEmpty()) {
            // avoids showing clipboard suggestion when starting gesture typing
            // should be fine, as there will be another suggestion in a few ms
            // (but not a great style to avoid this visual glitch, maybe revert this commit
            // and replace with sth better)
            if (suggestedWords.mInputStyle != SuggestedWords.INPUT_STYLE_UPDATE_BATCH)
                setNeutralSuggestionStrip();
        } else {
            setSuggestedWords(suggestedWords);
        }
        // Cache the auto-correction in accessibility code so we can speak it if the
        // user
        // touches a key that will insert it.
        AccessibilityUtils.Companion.getInstance().setAutoCorrection(suggestedWords);
    }

    @Override
    public void showSuggestionStrip() {
        if (hasSuggestionStripView()) {
            mSuggestionStripView.setToolbarVisibility(false);
        }
    }

    // Called from {@link SuggestionStripView} through the {@link
    // SuggestionStripView#Listener}
    // interface
    @Override
    public void pickSuggestionManually(final SuggestedWordInfo suggestionInfo) {
        final InputTransaction completeInputTransaction = mInputLogic.onPickSuggestionManually(
                mSettings.getCurrent(), suggestionInfo,
                mKeyboardSwitcher.getKeyboardCapsMode(),
                mKeyboardSwitcher.getCurrentKeyboardScript(),
                mHandler);
        updateStateAfterInputTransaction(completeInputTransaction);
    }

    /**
     * Checks if a recent clipboard suggestion is available. If available, it is set
     * in suggestion strip.
     * returns whether a clipboard suggestion has been set.
     */
    public boolean tryShowClipboardSuggestion() {
        if (!hasSuggestionStripView()) return false;
        View clipboardView = mClipboardHistoryManager.getClipboardSuggestionView(getCurrentInputEditorInfo(), mSuggestionStripView);
        if (clipboardView != null) {
            mSuggestionStripView.setExternalSuggestionView(clipboardView, false);
            return true;
        }
        return false;
    }

    // This will first try showing a clipboard suggestion. On success, the toolbar
    // will be hidden
    // if the "Auto hide toolbar" is enabled. Otherwise, an empty suggestion strip
    // (if prediction
    // is enabled) or punctuation suggestions (if it's disabled) will be set.
    // Then, the toolbar will be shown automatically if the relevant setting is
    // enabled
    // and there is a selection of text or it's the start of a line.
    @Override
    public void setNeutralSuggestionStrip() {
        final SettingsValues currentSettings = mSettings.getCurrent();
        if (tryShowClipboardSuggestion()) {
            // clipboard suggestion has been set
            if (hasSuggestionStripView() && currentSettings.mAutoHideToolbar)
                mSuggestionStripView.setToolbarVisibility(false);
            return;
        }
        final SuggestedWords neutralSuggestions = currentSettings.mSuggestPunctuation
                ? currentSettings.mPunctuationSuggestions
                : SuggestedWords.getEmptyInstance();
        setSuggestedWords(neutralSuggestions);
        if (hasSuggestionStripView() && currentSettings.mAutoShowToolbar) {
            final int codePointBeforeCursor = mInputLogic.mConnection.getCodePointBeforeCursor();
            if (mInputLogic.mConnection.hasSelection()
                    || codePointBeforeCursor == Constants.NOT_A_CODE
                    || codePointBeforeCursor == Constants.CODE_ENTER) {
                mSuggestionStripView.setToolbarVisibility(true);
            }
        }
    }

    @Override
    public void removeSuggestion(final String word) {
        mDictionaryFacilitator.removeWord(word);
    }

    @Override
    public void removeExternalSuggestions() {
        setNeutralSuggestionStrip();
        mHandler.postResumeSuggestions(false);
    }

    private void loadKeyboard() {
        // Since we are switching languages, the most urgent thing is to let the
        // keyboard graphics
        // update. LoadKeyboard does that, but we need to wait for buffer flip for it to
        // be on
        // the screen. Anything we do right now will delay this, so wait until the next
        // frame
        // before we do the rest, like reopening dictionaries and updating suggestions.
        // So we
        // post a message.
        mHandler.postReopenDictionaries();
        loadSettings();
        if (mKeyboardSwitcher.getMainKeyboardView() != null) {
            // Reload keyboard because the current language has been changed.
            mKeyboardSwitcher.reloadMainKeyboard();
        }
    }

    /**
     * After an input transaction has been executed, some state must be updated.
     * This includes
     * the shift state of the keyboard and suggestions. This method looks at the
     * finished
     * inputTransaction to find out what is necessary and updates the state
     * accordingly.
     * 
     * @param inputTransaction The transaction that has been executed.
     */
    private void updateStateAfterInputTransaction(final InputTransaction inputTransaction) {
        switch (inputTransaction.getRequiredShiftUpdate()) {
            case InputTransaction.SHIFT_UPDATE_LATER -> mHandler.postUpdateShiftState();
            case InputTransaction.SHIFT_UPDATE_NOW -> mKeyboardSwitcher
                    .updateShiftState(getCurrentAutoCapsState(), getCurrentRecapitalizeState());
            default -> {
            } // SHIFT_NO_UPDATE
        }
        if (inputTransaction.requiresUpdateSuggestions()) {
            final int inputStyle;
            if (inputTransaction.getEvent().isSuggestionStripPress()) {
                // Suggestion strip press: no input.
                inputStyle = SuggestedWords.INPUT_STYLE_NONE;
            } else if (inputTransaction.getEvent().isGesture()) {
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

    public void hapticAndAudioFeedback(final int code, final int repeatCount,
            final HapticEvent hapticEvent) {
        final MainKeyboardView keyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (keyboardView != null && keyboardView.isInDraggingFinger()) {
            // No need to feedback while finger is dragging.
            return;
        }
        if (repeatCount > 0) {
            // No need to feedback when repeat delete/cursor keys will have no effect.
            switch (code) {
                case KeyCode.DELETE, KeyCode.ARROW_LEFT, KeyCode.ARROW_UP, KeyCode.WORD_LEFT, KeyCode.PAGE_UP:
                    if (!mInputLogic.mConnection.canDeleteCharacters())
                        return;
                    break;
                case KeyCode.ARROW_RIGHT, KeyCode.ARROW_DOWN, KeyCode.WORD_RIGHT, KeyCode.PAGE_DOWN:
                    if (!mInputLogic.mConnection.hasTextAfterCursor())
                        return;
                    break;
            }
            // TODO: Use event time that the last feedback has been generated instead of
            // relying on
            // a repeat count to thin out feedback.
            if (repeatCount % PERIOD_FOR_AUDIO_AND_HAPTIC_FEEDBACK_IN_KEY_REPEAT == 0) {
                return;
            }
        }
        final AudioAndHapticFeedbackManager feedbackManager =
                AudioAndHapticFeedbackManager.getInstance();

        feedbackManager.performHapticFeedback(keyboardView, hapticEvent);
        feedbackManager.performAudioFeedback(code, hapticEvent);
    }

    // Hooks for hardware keyboard
    @Override
    public boolean onKeyDown(final int keyCode, final KeyEvent keyEvent) {
        if (mKeyboardActionListener.onKeyDown(keyCode, keyEvent))
            return true;
        return super.onKeyDown(keyCode, keyEvent);
    }

    @Override
    public boolean onKeyUp(final int keyCode, final KeyEvent keyEvent) {
        if (mKeyboardActionListener.onKeyUp(keyCode, keyEvent))
            return true;
        return super.onKeyUp(keyCode, keyEvent);
    }

    // onKeyDown and onKeyUp are the main events we are interested in. There are two
    // more events
    // related to handling of hardware key events that we may want to implement in
    // the future:
    // boolean onKeyLongPress(final int keyCode, final KeyEvent event);
    // boolean onKeyMultiple(final int keyCode, final int count, final KeyEvent
    // event);

    // receive ringer mode change.
    private final BroadcastReceiver mRingerModeChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            final String action = intent.getAction();
            if (AudioManager.RINGER_MODE_CHANGED_ACTION.equals(action)) {
                boolean dnd;
                try {
                    dnd = android.provider.Settings.Global.getInt(context.getContentResolver(), "zen_mode") != 0;
                } catch (android.provider.Settings.SettingNotFoundException e) {
                    dnd = false;
                    Log.w(TAG, "zen_mode setting not found, assuming disabled");
                }
                Log.i(TAG, "ringer mode changed, zen_mode on: " + dnd);
                AudioAndHapticFeedbackManager.getInstance().onRingerModeChanged(dnd);
            }
        }
    };

    public ClipboardHistoryManager getClipboardHistoryManager() {
        return mClipboardHistoryManager;
    }

    void launchSettings() {
        launchSettings(null);
    }

    void launchSettings(String startDestination) {
        mInputLogic.commitTyped(mSettings.getCurrent(), LastComposedWord.NOT_A_SEPARATOR);
        requestHideSelf(0);
        final MainKeyboardView mainKeyboardView = mKeyboardSwitcher.getMainKeyboardView();
        if (mainKeyboardView != null) {
            mainKeyboardView.closing();
        }
        final Intent intent = new Intent();
        intent.setClass(LatinIME.this, SettingsActivity2.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (startDestination != null) {
            intent.putExtra("startDestination", startDestination);
        }
        startActivity(intent);
    }

    public void launchEmojiSearch() {
        Log.d(EmojiSearchActivityKt.TAG, "before activity launch");
        startActivity(new Intent().setClass(this, EmojiSearchActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
    }

    private void onEmojiSearchDone(Intent intent) {
        Log.d(EmojiSearchActivityKt.TAG, "after activity closing. isEmojiSearch: " + isEmojiSearch() + ". Intent: " + intent +
                (intent != null ? ". imeClosed: " + isImeClosed(intent) + ". selected emoji: " + getSelectedEmoji(intent) : ""));
        if (intent != null && EmojiSearchActivity.EMOJI_SEARCH_DONE_ACTION.equals(intent.getAction()) && ! isEmojiSearch()) {
            if (isImeClosed(intent)) {
                requestHideSelf(0);
            } else {
                mHandler.postDelayed(mKeyboardSwitcher::setEmojiKeyboard, 100);
                if (intent.hasExtra(EmojiSearchActivity.EMOJI_KEY)) {
                    onTextInput(intent.getStringExtra(EmojiSearchActivity.EMOJI_KEY));
                }
            }
        }
    }

    private static boolean isImeClosed(Intent intent) {
        return intent.getBooleanExtra(EmojiSearchActivity.IME_CLOSED_KEY, false);
    }

    private static String getSelectedEmoji(Intent intent) {
        return intent.getStringExtra(EmojiSearchActivity.EMOJI_KEY);
    }

    public boolean isEmojiSearch() {
        return getEmojiSearchActivityHeight() > 0;
    }

    private int getEmojiSearchActivityHeight() {
        return EmojiSearchActivity.Companion.decodePrivateImeOptions(getCurrentInputEditorInfo()).height();
    }

    public void dumpDictionaryForDebug(final String dictName) {
        if (!mDictionaryFacilitator.isActive()) {
            resetDictionaryFacilitatorIfNecessary();
        }
        mDictionaryFacilitator.dumpDictionaryForDebug(dictName);
    }

    public void debugDumpStateAndCrashWithException(final String context) {
        final SettingsValues settingsValues = mSettings.getCurrent();
        String s = settingsValues.toString() + "\nAttributes : " + settingsValues.mInputAttributes +
                "\nContext : " + context;
        throw new RuntimeException(s);
    }

    @Override
    protected void dump(final FileDescriptor fd, final PrintWriter fout, final String[] args) {
        super.dump(fd, fout, args);

        Printer p = new PrintWriterPrinter(fout);
        p.println("LatinIME state :");
        p.println("  VersionCode = " + BuildConfig.VERSION_CODE);
        p.println("  VersionName = " + BuildConfig.VERSION_NAME);
        Keyboard keyboard = mKeyboardSwitcher.getKeyboard();
        KeyboardMode keyboardMode = keyboard != null ? keyboard.mId.getMode() : null;
        p.println("  Keyboard mode = " + keyboardMode);
        SettingsValues settingsValues = mSettings.getCurrent();
        p.println(settingsValues.dump());
        p.println(mDictionaryFacilitator.dump(this));
    }

    // slightly modified from Simple Keyboard:
    // https://github.com/rkkr/simple-keyboard/blob/master/app/src/main/java/rkr/simplekeyboard/inputmethod/latin/LatinIME.java
    @SuppressWarnings("deprecation")
    private void setNavigationBarColor() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (!settingsValues.mCustomNavBarColor)
            return;
        final int color = settingsValues.mColors.get(ColorType.NAVIGATION_BAR);
        final Window window = getWindow().getWindow();
        if (window == null)
            return;
        mOriginalNavBarColor = window.getNavigationBarColor();
        window.setNavigationBarColor(color);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        final View view = window.getDecorView();
        mOriginalNavBarFlags = view.getSystemUiVisibility();
        if (ColorUtilKt.isBrightColor(color)) {
            view.setSystemUiVisibility(mOriginalNavBarFlags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            view.setSystemUiVisibility(mOriginalNavBarFlags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    @SuppressWarnings("deprecation")
    private void clearNavigationBarColor() {
        final SettingsValues settingsValues = mSettings.getCurrent();
        if (!settingsValues.mCustomNavBarColor)
            return;
        final Window window = getWindow().getWindow();
        if (window == null) {
            return;
        }
        window.setNavigationBarColor(mOriginalNavBarColor);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        final View view = window.getDecorView();
        view.setSystemUiVisibility(mOriginalNavBarFlags);
    }

    // On HUAWEI devices with Android 12: a white bar may appear in landscape mode
    // (issue #231)
    // We therefore need to make the color of the status bar transparent
    private void workaroundForHuaweiStatusBarIssue() {
        final Window window = getWindow().getWindow();
        if (window == null) {
            return;
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.S && Build.MANUFACTURER.equals("HUAWEI")) {
            window.setStatusBarColor(Color.TRANSPARENT);
        }
    }

    @SuppressLint("SwitchIntDef")
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        switch (level) {
            case TRIM_MEMORY_RUNNING_LOW, TRIM_MEMORY_RUNNING_CRITICAL, TRIM_MEMORY_COMPLETE -> {
                KeyboardLayoutSet.Companion.onSystemLocaleChanged(); // clears caches, nothing else
                mKeyboardSwitcher.trimMemory();
            }
            // deallocateMemory always called on hiding, and should not be called when
            // showing
        }
    }

    public void setGestureDataGatheringMode(EditorInfo editorInfo, boolean restarting) {
        if (editorInfo == null) return;
        // only for gesture data gathering, remove when data gathering phase is done (end of 2026 latest)
        if (GestureDataGatheringSettings.INSTANCE.isInActiveGatheringMode(editorInfo)) {
            mDictionaryFacilitator = GestureDataGatheringKt.getGestureDataActiveFacilitator();
            GestureDataGatheringKt.useBackgroundGathering = false;
            mKeyboardSwitcher.setBackgroundGatheringIndicator(false, false, false);
        } else {
            mDictionaryFacilitator = mOriginalDictionaryFacilitator;

            // no active mode, check for background mode
            boolean useBackground = GestureDataGatheringKt.setUseBackgroundGathering(this, editorInfo);
            mKeyboardSwitcher.setBackgroundGatheringIndicator(useBackground, false, false);
            // restarting means we're still in the same field, so don't clear anything in discard-by-default mode
            if (!restarting || !GestureDataGatheringSettings.INSTANCE.isDiscardByDefault(this))
                BackgroundGatheringCache.saveOrClear(this);
        }
        GestureDataGatheringSettings.INSTANCE.showEndNotificationIfNecessary(this); // will do nothing for a long time
        mInputLogic.setFacilitator(mDictionaryFacilitator);
    }
}
