# 上传文件清单

> 生成于 2026-12-02 08:10，最后更新 2026-12-02 08:20，对应 **1.9.16 / versionCode 47**，分支 `main`。
> 这份清单回答一件事：**哪些文件该进 GitHub 仓库、哪些不该、哪些要单独挂 Release。**

---

## 一句话结论

**仓库里跟踪的 155 个文件，就是该上传的全部。** 不用再挑、不用再删。
其余本地文件（密钥、抓包、构建产物、APK、内部交接文档）已被 `.gitignore` 挡住，**不该上传**。

```bash
git add -A          # 已经全部加过，这条现在是空操作
git status          # 干净
git push -u origin main
```

---

## 一、要上传的（155 个，约 3.2 MB）

### 1.1 工程骨架（9 个）—— 别人 clone 下来能编译的前提

| 文件 | 作用 | 缺了会怎样 |
|---|---|---|
| `build.gradle` | 根构建脚本 | 编不过 |
| `settings.gradle` | 模块声明 | 找不到 :app |
| `gradle.properties` | JVM 参数 / AndroidX 开关 | 可能 OOM |
| `gradlew` | Linux/macOS 启动器（**必须 LF**） | mac 用户报 `bad interpreter` |
| `gradlew.bat` | Windows 启动器 | — |
| `gradle/wrapper/gradle-wrapper.jar` | Gradle 自举 | 无法自动下载 Gradle |
| `gradle/wrapper/gradle-wrapper.properties` | 锁定 Gradle 8.14.5 | 版本漂移 |
| `.gitattributes` | 强制 `gradlew` 用 LF | Windows 提交后 mac 构建失败 |
| `.gitignore` | 挡住密钥/产物 | **下一轮很可能误提交 .jks** |

> `gradle-wrapper.jar` 是二进制，但**必须上传**。它是官方 Gradle 的一部分，
> 不是第三方依赖，也是「clone 即构建」的关键。

### 1.2 应用源码 `app/`（113 个）—— 主体

| 分区 | 数量 | 内容 |
|---|---|---|
| `app/src/main/java/` | 56 | 全部业务代码（MainActivity、data/、net/、ui/、reminder/、security/、update/） |
| `app/src/main/res/` | 30 | 图标（webp/xml）、尺寸值、字符串、`network_security_config.xml` |
| `app/src/main/assets/` | 4 | 隐私政策、用户协议、**发布清单 + 签名** |
| `app/src/main/AndroidManifest.xml` | 1 | 权限、Activity、FileProvider |
| `app/src/debug/` | 2 | `DebugTrigger.java`（**仅 debug 包**，release 会被 R8 删掉） |
| `app/src/test/java/` | 18 | 单测（ModelsTest、GradeSummaryPolicyTest 等） |
| `app/build.gradle` / `proguard-rules.pro` | 2 | 模块配置与混淆规则 |

> 56 + 30 + 4 + 1 + 2 + 18 + 2 = **113**，与 `git ls-files 'app/*'` 一致。

两个需要留意的：

- **`assets/release-manifest.txt` + `.sig`** —— 反篡改的核心。清单记 dex 指纹，
  `.sig` 是用**独立于 APK 签名**的密钥签的。上传它们不会泄露私钥（私钥在 `.tools/`，没提交）。
- **`security/SecureStrings.java`** —— 47 条协议常量是 XOR+Base64 密文。
  源码里只有密文和算法，**没有明文主机名**，可以公开。

### 1.3 文档 `docs/`（19 个，1.58 MB）—— 这个项目最大的特色

| 文件 | 建议 | 理由 |
|---|---|---|
| `README.md`（根目录） | 必传 | 项目门面 |
| `API.md` | 传 | 协议说明，对本校同学最有价值 |
| `DESIGN.md` | 传 | 设计取舍 |
| `ACCEPTANCE.md` | 传 | 验收标准 |
| `SIGNING.md` | 传 | 签名流程与证书指纹（不含私钥） |
| `IN-APP-UPDATE.md` | 传 | 应用内更新配置说明 |
| `GITHUB-UPLOAD.md` | 传 | 上传步骤 + FAQ |
| `THIRD_PARTY_NOTICES.md` | 传 | 第三方声明（许可证合规） |
| `REFERENCES.md` | 传 | 参考项目 |
| `API-CENSUS.md` | 传 | 138 条端点普查结果 |
| `UPLOAD-CHECKLIST.md` | 传 | 本清单 |
| `VALIDATION.md`（224 KB） | 传 | 逐轮实测记录，最完整也最"重" |
| `HANDOFF.md` | **不传** | 内部交接文档，见下方说明 |
| `RELEASE-ASSESSMENT-1.9.13.md` | 可删 | 一次性评估，已过期 |
| `screenshots/`（7 张） | 传 | **已脱敏**，见第四节 |

