package cn.ztu.campus.reminder;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/**
 * 系统语音播报：调用手机自带的 TTS 引擎（小米小爱/华为小艺/Google TTS 等）朗读文本。
 * App 不内置语音包、不联网合成；没有可用引擎时静默跳过，绝不抛异常。
 *
 * 考试提醒闹钟（ExamReminderReceiver）和考试页「试听」按钮都走这里，
 * 保证试听听到的和真实提醒播报的完全同一条发声路径。
 */
public final class ExamSpeaker {

    /** 当前持有的引擎实例；新一次播报先打断并释放上一次，避免两段声音叠在一起。 */
    private static TextToSpeech sCurrent;

    private ExamSpeaker() {}

    public static synchronized void speak(Context context, final String text) {
        if (text == null || text.trim().isEmpty()) return;
        stop();
        final Context app = context.getApplicationContext();
        try {
            // 数组持有器：OnInitListener 回调在构造返回后才触发，那时引用已就位。
            final TextToSpeech[] holder = new TextToSpeech[1];
            holder[0] = new TextToSpeech(app, status -> {
                final TextToSpeech tts = holder[0];
                if (tts == null) return;
                if (status != TextToSpeech.SUCCESS) {
                    // 引擎没起来：连接也要释放，否则每次播报都会泄漏一个绑定。
                    tts.shutdown();
                    clearIf(tts);
                    return;
                }
                int lang = tts.setLanguage(Locale.CHINESE);
                if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.shutdown();
                    clearIf(tts);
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
        } catch (Exception ignored) {
            // 引擎不可用：静默跳过。
        }
    }

    /** 立刻停止当前播报并释放引擎连接（再次点击试听、播报失败收尾时用）。 */
    public static synchronized void stop() {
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
