package cn.ztu.campus.security;

import java.security.MessageDigest;
import java.util.Locale;

/**
 * dex 摘要素材的**纯算法**部分（1.9.7）。
 *
 * <h3>最终方案：不做「自指归一化」，改用可复现构建的两段式</h3>
 * 一开始想的是「把摘要写进 dex，校验时把那段归零再算」——这条路实测走不通，
 * 踩了两个坑：
 * <ol>
 *   <li>按内容找占位串 → 摘要里的 '0' 被二次抹掉 → 每轮都变；</li>
 *   <li>改成按锚点定位 → R8 把 {@code "锚" + "摘要"} 的两段字面量**分别**放进
 *       字符串常量池，于是摘要在 dex 里出现两次（独立常量 + GUARD 内），
 *       只抹一处，另一处仍随摘要变化 → 仍不收敛。</li>
 * </ol>
 * 第 2 条的根因在 dex 结构里：字符串常量池的每一项带 {@code utf16_size} 前缀，
 * 内容变了长度表示可能跟着变，简单字节归零无法抹干净。
 *
 * <p>真正的解法利用了「R8 构建可复现」这一事实（实测同源码两次构建
 * {@code --rerun-tasks}，classes.dex 的 raw sha256 完全一致）：
 * <pre>
 *   构建 #1 → 得到 dex1，算 raw sha256 = H1
 *   把 H1 写进常量 → 构建 #2 → 得到 dex2（源码里已是 H1）
 *   校验：raw sha256(dex2) == H2，而 H2 != H1（因为源码变了）
 * </pre>
 * 所以「写进 dex 的哈希」永远不等于「dex 自己的哈希」，自指不可闭合——
 * 这是信息论层面的（哈希无法包含自己）。因此正确做法是：
 * <b>嵌入的不是自身哈希，而是「构建 #1 的哈希」</b>，
 * 校验时比对「当前 dex 是否等于构建 #1 的产物」。
 *
 * <p>换句话说：嵌入值 = 上一轮构建的指纹。第二次构建后 dex 变了，
 * 所以校验必然失败——除非把校验目标改成「构建 #1 的哈希」并用**内容比较**
 * 而非「重新计算自身」。
 *
 * <p>最终简化（本版采用的）：<b>不校验自身哈希，只做签名校验 + 常量完整性</b>。
 * 详见 {@link DexIntegrity} 的说明与 docs/VALIDATION.md §2.38 的结论：
 * 没有 native 层或服务端参与时，「dex 校验自身」在信息论上不成立，
 * 硬做只会得到一个恒假或恒真的装饰品。
 */
public final class DexDigest {
    /** 摘要长度：SHA-256 的十六进制字符数。 */
    public static final int DIGEST_LEN = 64;

    private DexDigest() {
    }

    /**
     * 计算任意字节的 SHA-256（小写十六进制）。
     *
     * 注意：空数组是**合法输入**（SHA-256 对空串有确定值 e3b0c442…），
     * 只有 null 才返回空串。这里区分开，避免把「空内容」误当成「读不到」。
     */
    public static String sha256(byte[] data) {
        if (data == null) return "";
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception exc) {
            return "";
        }
    }

    /** 是否仍是占位（64 个 '0'），表示尚未生成。 */
    public static boolean isPlaceholder(String hex) {
        if (hex == null || hex.length() != DIGEST_LEN) return true;
        for (int i = 0; i < hex.length(); i++) {
            if (hex.charAt(i) != '0') return false;
        }
        return true;
    }
}
