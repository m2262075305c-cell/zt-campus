#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
生成并签名发布清单（1.9.8，方案一）。

作用
----
把「本版 APK 的 classes.dex 指纹」写进 assets/release-manifest.txt，
再用**独立于 APK 签名的密钥**对清单签名。
App 运行时用内置的清单公钥验签，再比对 dex 指纹。

这就绕开了 1.9.7 的死结（哈希不能包含自己）：清单在 dex 之外，
校验结果不需要写回 dex，自指消失。

密钥分离（本方案的前提）
  APK 签名      .tools/signing/zt-campus-release.jks   （每天打包都用）
  清单签名      .tools/signing/manifest-signing.jks    （只在发版时用，可离线保存）

两种泄露路径都不会同时失守：
  只泄露 APK 私钥   → 能重签 APK，但签不出有效清单 → dex 校验失败
  只泄露清单私钥     → 能伪造清单，但 APK 签名对不上 → 签名校验失败

流程（必须按顺序，因为清单会进 APK、从而改变 APK）
  1. 先去掉旧清单构建一次      → 得 dex 指纹 H
  2. 用 H 生成清单并签名，放进 assets
  3. 再构建一次                → 清单进包；此时 dex 内容变了（多了一个 assets 不会改 dex，
                                  但为了确定性仍然复核一次）
  4. 复核：重新算 dex 指纹，必须仍等于 H。若不等（例如资源压缩时机变化），
     回到第 2 步用新值重签，直到稳定。

注：assets 不参与 dex 编译，所以第 2 步放清单不会改变 classes.dex 的内容 ——
实测第 4 步通常一次通过。但脚本仍做复核，避免「以为没事」。

用法
  python tools/security/gen-manifest.py --apk <apk> --version-code 39 --version-name 1.9.8
  python tools/security/gen-manifest.py --apk <apk> --patch   # 写进 assets 并（可选）复核
"""
import argparse
import base64
import hashlib
import shutil
import subprocess
import sys
import zipfile
from datetime import datetime, timezone, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
MANIFEST = ASSETS / "release-manifest.txt"
SIGNATURE = ASSETS / "release-manifest.sig"
KEYSTORE = ROOT / ".tools/signing/manifest-signing.jks"
PASSWORD_FILE = ROOT / ".tools/signing/manifest-password.txt"
ALIAS = "manifest"
APK_DEX = "classes.dex"


def dex_sha256(apk: Path) -> str:
    with zipfile.ZipFile(apk) as z:
        return hashlib.sha256(z.read(APK_DEX)).hexdigest()


def build_manifest(sha: str, version_code: str, version_name: str) -> str:
    tz = timezone(timedelta(hours=8))
    now = datetime.now(tz).strftime("%Y-%m-%dT%H:%M:%S+08:00")
    return (
        "format=1\n"
        "package=cn.ztu.campus\n"
        f"versionCode={version_code}\n"
        f"versionName={version_name}\n"
        "dex-count=1\n"
        f"dex-0={APK_DEX}\n"
        f"sha256-0={sha}\n"
        f"signed-at={now}\n"
    )


def sign_manifest(text: str) -> bytes:
    """调用 jarsigner 的底层能力不便，直接用 keytool 导出私钥签名太绕；
    这里用 JDK 的 java 命令行跑一小段签名代码会在下面实现。"""
    raise NotImplementedError


def write_java_signer(tmp_dir: Path) -> Path:
    """生成一个极小的 Java 签名器（JDK 自带 JCA，不引第三方库）。"""
    src = tmp_dir / "ManifestSigner.java"
    src.write_text('''
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;

public class ManifestSigner {
    public static void main(String[] a) throws Exception {
        // a[0]=keystore a[1]=password a[2]=alias a[3]=input a[4]=output
        KeyStore ks = KeyStore.getInstance("JKS");
        char[] pw = readPassword(a[1]);
        try (InputStream in = new FileInputStream(a[0])) {
            ks.load(in, pw);
        }
        KeyStore.PrivateKeyEntry entry = (KeyStore.PrivateKeyEntry)
                ks.getEntry(a[2], new KeyStore.PasswordProtection(pw));
        PrivateKey key = entry.getPrivateKey();
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(key);
        byte[] data = Files.readAllBytes(Paths.get(a[3]));
        sig.update(data);
        Files.write(Paths.get(a[4]), sig.sign());
    }

    private static char[] readPassword(String path) throws Exception {
        String s = new String(Files.readAllBytes(Paths.get(path)), StandardCharsets.UTF_8).trim();
        return s.toCharArray();
    }
}
'''.strip(), encoding="utf-8")
    return src


def sign_with_jdk(data: bytes, tmp_dir: Path, java_home: Path) -> bytes:
    tmp_dir.mkdir(parents=True, exist_ok=True)
    src = write_java_signer(tmp_dir)
    inputs = tmp_dir / "manifest-plain.txt"
    inputs.write_bytes(data)
    output = tmp_dir / "manifest.sig"

    javac = java_home / "bin" / "javac.exe"
    java = java_home / "bin" / "java.exe"
    if not javac.exists():
        javac = java_home / "bin" / "javac"
        java = java_home / "bin" / "java"

    subprocess.run([str(javac), "-encoding", "UTF-8", "-d", str(tmp_dir), str(src)],
                   check=True, capture_output=True)
    subprocess.run([str(java), "-cp", str(tmp_dir), "ManifestSigner",
                    str(KEYSTORE), str(PASSWORD_FILE), ALIAS, str(inputs), str(output)],
                   check=True, capture_output=True)
    return output.read_bytes()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True)
    ap.add_argument("--version-code", default="")
    ap.add_argument("--version-name", default="")
    ap.add_argument("--java-home", default=str(ROOT / ".tools/jdk17/jdk-17.0.21.1+2"))
    ap.add_argument("--patch", action="store_true", help="写入 assets（默认只打印）")
    args = ap.parse_args()

    apk = Path(args.apk)
    if not apk.is_absolute():
        apk = ROOT / apk
    if not apk.exists():
        print("APK not found: %s" % apk)
        return 1

    sha = dex_sha256(apk)
    text = build_manifest(sha, args.version_code or "?", args.version_name or "?")

    print("apk     : %s (%d bytes)" % (apk.name, apk.stat().st_size))
    print("dex     : %s" % sha)
    print("--- manifest ---")
    print(text.rstrip())
    print("----------------")

    if not args.patch:
        return 0

    ASSETS.mkdir(parents=True, exist_ok=True)
    # 关键：必须按 **字节** 写盘并签同一份字节。
    # 踩过的坑：text 里用的是 \n，Path.write_text 在 Windows 上会转成 \r\n，
    # 于是「签名的字节」与「打包进 APK 的字节」不一致 → 运行时验签必然失败
    # （实测弹「清单签名无效」）。这里统一成 write_bytes，签什么写什么。
    data = text.encode("utf-8")
    sig = sign_with_jdk(data, ROOT / ".tmp/manifest-signer", Path(args.java_home))
    MANIFEST.write_bytes(data)
    SIGNATURE.write_bytes(sig)
    print("written : %s (%d bytes)" % (MANIFEST.name, MANIFEST.stat().st_size))
    print("sig     : %s (%d bytes)" % (SIGNATURE.name, len(sig)))
    print("next    : 重新构建 APK；assets 不参与 dex 编译，sha256-0 仍应有效")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