#### `VALIDATION.md` / `API.md` 里的学校信息

**保留的**：学校主机名 `mobile.ztu.edu.cn`、`jwxt.ztu.edu.cn`、`cas.ztu.edu.cn`。

理由：这些域名任何本校学生都能从学校官网或自己手机流量里看到，不构成「泄露」；
项目定位就是「昭通学院的校园助手」，隐藏校名反而让人无法判断适用性。

**已删除的**（2026-12-02）：两处**内网 IP**

| 位置 | 原内容 | 现内容 |
|---|---|---|
| `VALIDATION.md:172` / `API.md:147` | `jwxt.ztu.edu.cn`（内网地址） | `jwxt.ztu.edu.cn` |
| `VALIDATION.md:166` / `API.md:141` | 校内 `内网地址` | 校内网段 |

内网 IP 属于「不必要公开的拓扑信息」——公网域名是服务入口，内网地址是内部结构，
两者价值不同。删掉不影响任何文档的可读性。

> 源码里也没有 IP 字面量（已扫 `app/*`），主机名全部走 `SecureStrings` 密文。

#### `HANDOFF.md` 为什么不传

它是**写给下一个 agent 的交接笔记**：里面写着「下一个 agent 不得代替用户执行任何 GitHub 操作」、
「踩坑清单」、TODO 清单、以及大量「本轮实测」的过程叙述。这些是开发内部记录，
公开仓库里出现会显得奇怪，也不构成对使用者的价值。

处理方式（2026-12-02 已执行）：

```bash
git rm --cached docs/HANDOFF.md     # 只从版本库移除，本地文件保留
echo "docs/HANDOFF.md" >> .gitignore
```

**本地文件仍在 `docs/HANDOFF.md`（36 KB）**，你自己接手下一轮开发时照样能看。
同时把代码与其它文档里对它的引用改掉了，避免公开仓库出现指向不存在文件的说明：

| 位置 | 改成 |
|---|---|
| `IntegrityGuard.java` 注释 | 指向 `docs/SIGNING.md`（那里确实记着同一枚证书指纹） |
| `VALIDATION.md` 4 处 | 「交接要求」「交接笔记」「项目硬约束」「TODO D」，不再点名文件 |
| `GITHUB-UPLOAD.md` FAQ | 「早期文档」 |

### 1.4 本地工具 `tools/`（9 个，456 KB）—— 有争议，建议传

| 文件 | 说明 | 建议 |
|---|---|---|
| `selftest/run.ps1` | 112 项单测的运行脚本 | 传 |
| `selftest/cn/.../SelfTest.java` | 旧版自测入口 | 传 |
| `selftest/libs/junit-4.13.2.jar` | **375 KB**，JUnit | 可优化 |
| `selftest/libs/hamcrest-core-1.3.jar` | 45 KB，JUnit 依赖 | 可优化 |
| `security/gen-strings.py` | 生成 47 条密文常量 | 传（**改协议必用**） |
| `security/gen-manifest.py` | 生成并签名发布清单 | 传 |
| `security/gen-dex-hash.py` | 算 dex 指纹 | 传 |
| `security/rewrite-endpoints.py` | 批量替换端点 | 传 |
| `rollback/emulator-restore.ps1` | 模拟器复原 | 传 |

**关于那两个 jar（共 420 KB，占仓库 13%）**：它们是单测能跑起来的前提
（`run.ps1` 直接引用路径）。删了单测就跑不了，**建议保留**。
如果在意体积，可改成 Gradle 依赖 `testImplementation 'junit:junit:4.13.2'`，
但要改 `run.ps1` 的 classpath 逻辑，属于额外工作量，不急。

### 1.5 脚本（5 个）

| 文件 | 作用 |
|---|---|
| `build.ps1` | 只出 debug 包 |
| `install.ps1` | 编译 + 覆盖安装 |
| `release.ps1` | 完整发布（构建→签名清单→复核→出包）**顺序固化，别手改** |
| `LICENSE` | 许可证 |
| `README.md` | 项目门面 |

---

## 二、不要上传的（已在 `.gitignore` 里，共 7 类）

