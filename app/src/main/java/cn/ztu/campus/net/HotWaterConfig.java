package cn.ztu.campus.net;

/**
 * 趣智校园热水配置：登录后从服务端返回的账号/项目字段，设备码单独保存。
 * 对应 quzhi 的 HotWaterConfig（已清理作者信息后的参考实现）。
 */
public class HotWaterConfig {
    public int projectId;
    public int userId;
    public int accountId;
    public String loginCode = "";
    public String telephone = "";
    public String snCode = "";
    public String macAddress = "";
    public String phoneSystem = "android";
    public String version = "1.1.11";

    /** 是否已绑定设备（余额/开关阀都需要）。 */
    public boolean isComplete() {
        return isLoggedIn() && !snCode.isEmpty();
    }

    /**
     * 是否已登录（拿到项目/账号/凭证）。
     *
     * <p>与 {@link #isComplete()} 的区别：登录后、还没绑定设备时，
     * 查消息、账户、充值档位都是可以做的，只有余额/开关阀才要求设备。</p>
     */
    public boolean isLoggedIn() {
        return projectId > 0 && userId > 0 && accountId > 0
                && !loginCode.isEmpty() && !telephone.isEmpty();
    }
}