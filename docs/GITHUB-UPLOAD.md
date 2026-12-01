# 上传到 GitHub 的完整步骤

> 仓库已在本地初始化，当前 **7 个提交、155 个文件、约 3.3 MB**（分支 `main`，**未配置 remote**）。
> 下面从「建远程仓库」开始，到「发布第一个 Release」。
>
> **2026-12-01 上传前复查补做的两件事**（都已入库，无需你再操作）：
> 1. 三张登录态截图曾带着真实姓名、班级、专业与真实成绩，已按区域高斯模糊脱敏；
> 2. 历史提交里 `JwxtClient.java` 的注释与 `VALIDATION.md` 曾出现真实姓名，
>    已用 `git filter-branch` 重写全部 7 个提交清除（提交哈希已变，见下方「七、常见问题」）。

---

## 〇、上传前已经处理好的事情

| 项 | 状态 |
|---|---|
| 真实姓名/学号/教师名 | 已从 22 个文件清理，替换为 `某同学` / `202500000001` / `某教师`；**2026-12-01 又清了一轮**（注释里的真名 + 3 张截图 + 历史重写） |
| 截图脱敏 | `docs/screenshots` 下 7 张：未登录态 2 张本就干净；`v191-profile` / `v191-home` / `v191-grades` 已模糊姓名与成绩；课表、考试页无个人信息 |
| 签名密钥 | `.tools/`、`*.jks`、`*password*.txt` 全部 gitignore，**未被提交** |
| 真实抓包 | `_dump_*/` 已排除（含 `remote_cache.xml`、真实课表） |
| 构建产物 | `build/`、`artifacts/`、`*.apk` 已排除 |
| 本机绝对路径 | `tools/rollback/` 里的 `D:\学习项目\...` 已改为相对路径 |
| 换行符 | 新增 `.gitattributes`，`gradlew` 强制 LF（否则 Linux/macOS 构建失败） |
| 历史截图 | 51 张移入 `docs/screenshots-archive/`（本地保留，不入库），仓库从 15MB 降到 3.4MB |
| README | 重写为面向 GitHub 的版本（简介/功能/技术栈/构建/安全/限制） |
| 签名配置 | `app/build.gradle` 改为「找不到密钥也不报错」，别人 fork 后能直接编译 |

---

## 一、在 GitHub 上创建仓库

1. 打开 https://github.com/new
2. **Repository name** 填 `zt-campus`（或你喜欢的名字）
3. **Description** 建议写：
   > 面向昭通学院的 Android 校园助手：课表、考试、成绩、通讯录，纯 Java 零依赖
4. 选 **Public**
5. **不要**勾选 Add a README / .gitignore / license —— 本地已经有了，勾了会冲突
6. 点 **Create repository**

创建后页面会显示一段命令，用下面第二节的替换它。

---

## 二、推送代码（二选一）

### 方式 A：HTTPS（新手推荐，需要 Personal Access Token）

```bash
cd /d D:\学习项目\zt-campus

# 关联远程仓库（把 你的用户名 换成实际值）
git remote add origin https://github.com/你的用户名/zt-campus.git

# 推送
git push -u origin main
```

**推送时会要求输入账号密码**。注意：GitHub 从 2021 年起**不再接受账号密码**，
密码位置要填 **Personal Access Token**：

1. 打开 https://github.com/settings/tokens
2. **Generate new token** → **Generate new token (classic)**
3. Note 随便写，Expiration 选 90 天
4. 勾选 **`repo`** 这一整项（下面几个子项会自动勾上）
5. 生成后**立刻复制**（离开页面就看不到了）
6. 回到命令行，用户名填 GitHub 用户名，密码位置**粘贴 token**

> 建议用 Windows 凭据管理器记住，下次不用再输：
> `git config --global credential.helper manager`

### 方式 B：SSH（一次配置，长期省事）

```bash
# 1. 生成密钥（一路回车即可）
ssh-keygen -t ed25519 -C "你的邮箱@example.com"

# 2. 复制公钥内容
type %USERPROFILE%\.ssh\id_ed25519.pub
```

3. 打开 https://github.com/settings/keys → **New SSH key** → 粘贴 → 保存

```bash
# 4. 验证
ssh -T git@github.com
# 看到 "Hi 用户名! You've successfully authenticated" 就对了

# 5. 用 SSH 地址推送
cd /d D:\学习项目\zt-campus
git remote add origin git@github.com:你的用户名/zt-campus.git
git push -u origin main
```

---

## 三、推送后检查（重要）

