# 昭院通 R8 规则（1.9.6 加固版）
#
# 目标：让「打开 APK 就能看到 cn.ztu.campus.ui.HomePage」这件事不再成立。
#
# 1.9.5 之前的规则里有这一行：
#     -keep public class cn.ztu.campus.ui.** { public <init>(...); }
# 它把 ui 包每个类名都原样保住了，于是 dex 里全是
#   Lcn/ztu/campus/ui/HomePage; Lcn/ztu/campus/ui/GradesPage; ...
# 等于「开了 R8 但类名一个没混淆」。已删除。
#
# 依据：本工程全量审计过，**没有任何反射**——没有 Class.forName、没有 getField、
# 没有按类名实例化、没有 Serializable/Parcelable 序列化。唯一形似的是
# File.getName()（文件名，与类名无关）。所以除了下面列出的「系统按类名调用」的
# 入口外，其余全部可以改名。

# ---- 基础 ----
-dontwarn cn.ztu.campus.**
# 保留行号用于崩溃定位，但把源文件名统一成 SourceFile（不泄露 Original.java 之类）
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
# 保留注解信息（编译期用，运行时不依赖，留着不增加体积多少但避免边角问题）
-keepattributes *Annotation*

# ---- 必须保留类名：系统按类名实例化 ----
# MainActivity 是 LAUNCHER 入口。
-keep public class cn.ztu.campus.MainActivity { public *; }
# ShareProvider 继承 ContentProvider，由系统按 manifest 里的类名 new 出来，
# 且 getType/query/openFile 是给系统调的回调，必须保住签名。
-keep public class cn.ztu.campus.data.ShareProvider { public *; }
# 两个广播接收器同理（BootReceiver 收开机/改时间，ExamReminderReceiver 收闹钟）。
-keep public class cn.ztu.campus.reminder.ExamReminderReceiver { *; }
-keep public class cn.ztu.campus.reminder.BootReceiver { *; }
# 课前提醒（1.9.64）：系统按 manifest 类名投递闹钟广播。
-keep public class cn.ztu.campus.reminder.CourseReminderReceiver { *; }
# 上课进行态（1.9.64）：上课/下课边界闹钟广播。
-keep public class cn.ztu.campus.reminder.ClassProgressReceiver { *; }
# 桌面课表由 launcher/AppWidgetManager 按 manifest 类名实例化。
-keep public class cn.ztu.campus.widget.ScheduleWidgetProvider { *; }
# 教务会话保活由系统按 manifest 类名实例化 JobService。
-keep,allowoptimization class cn.ztu.campus.net.JwxtKeepAliveService {
    public <init>(...);
}

# ---- 入口 Activity：类名必须保（系统按 manifest 名启动），成员可以混淆 ----
# 注意这里**不用 public *;**：只保类名与无参构造，
# 内部方法与字段照样重命名，缩小可读面。
-keep,allowoptimization class cn.ztu.campus.ui.LoginActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.CasLoginActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.ApiSettingsActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.ContactsActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.CampusServicesActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.CampusHallActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.H5Activity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.CampusMapActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.HotWaterActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.HotWaterRechargeActivity {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.YuketangActivity {
    public <init>(...);
}
# WebView 安全验证通过 @JavascriptInterface 回调，方法名不能因 R8 混淆而失效。
-keep,allowoptimization class cn.ztu.campus.ui.YuketangCaptchaActivity {
    public <init>(...);
}
-keepclassmembers class cn.ztu.campus.ui.YuketangCaptchaActivity$CaptchaBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keep,allowoptimization class cn.ztu.campus.ui.YuketangHomeworkActivity {
    public <init>(...);
}

# ---- 自定义 View：由 Framework 按构造签名实例化（充气/恢复状态路径）----
# GlassDrawable 是 Drawable，不走 XML 充气，但保住构造避免边角问题。
-keep,allowoptimization class cn.ztu.campus.ui.GlassDrawable {
    public <init>(...);
}
-keep,allowoptimization class cn.ztu.campus.ui.RefreshLayout {
    public <init>(...);
}

# ---- 数据字段：字段名写进了 SharedPreferences 的 JSON，混淆会读不回旧缓存 ----
-keepclassmembers class cn.ztu.campus.data.Models$* { <fields>; }
-keepclassmembers class cn.ztu.campus.data.Models { <fields>; }

# ---- ApiResult：诊断页按字段名展示，且 JwxtClient 内部类 Result 有公开字段 ----
-keepclassmembers class cn.ztu.campus.net.ApiResult { <fields>; }
-keepclassmembers class cn.ztu.campus.net.JwxtClient$Result { <fields>; }
-keepclassmembers class cn.ztu.campus.net.Handshake$Outcome { <fields>; }

# ---- 去掉只用于调试的打印（release 里 Log.v/d 直接抹掉，减少信息泄露面）----
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# ---- 完整性校验（1.9.7）----
# IntegrityGuard / DexIntegrity 由 MainActivity 直接调用，R8 本来就不会删；
# 这里只保类名便于日志与诊断阅读（成员可混淆）。
# 注意：**不要**为了「让常量留下来」去加 -keep { *; }——
# 实测那样会把整类钉死、阻断常量传播，反而让 isPlaceholder() 恒真、
# 整条校验链被折叠成 return true（防线静默消失）。
-keep,allowobfuscation class cn.ztu.campus.security.IntegrityGuard { *; }
-keep,allowobfuscation class cn.ztu.campus.security.DexIntegrity { *; }

# ---- 字符串加密：常量池里的 URL/协议字段也要藏 ----
# 说明：真正的字符串加密需要自定义 ClassVisitor（见 SecureStrings.java 的说明），
# 这里用 R8 的 accessibility 收紧 + 关键常量改由代码拼接（见 1.9.6 改动），
# 避免明文常量池被 strings 一把捞完。
-repackageclasses 'o'
-allowaccessmodification
# 同名方法合并 + 成员名全局唯一化，进一步降低反编译可读性
-useuniqueclassmembernames

# ---- zxing core（1.9.18：扫码绑定热水设备）----
# 只用到解码：MultiFormatReader + HybridBinarizer + PlanarYUVLuminanceSource。
# Barcode读者是用 ServiceLoader 风格按名字找的（MultiFormatReader.setHints 里按 BarcodeFormat
# 反射实例化 reader），所以这些实现类不能被改名/删除，否则运行期解不出码。
-keep class com.google.zxing.** { *; }
-dontwarn com.google.zxing.**

# ---- Gson（1.9.64）----
# Gson 内部对字段做反射读写；库自身类名与成员不能被混淆。
# 若未来用 Gson 映射数据模型，对应模型类需再加 -keepclassmembers <fields>，
# 参照上方 Models$* 的写法，避免 SharedPreferences 里的字段名被混淆后读不回。
-keep class com.google.gson.** { *; }
-dontwarn com.google.gson.**

# ---- Java-WebSocket + slf4j-api（1.9.64）----
# WebSocket 客户端为反射自由的事件回调设计，但库内部有按名字查找的握手/草案类，
# 与 zxing 同理整包保留；slf4j-api 无绑定实现时静默（NOP），保留 API 面即可。
-keep class org.java_websocket.** { *; }
-dontwarn org.java_websocket.**
-keep class org.slf4j.** { *; }
-dontwarn org.slf4j.**
