# 鏁版嵁灞傚洖褰掓祴璇曪細JUnit 4锛岀洿鎺ヨ窇鍦?JDK 涓婏紝涓嶄緷璧?Gradle 娴嬭瘯鎵ц鍣ㄣ€?
# 鐢ㄦ硶锛歱owershell -NoProfile -ExecutionPolicy Bypass -File tools\selftest\run.ps1
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$jdk  = Join-Path $root ".tools\jdk17\jdk-17.0.21.1+2\bin"
$java  = Join-Path (Split-Path -Parent $jdk) "bin\java.exe"
$java  = Join-Path $jdk "java.exe"
$javac = Join-Path $jdk "javac.exe"

$libs = Join-Path $root "tools\selftest\libs"
# json 鏄?Android 杩愯鏃惰嚜甯︾殑 org.json锛岀函 JVM 涓嬭鑷繁甯︿竴浠芥墠鑳芥祴 JSON 瑙ｆ瀽瑙勫垯銆?
$cp = @((Join-Path $libs "junit-4.13.2.jar"), (Join-Path $libs "hamcrest-core-1.3.jar"), (Join-Path $libs "json-20231013.jar"), (Join-Path $root "app\libs\gson-2.11.0.jar"), (Join-Path $root "app\libs\Java-WebSocket-1.5.7.jar"), (Join-Path $root "app\libs\slf4j-api-1.7.36.jar")) -join ";"

$src = Join-Path $root "app\src\main\java\cn\ztu\campus\data"
$out = Join-Path $root ".tmp\selftest-classes"
if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force -Path $out | Out-Null

$sources = @(
    (Join-Path $src "Models.java"),
    (Join-Path $src "CourseReminderPolicy.java"),
    (Join-Path $src "ClassProgressPolicy.java"),
    (Join-Path $src "ScheduleSwipePolicy.java"),
    (Join-Path $src "Times.java"),
    (Join-Path $src "CourseConflict.java"),
    (Join-Path $src "IcsFolder.java"),
    (Join-Path $src "StableId.java"),
    (Join-Path $src "SheetLayout.java"),
    (Join-Path $src "NewsBucketPolicy.java"),
    (Join-Path $src "TermPolicy.java"),
    (Join-Path $src "GradeFilterPolicy.java"),
    (Join-Path $src "JwxtLoginPolicy.java"),
    (Join-Path $src "GradeSummaryPolicy.java"),
    (Join-Path $src "GradeTrendPolicy.java"),
    (Join-Path $src "QrCodeParser.java"),
    (Join-Path $src "HotWaterPolicy.java"),
    (Join-Path $src "RechargePolicy.java"),
    (Join-Path $src "HotWaterRepository.java"),
    (Join-Path (Split-Path -Parent $src) "net\HotWaterConfig.java"),
    (Join-Path $src "JwxtAcademicParser.java"),
    (Join-Path $src "JwxtGridParser.java"),
    (Join-Path $src "JwxtFeatureParser.java"),
    (Join-Path $src "JwxtStateParser.java"),
    (Join-Path $src "JwxtFormParser.java"),
    (Join-Path $src "JwxtWarningParser.java"),
    (Join-Path (Split-Path -Parent $src) "net\UrlEncode.java"),
    (Join-Path $src "SecretMask.java"),
    (Join-Path (Split-Path -Parent $src) "security\SecureStrings.java"),
    (Join-Path (Split-Path -Parent $src) "security\ProtectionPolicy.java"),
    (Join-Path (Split-Path -Parent $src) "security\DexDigest.java"),
    (Join-Path (Split-Path -Parent $src) "update\VersionCompare.java"),
    (Join-Path (Split-Path -Parent $src) "update\DownloadPolicy.java"),
    (Join-Path (Split-Path -Parent $src) "update\UpdateDisplayPolicy.java"),
    (Join-Path $src "..\yuketang\YuketangProtocol.java"),
    (Join-Path $src "..\yuketang\YklLesson.java"),
    (Join-Path $src "..\yuketang\YuketangHttp.java"),
    (Join-Path $src "..\yuketang\CookieJar.java"),
    (Join-Path $src "..\yuketang\LessonSocket.java"),
    (Join-Path $src "..\yuketang\YuketangCheckinPolicy.java"),
    (Join-Path $src "..\yuketang\YuketangQrRoute.java"),
    (Join-Path $src "..\yuketang\YuketangLoginPolicy.java"),
    (Join-Path $src "..\yuketang\YuketangHomework.java"),
    (Join-Path $src "..\electric\ElectricProtocol.java"),
    (Join-Path $src "..\electric\ElectricBalance.java"),
    (Join-Path $src "..\electric\ElectricRecord.java"),
    (Join-Path $src "..\electric\ElectricScreenParser.java"),
    (Join-Path $src "..\electric\ElectricDingTalkLink.java"),
    (Join-Path $src "..\ui\LiquidGlassPhysics.java"),
    (Join-Path $src "..\ui\GlassSpring.java"),
    (Join-Path $src "..\ui\GlassComponentPhysics.java"),
    (Join-Path $src "CampusApps.java"),
    (Join-Path $src "EduNotice.java"),
    (Join-Path $src "SessionRenewalPolicy.java"),
    (Join-Path $src "ExamSpeech.java"),
    (Join-Path $src "VoiceSpeech.java"),
    (Join-Path $src "LoginInputPolicy.java"),
    (Join-Path $src "..\net\JwxtSyncPolicy.java"),
    (Join-Path $src "..\data\HomeServiceRanker.java"),
    (Join-Path $src "..\widget\ScheduleWidgetModel.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\LoginInputPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\JwxtSyncPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\HomeServiceUsageTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\widget\ScheduleWidgetModelTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\YuketangCheckinPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\YuketangQrRouteTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\YuketangLoginPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\YuketangHomeworkTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\ElectricBalanceTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\ElectricScreenParserTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\ElectricDingTalkLinkTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\LiquidGlassPhysicsTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\GlassSpringTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\GlassComponentPhysicsTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\CampusAppsTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\EduNoticeTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\SessionRenewalPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\ExamSpeechTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\VoiceSpeechTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\ModelsTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\CourseConflictTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\IcsFolderTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\SheetLayoutTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\NewsBucketPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\TermPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\GradeFilterPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\JwxtLoginPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\GradeSummaryPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\GradeTrendPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\yuketang\LessonSocketTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\QrCodeParserTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\HotWaterPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\RechargePolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\HotWaterRepositoryTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\JwxtAcademicParserTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\JwxtNativeParsersTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\UrlEncodeTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\TimesTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\SecretMaskTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\RedirectPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\SchoolHostPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\security\SecureStringsTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\security\ProtectionPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\security\DexDigestTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\security\ReleaseManifestLogicTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\update\UpdateCheckerTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\update\DownloadPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\update\UpdateDisplayPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\SdkIntegrationTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\CourseReminderPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\ClassProgressPolicyTest.java"),
    (Join-Path $root "app\src\test\java\cn\ztu\campus\data\ScheduleSwipePolicyTest.java")
)
& $javac -encoding UTF-8 -cp $cp -d $out $sources
if ($LASTEXITCODE -ne 0) { Write-Host "COMPILE FAILED"; exit 1 }