| 类别 | 具体 | 为什么 |
|---|---|---|
| **签名密钥** | `.tools/signing/*.jks`、`password.txt` | 密钥公开 = APK 可被任意重签 |
| **JDK/构建工具** | `.tools/`（含 jdk17） | 几百 MB，且机器相关 |
| **真实抓包** | `_dump_20261128_v2/` | **含真实姓名、学号、完整课表、通讯录** |
| **构建产物** | `build/`、`app/build/`、`*.apk`、`*.aab` | 每次构建都变，体积大 |
| **交付物** | `artifacts/` | APK 走 Release，不进仓库 |
| **本机配置** | `local.properties` | 含 SDK 路径与 `updateOwner` |
| **临时/缓存** | `.tmp/`、`.gradle/`、`*.log`、`docs/screenshots-archive/` | 无价值 |
| **内部交接文档** | `docs/HANDOFF.md` | 写给下一个 agent 的开发记录，公开无价值（本地保留） |

**关键一条**：`_dump_20261128_v2/` 里是真实登录后的原始报文 —— 姓名、学号、
21 门课表、49 人通讯录全在里面。它**没有**进过 git 历史（已核查），但别手动加进去。

---

## 三、要单独挂 Release 的（不进仓库）

| 文件 | 大小 | 放哪 |
|---|---|---|
| `artifacts/ZTCampus-1.9.16.apk` | 854,291 B | **Release 附件** |
| `artifacts/ZTCampus-1.9.16-debug.apk` | 1,081,853 B | 不用传（自用） |

APK 不进仓库的理由：二进制每次构建都变，git 无法有效压缩，几次发版就把仓库撑到几十 MB。
GitHub Release 就是为这个场景设计的，单文件上限 2 GB。

---

## 四、截图（7 张，已脱敏）

| 文件 | 内容 | 状态 |
|---|---|---|
| `21-v175-logged-out-home.png` | 未登录首页 | 干净（显示「同学」） |
| `22-v175-logged-out-profile.png` | 未登录我的 | 干净（显示「我」） |
| `v191-home.png` | 登录后首页 | 姓名已模糊 |
| `v191-profile.png` | 登录后我的 | 姓名/班级/专业已模糊 |
| `v191-grades.png` | 成绩页 | 概览与成绩列表已模糊 |
| `v191-schedule.png` | 课表 | 无个人信息 |
| `v191-exam.png` | 考试 | 无个人信息 |

> 2026-12-01 复查发现前 3 张原本带真实姓名与成绩，已做区域高斯模糊。
> **更彻底的做法是用测试账号重截一套**，观感比模糊块自然。需要就说。

---

## 五、上传前最后 5 项自查

```bash
cd /d D:\学习项目\zt-campus

# 1. 工作区必须干净（有未提交改动就先 commit）
git status --short

# 2. 确认没有密钥混进来（应该无输出）
git ls-files | findstr /I ".jks .keystore password local.properties"

# 3. 确认没有抓包目录（应该无输出）
git ls-files | findstr /I "_dump_"

# 4. 确认提交数与体积
git rev-list --count main          # 期望 10
git count-objects -vH              # size-pack 期望 ~3.2 MiB
git ls-files | findstr /I "HANDOFF"   # 应无输出（已排除）

# 5. 确认 remote 还没配（配了就是重复操作）
git remote -v
```

然后按 `docs/GITHUB-UPLOAD.md` 走：建仓库 → `git remote add` → `git push -u origin main` → 发 Release。

---

## 六、一张图看懂

```text
你的项目目录 D:\学习项目\zt-campus
│
├─ [上传] 155 个，3.3 MB
│   ├─ app/            源码 + 资源 + 单测           113 个
│   ├─ docs/           协议/设计/验收/实测 + 截图     19 个
│   ├─ tools/          单测运行器 + 清单生成脚本       9 个
│   ├─ gradle/         wrapper（含 jar）             2 个
│   └─ 根目录           gradlew / *.gradle / *.ps1 / README / LICENSE / .git*  12 个
│
├─ [Release 附件] 不进仓库
│   └─ artifacts/ZTCampus-1.9.16.apk               854 KB
│
└─ [不上传] .gitignore 已挡
    ├─ .tools/        签名密钥 + JDK               <- 最要紧
    ├─ _dump_*/       真实抓包（姓名/学号/通讯录）
    ├─ artifacts/     APK 与历史版本
    ├─ build/         构建中间产物
    ├─ .tmp/ .gradle/ 缓存
    ├─ docs/HANDOFF.md  内部交接笔记（本地保留）
    └─ local.properties
```