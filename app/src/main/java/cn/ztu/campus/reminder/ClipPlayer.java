package cn.ztu.campus.reminder;

import android.content.Context;
import android.media.MediaPlayer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import cn.ztu.campus.data.VoiceSpeech;

/**
 * 兜底语音的片段播放器：把 assets/voice/ 里的 mp3 片段按顺序拼着放完。
 * 用于设备没有可用 TTS 引擎时（ExamSpeaker 的兜底路径）。
 *
 * 片段首次播放前从 assets 复制到 cacheDir（assets 里的资源可能被压缩，
 * openFd 不一定可用，复制成普通文件最稳；总量约几百 KB，一次复制长期复用）。
 * 单个片段损坏/缺失时跳过它继续放后面的，绝不因为音频问题让提醒整个哑掉。
 */
public final class ClipPlayer {

    private static Session sSession;

    private ClipPlayer() {}

    public static synchronized void play(Context context, List<String> clips) {
        stop();
        if (clips == null || clips.isEmpty()) return;
        sSession = new Session(context.getApplicationContext(), clips);
        sSession.next();
    }

    /** 立刻停止当前播放并释放资源（新一次播报/试听开始时调用）。 */
    public static synchronized void stop() {
        if (sSession != null) {
            sSession.release();
            sSession = null;
        }
    }

    /** 一次播报会话：顺序放完片段列表，自然结束或出错后自我清理。 */
    private static final class Session {
        private final Context app;
        private final List<String> clips;
        private int index;
        private MediaPlayer player;
        private boolean released;

        Session(Context app, List<String> clips) {
            this.app = app;
            this.clips = clips;
        }

        synchronized void next() {
            releasePlayerOnly();
            if (released) return;
            if (index >= clips.size()) {
                releaseSelf();
                return;
            }
            final String clip = clips.get(index++);
            try {
                final MediaPlayer mp = new MediaPlayer();
                player = mp;
                mp.setDataSource(ensureFile(clip).getAbsolutePath());
                mp.setOnPreparedListener(p -> {
                    try {
                        p.start();
                    } catch (Exception e) {
                        next();
                    }
                });
                mp.setOnCompletionListener(p -> next());
                mp.setOnErrorListener((p, what, extra) -> {
                    next();
                    return true;
                });
                mp.prepareAsync();
            } catch (Exception e) {
                // 片段缺失/损坏：跳过这条继续后面的。
                next();
            }
        }

        synchronized void release() {
            released = true;
            releasePlayerOnly();
        }

        private void releaseSelf() {
            released = true;
            releasePlayerOnly();
            synchronized (ClipPlayer.class) {
                if (sSession == this) sSession = null;
            }
        }

        private void releasePlayerOnly() {
            if (player != null) {
                try {
                    player.reset();
                    player.release();
                } catch (Exception ignored) { }
                player = null;
            }
        }

        /** 片段落盘到 cacheDir；已存在且非空就直接复用。 */
        private File ensureFile(String clip) throws IOException {
            File dir = new File(app.getCacheDir(), "voice_clips");
            File out = new File(dir, clip + VoiceSpeech.EXT);
            if (out.isFile() && out.length() > 0) return out;
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdirs failed");
            try (InputStream in = app.getAssets().open(VoiceSpeech.DIR + clip + VoiceSpeech.EXT);
                 OutputStream os = new FileOutputStream(out)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) os.write(buf, 0, n);
            }
            return out;
        }
    }
}
