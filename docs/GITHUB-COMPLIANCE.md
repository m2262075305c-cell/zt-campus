# GitHub 条款对照检查（ZTCampus）

本文对照 GitHub 的服务条款与可接受使用政策，记录本仓库的合规措施。

参考：
- GitHub Terms of Service: https://docs.github.com/en/site-policy/github-terms/github-terms-of-service
- Acceptable Use Policies: https://docs.github.com/en/site-policy/acceptable-use-policies/github-acceptable-use-policies
- About releases: https://docs.github.com/en/repositories/releasing-projects-on-github/about-releases

## 逐条对照

| 条款 | 要求 | 本仓库做法 |
|---|---|---|
| ToS B 账户 | 需为人类账户，账号信息真实，一人一账号 | 仓库由维护者本人账号操作，无自动化批量注册 |
| ToS D 用户内容 | 你对自己发布的内容负责，需有权发布 | 代码 MIT；图标为自制；未复制第三方源码 |
| ToS F 版权/DMCA | 不得发布侵权内容 | 第三方仅参考协议行为，见 docs/THIRD_PARTY_NOTICES.md；未打包第三方代码/资源 |
| AUP 2 用户安全 | 不得违法、欺诈、欺骗性内容 | 明确标注「非官方」，不冒充学校；不承诺替代官方系统 |
| AUP 3 知识产权/真实性/隐私 | 不侵权、不冒充、不泄露他人隐私 | 不使用学校校徽；不内置他人账号；不收集上传用户数据 |
| AUP 4 垃圾与虚假行为 | 禁止刷量、批量推广、钓鱼 | 仓库无推广、无刷星、无钓鱼页面 |
| AUP 5 站点访问与安全 | 禁止恶意软件、未授权访问、攻击基础设施 | 本仓库只包含 Android 客户端；不包含木马、后门、C2、DoS 工具；只访问用户本人已授权的学校账号接口 |
| AUP 6/9 使用限制 | 不得滥用服务、过度消耗 | Release 资产约 1.7MB；未把 GitHub 当 CDN/网盘 |
| AUP 8 隐私 | 收集个人信息需授权并保护 | 无服务端；数据仅本机；见 PRIVACY.md |
| Releases 文档 | Release 用于打包软件与二进制 | 每个版本一个 tag + APK + 校验值，见 docs/RELEASE-*.md |

## 发布前检查清单

1. 代码可构建、测试通过（当前 369 项）。
2. APK 来自本仓库 CI/本地 release.ps1，未二次打包。
3. Release 描述包含：版本要点、SHA-256、非官方声明、隐私/许可链接。
4. APK 只作为 Release Asset 上传，不塞进描述正文。
5. 不在仓库放置：他人个人信息、抓包得到的 Cookie/Token、学校内部文档、付费资源。
6. 不引导绕过平台授权；不宣传「代签」「刷课」「破解」。

## 已知边界

- 本工具会以用户本人账号调用学校与雨课堂接口，可能受学校/平台用户协议限制；
  项目已在 README 与 DISCLAIMER 中提示，使用者需自行确认合规。
- 不提供任何针对第三方系统的攻击、抓取他人数据或绕过认证的功能。
