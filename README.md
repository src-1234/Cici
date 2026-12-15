# Cici（Dola 风格 AI 聊天 App）

[![Release](https://img.shields.io/badge/Release-v1.0.1-blue)](https://github.com/src-1234/Cici/releases/tag/v1.0.1)

**下载安装**：[Cici-v1.0.1.apk](https://github.com/src-1234/Cici/releases/download/v1.0.1/Cici-v1.0.1.apk)（2.4 MB，已签名，minSdk 21）
MD5：`6eac7536bedf4aa01c7de45d28a08b12`

一个自用的 Android 小应用：**登录拦截页 → 聊天页 → AI 问答**，界面按参考图复刻（图1 登录卡、图2 聊天页、图4 二维码、图5 头像）。

> 本项目仅供个人学习与 UI 练习使用，与任何官方产品无关，也未使用其商标与代码。

## 界面

| 登录拦截页 | 聊天页 | 扫码登录 | 验证码 |
| --- | --- | --- | --- |
| ![login](docs/1_login.png) | ![chat](docs/2_chat.png) | ![qr](docs/7_qr.png) | ![code](docs/6_code.png) |

## 功能

- **启动即登录拦截页**：白卡 + 头像 + `Welcome back` + 邮箱/手机号输入 + `Continue` + Google / Apple / QR code。
- **右上角 ×**：点击直接进入聊天页（游客态），此时聊天页顶部保留「立即登录，解锁更多功能 →」蓝色横条。
- **聊天页复刻**：头部返回箭头 + 小头像 + `Dola` + `内容由 AI 生成`；大图头像；灰色开场白气泡；底部输入条（`发消息或按住说话...` + 麦克风 + 蓝色发送键）。**没有**任何第三方水印。
- **AI 问答**：输入文字点发送，走原生 HTTP 请求（Java 层），返回内容以灰色气泡追加；带「正在输入」动画。
- **立即登录 → 回到登录页**：点横条即跳回登录拦截页。
- **手机号 / 邮箱登录**：输入后 `Continue` → 发送 6 位验证码 → 输入任意 6 位数字自动校验通过 → 登录成功（横条消失）。
- **Google 登录**：Android 端无法完成 Google 账号授权，弹窗明确提示「无法登录」，并提供「尝试在浏览器打开」与「用手机号 / 邮箱登录」。
- **Apple 登录**：跳转系统浏览器打开 Apple ID 登录页，返回 App 后弹出「允许『Cici』使用你的 Apple ID 登录？」授权弹窗，允许即登录成功。
- **QR code 登录**：展示参考图4 的二维码（清晰化处理），点「我已完成扫码」即登录成功。

## AI 通道

内置免费文本通道（无需 Key，海外网络可达）：`https://text.pollinations.ai/`，限流约 **1 条 / 45 秒 / IP**，触发限流时 App 会提示并**自动等待后重试一次**；遇到上游 400/503 会自动重试 2 次。

> 实测：该免费通道上游较不稳定（较长或带全角标点的问题容易返回 400），只能当兜底体验；日常使用建议按下面的方式配置自己的 Key。

需要稳定 / 无限量时，可在 App 内配置自己的 OpenAI 兼容接口：

> 长按聊天页头部的「内容由 AI 生成」约 1 秒 → 连接设置 → 填 `endpoint` / `model` / `API Key` → 保存。

配置保存在本地 `localStorage`，不会上传。

## 构建

无需 Gradle，直接 `aapt2 + javac + d8 + zipalign + apksigner`：

```bash
./build.sh
# 产物：dist/Cici-v1.0.0.apk（已签名，keystore：cici-release.keystore，口令见脚本）
```

依赖：JDK 17、Android SDK Build-Tools（aapt2/d8/apksigner/zipalign）、android-34 `android.jar`。
脚本里的 `BT` / `JAVAC` / `PLATFORM` 三个变量可按本机路径覆盖。

## 安装

1. 下载 `Cici-v1.0.0.apk`；
2. 手机允许「安装未知来源应用」；
3. 安装后打开，先看到登录拦截页，点右上角 × 即可直接进入聊天页。

## 目录

```
app/
├── AndroidManifest.xml
├── assets/www/            # 前端（HTML/CSS/JS）
│   ├── index.html
│   ├── style.css
│   ├── app.js
│   └── img/               # 头像、二维码、图标素材
├── res/                   # 启动图标（各密度）
└── src/com/cici/app/MainActivity.java   # WebView 壳 + 原生桥（AI 请求、浏览器跳转）
build.sh                   # 打包签名脚本
dist/                      # 产物 APK
```
