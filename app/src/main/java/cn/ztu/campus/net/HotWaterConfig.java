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

    public boolean isComplete() {
        return projectId > 0 && userId > 0 && accountId > 0
                && !loginCode.isEmpty() && !telephone.isEmpty() && !snCode.isEmpty();
    }
}