& $java -cp "$out;$cp" org.junit.runner.JUnitCore cn.ztu.campus.data.ModelsTest cn.ztu.campus.data.CourseConflictTest cn.ztu.campus.data.IcsFolderTest cn.ztu.campus.data.SheetLayoutTest cn.ztu.campus.data.NewsBucketPolicyTest cn.ztu.campus.data.TermPolicyTest cn.ztu.campus.data.GradeFilterPolicyTest cn.ztu.campus.data.JwxtLoginPolicyTest cn.ztu.campus.data.GradeSummaryPolicyTest cn.ztu.campus.data.QrCodeParserTest cn.ztu.campus.data.HotWaterPolicyTest cn.ztu.campus.data.RechargePolicyTest cn.ztu.campus.data.HotWaterRepositoryTest cn.ztu.campus.data.JwxtAcademicParserTest cn.ztu.campus.data.JwxtNativeParsersTest cn.ztu.campus.data.UrlEncodeTest cn.ztu.campus.data.TimesTest cn.ztu.campus.data.SecretMaskTest cn.ztu.campus.data.RedirectPolicyTest cn.ztu.campus.data.SchoolHostPolicyTest cn.ztu.campus.security.SecureStringsTest cn.ztu.campus.security.ProtectionPolicyTest cn.ztu.campus.security.DexDigestTest cn.ztu.campus.security.ReleaseManifestLogicTest cn.ztu.campus.update.UpdateCheckerTest cn.ztu.campus.update.DownloadPolicyTest cn.ztu.campus.update.UpdateDisplayPolicyTest cn.ztu.campus.data.YuketangCheckinPolicyTest cn.ztu.campus.data.YuketangQrRouteTest cn.ztu.campus.data.YuketangLoginPolicyTest cn.ztu.campus.data.YuketangHomeworkTest cn.ztu.campus.data.ElectricBalanceTest cn.ztu.campus.data.ElectricScreenParserTest cn.ztu.campus.data.ElectricDingTalkLinkTest cn.ztu.campus.data.LiquidGlassPhysicsTest cn.ztu.campus.data.GlassSpringTest cn.ztu.campus.data.GlassComponentPhysicsTest cn.ztu.campus.data.CampusAppsTest cn.ztu.campus.data.EduNoticeTest cn.ztu.campus.data.SessionRenewalPolicyTest cn.ztu.campus.data.ExamSpeechTest cn.ztu.campus.data.VoiceSpeechTest cn.ztu.campus.data.LoginInputPolicyTest cn.ztu.campus.data.JwxtSyncPolicyTest cn.ztu.campus.data.HomeServiceUsageTest cn.ztu.campus.widget.ScheduleWidgetModelTest cn.ztu.campus.data.SdkIntegrationTest cn.ztu.campus.data.CourseReminderPolicyTest cn.ztu.campus.data.ClassProgressPolicyTest cn.ztu.campus.data.ScheduleSwipePolicyTest
$suiteExit = $LASTEXITCODE
if ($suiteExit -eq 0) {
    & $java -cp "$out;$cp" org.junit.runner.JUnitCore cn.ztu.campus.data.GradeTrendPolicyTest cn.ztu.campus.yuketang.LessonSocketTest
    $suiteExit = $LASTEXITCODE
}
exit $suiteExit
