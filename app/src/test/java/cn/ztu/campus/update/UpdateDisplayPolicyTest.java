package cn.ztu.campus.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class UpdateDisplayPolicyTest {
    @Test
    public void keepsUsefulNotesButDropsPlatformAndLinks() {
        String raw = "新增应用内重试\r\n源码见 https://github.com/example/repo\r\n"
                + "Release 下载页\r\n优化更新稳定性";
        assertEquals("新增应用内重试\n优化更新稳定性",
                UpdateDisplayPolicy.releaseNotes(raw));
    }

    @Test
    public void dropsRepositoryMentionsWithoutExposingThem() {
        assertEquals("修复下载中断",
                UpdateDisplayPolicy.releaseNotes("公开仓库说明\n修复下载中断"));
    }

    @Test
    public void handlesEmptyNotes() {
        assertEquals("", UpdateDisplayPolicy.releaseNotes(null));
        assertEquals("", UpdateDisplayPolicy.releaseNotes(" \r\n "));
    }

    @Test
    public void failureMessagesAreGenericAndContainNoExternalAddress() {
        for (String message : new String[]{UpdateDisplayPolicy.checkFailureMessage(),
                UpdateDisplayPolicy.downloadFailureMessage()}) {
            assertFalse(message.toLowerCase(java.util.Locale.ROOT).contains("github"));
            assertFalse(message.contains("http"));
            assertFalse(message.contains("浏览器"));
        }
    }
}
