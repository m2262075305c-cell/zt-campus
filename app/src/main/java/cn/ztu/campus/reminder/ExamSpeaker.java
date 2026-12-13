package cn.ztu.campus.reminder;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.List;
import java.util.Locale;

/**
 * 系统语音播报：调用手机自带的 TTS 引擎（小米小爱/华为小艺/Google TTS 等）朗读文本。
 * 不联网合成；设备没有可用引擎或缺中文语音数据时，自动退回 App 自带的
 * 预置语音片段（ClipPlayer + assets/voice/），保证提醒一定能听到声音。
 *
 * 考试提醒闹钟（ExamReminderReceiver）和考试页「试听」按钮都走这里，
 * 保证试听听到的和真实提醒播报的完全同一条发声路径。
 */
public final class ExamSpeaker {

    /** 当前持有的引擎实例；新一次播报先打断并释放上一次，避免两段声音叠在一起。 */
    private static TextToSpeech sCurrent;

    private ExamSpeaker() {}

    /**
     * @param text  系统 TTS 用的完整文案
     * @param clips 系统 TTS 不可用时兜底播放的片段序列（VoiceSpeech.buildClips）
     */
    public static synchronized void speak(Context context, final String text, final List<String> clips) {
        if (text == null || text.trim().isEmpty()) return;
        stop();
        final Context app = context.getApplicationContext();
        try {
            // 数组持有器：OnInitListener 回调在构造返回后才触发，那时引用已就位。
            final TextToSpeech[] holder = new TextToSpeech[1];
            final boolean[] initDone = new boolean[1];
            holder[0] = new TextToSpeech(app, status -> {
                final TextToSpeech tts = holder[0];
                // 关键：没有 TTS 引擎的设备（如 MuMu）上，OnInitListener 会在构造期间
                // 同步回调，此时 holder[0] 还没赋值、仍是 null。这种回调什么也做不了，
                // 绝不能标记 initDone —— 否则看门狗会误判「初始化已完成」而跳过兜底，
                // 结果既没有 TTS 也没有片段，提醒彻底没声音（1.9.50 实测踩过此坑）。
                if (tts == null) return;
                synchronized (ExamSpeaker.class) {
                    initDone[0] = true;
                    if (sCurrent != tts) {
                        // 看门狗已判定引擎不可用并接管播报，丢弃这次迟到的回调。
                        try {
                            tts.shutdown();
                        } catch (Exception ignored) { }
                        return;
                    }
                }
                if (status != TextToSpeech.SUCCESS) {
                    // 引擎没起来（设备没装 TTS）：释放连接，退回自带语音片段。
                    tts.shutdown();
                    clearIf(tts);
                    ClipPlayer.play(app, clips);
                    return;
                }
                int lang = tts.setLanguage(Locale.CHINESE);
                if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                    // 引擎不支持中文：同样退回自带语音片段。
                    tts.shutdown();
                    clearIf(tts);
                    ClipPlayer.play(app, clips);
                    return;
                }
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "exam_reminder");
            });
            holder[0].setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { }
                @Override public void onDone(String utteranceId) { release(holder); }
                @Override public void onError(String utteranceId) { release(holder); }
            });
            sCurrent = holder[0];
            // 看门狗：实测发现没有 TTS 引擎的设备（如 MuMu）bind 失败后
            // OnInitListener 根本不会回调，兜底永远不会触发。
            // 2.5 秒还没完成初始化就当引擎不可用，退回自带语音片段。
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                synchronized (ExamSpeaker.class) {
                    if (sCurrent != holder[0] || initDone[0]) return;
                    try {
                        holder[0].shutdown();
                    } catch (Exception ignored) { }
                    sCurrent = null;
                }
                ClipPlayer.play(app, clips);
            }, 2500);
        } catch (Exception ignored) {
            // 引擎类本身就不可用：退回自带语音片段。
            ClipPlayer.play(app, clips);
        }
    }

    /** 立刻停止当前播报并释放引擎连接（再次点击试听、播报失败收尾时用）。 */
    public static synchronized void stop() {
        ClipPlayer.stop();
        if (sCurrent != null) {
            try {
                sCurrent.stop();
                sCurrent.shutdown();
            } catch (Exception ignored) { }
            sCurrent = null;
        }
    }

    private static void release(TextToSpeech[] holder) {
        synchronized (ExamSpeaker.class) {
            if (holder[0] != null) {
                try {
                    holder[0].shutdown();
                } catch (Exception ignored) { }
                clearIf(holder[0]);
            }
        }
    }

    private static void clearIf(TextToSpeech tts) {
        synchronized (ExamSpeaker.class) {
            if (sCurrent == tts) sCurrent = null;
        }
    }
}
