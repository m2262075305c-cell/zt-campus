package cn.ztu.campus.data;

/**
 * 把任意字符串映射成稳定的 32 位正整数（FNV-1a）。
 *
 * 用途：PendingIntent 的 requestCode 与通知 id。原来用 String.hashCode()，两个问题：
 * 1) 可能碰撞，两场考试会互相顶掉闹钟/通知；2) 可能是负数，取 Math.abs(Integer.MIN_VALUE) 仍是负数。
 * 这里统一掩掉符号位，且同一 id 在进程重启后仍是同一个值（AlarmManager 才能正确覆盖/取消）。
 */
public final class StableId {
    private StableId() {}

    public static int of(String key) {
        int hash = 0x811c9dc5;
        if (key != null) {
            for (int i = 0; i < key.length(); i++) {
                hash ^= key.charAt(i);
                hash *= 0x01000193;
            }
        }
        return hash & 0x7fffffff;
    }
}