打开 `https://github.com/你的用户名/zt-campus`，确认：

- [ ] **没有** `.tools/` 目录
- [ ] **没有** 任何 `.jks` 文件
- [ ] **没有** `_dump_` 开头的目录
- [ ] README 正常显示（中文不乱码）
- [ ] 截图能正常加载
- [ ] 截图里**看不到**真实姓名、班级、成绩（缩小看一遍，模糊块要在）

如果发现漏传的敏感文件，**立刻**执行：

```bash
# 从仓库移除（保留本地文件）
git rm --cached 路径/文件
git commit -m "chore: 移除误提交的敏感文件"
git push
```

> ⚠️ 注意：**git 历史里仍然保留着**。彻底清除需要 `git filter-repo` 重写历史，
> 且如果已经被别人 fork，无法收回。所以**推之前检查比推之后补救重要得多**。

---

## 四、发布第一个 Release（让同学能直接下载 APK）

APK 没有进仓库（`artifacts/` 已忽略），但可以挂在 Release 上——这是标准做法。

1. 打开 `https://github.com/你的用户名/zt-campus/releases/new`
2. **Choose a tag** 输入 `v1.9.16` → 点 **Create new tag**
3. **Release title** 填 `昭院通 1.9.16`
4. **Describe this release** 可以写：

```markdown
首个公开版本。

### 功能
- 课表：按周次展示，支持自定义课程与 .ics 导出
- 考试：教务同步 + 本地提醒
- 成绩：学分加权 GPA
- 通讯录、热水、校园快讯

### 安装
下载 `ZTCampus-1.9.16.apk`，允许「未知来源」安装。

首次打开需登录（未登录无法浏览任何页面）。

> 注意：学校移动平台仅支持 HTTP，请勿在公共 WiFi 下登录。
```

5. 点 **Attach binaries** → 选择 `artifacts/ZTCampus-1.9.16.apk`（854,291 字节）
6. 点 **Publish release**

同学就能在 Release 页面直接下载安装了。

---

## 五、让项目看起来更专业（可选，10 分钟）

### 5.1 设置 Topics

仓库首页右上角 ⚙️ → Topics 填：

```text
android java campus timetable schedule-management no-dependencies
```

### 5.2 开启 Issues

Settings → General → Features → 勾选 **Issues**，让同学能反馈问题。

### 5.3 加个 LICENSE 徽章

README 顶部已经写了 License 段落，想更醒目可以加：

```markdown
![License](https://img.shields.io/badge/license-MIT-blue)
```

---

## 六、以后怎么更新（配合第六节的版本流程）

```bash
# 1. 改代码
# 2. 改 app/build.gradle 里的 versionCode 和 versionName
# 3. 跑发布脚本（自动构建+签名+生成清单+校验）
powershell -ExecutionPolicy Bypass -File .\release.ps1

# 4. 提交并推送
git add -A
git commit -m "feat: 1.9.14 增加 xxx"
git push

# 5. 建新 Release，上传新 APK
```

---

## 七、常见问题

**Q: 推送报 `remote origin already exists`**
```bash
git remote set-url origin 新的地址
```

**Q: 推送报 `failed to push some refs`**
远端有你本地没有的提交（通常是建仓库时勾了 README）。
```bash
git pull --rebase origin main
git push -u origin main
```

**Q: 中文显示乱码**
检查文件编码必须是 UTF-8。本项目所有文件已确认是 UTF-8。

**Q: 本地的提交哈希和 HANDOFF 文档里写的不一样**
2026-12-01 为了从**历史**里清掉真实姓名，跑过 `git filter-branch`，7 个提交全部被重写，
哈希因此改变（`8bd1187` → `9b5ba9b` 这种）。**内容是同一份代码**加一处注释脱敏，
不是分叉。当时还没配 remote，所以不涉及任何远程同步问题。
若要再次清理历史，注意 `filter-branch` 会留下 `refs/original/*` 备份引用，
必须 `git update-ref -d` + `git reflog expire --expire=now --all` + `git gc --prune=now`
才真正删掉旧对象（否则 `git push` 仍可能把旧 blob 带上去）。

**Q: 截图脱敏后还能看出是哪个页面吗**
能。只模糊了姓名/班级/成绩这类个人数据，页面结构、配色、组件全部保留，
README 里的效果图观感不受影响。重新截干净图会更好——用测试账号登录后截图即可。

**Q: 别人 clone 后编译不过**
本项目零第三方依赖，只需要 JDK 17 + Android SDK。
如果没有签名密钥，release 包会产出未签名版本，但**能编译**。
