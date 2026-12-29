# Klang for Android

安卓音乐播放器。能放手机里的歌，也能登录网易云音乐、QQ 音乐和哔哩哔哩，把几个平台的歌放在一起听。

Windows 版在 [gwj0323/klang](https://github.com/gwj0323/klang)，两边各自独立实现。

目前还在 1.0 之前，功能和界面仍会变动。

## 下载

到 [Releases](https://github.com/gwj0323/klang-android/releases) 下载最新的 APK。需要 Android 10 或更高版本。

- 标为 Latest 的是正式版，标为 Pre-release 的是测试版。
- 应用每天最多检查一次更新，有新的正式版时会提示（可在设置 → 关于里关闭）。下载后覆盖安装即可。
- 现在用的是测试签名。以后换成正式签名时需要先卸载再安装，本地歌单和收听记录会丢失。

## 功能

**在线音乐**

- 网易云音乐：每日推荐、私人 FM、歌单、红心、热门评论
- QQ 音乐：雷达推荐、歌单，微信或 QQ 扫码登录
- 哔哩哔哩：音乐区热门、收藏夹、稍后再看，只播放音频
- 各平台的搜索、歌手页和专辑页，音质可选，取不到时自动降一档
- 边听边缓存，也可以下载后离线播放
- 下载的歌带歌名、歌手和封面，保存在手机的 `Music/Klang`，其他播放器也能放

能听哪些歌、能选什么音质，取决于你在各平台的账号和会员。

**本地音乐**

- 按歌曲、歌手、专辑、文件夹浏览
- 本地歌单可以混放本地歌曲和各平台的歌
- 音质分析：看频谱，检查文件是不是有损转的“假无损”

**播放**

- 后台播放、通知栏和锁屏控制、桌面小部件、Android Auto
- 播放队列、变速、睡眠定时，重启后接着上次的进度
- 均衡器、耳机补偿（AutoEq）、空间音频、混响等音效，全部关闭时不改动音频数据
- USB 独占输出（Android 14 及以上，需要 DAC 支持）

**歌词**

- 逐行和逐字歌词，可显示翻译和罗马音
- 时间不准时可以整体调整，或长按正在唱的那句对齐
- 支持本地 .lrc 文件
- 逐字歌词目前只来自网易云，而且只有部分歌曲有

## 隐私

Klang 没有自己的服务器，不收集数据，没有统计和广告。登录凭据加密保存在手机上。

首页的排行榜和推荐来自网易云和 B站，所以不登录也会连接这两个平台。检查更新时会访问 GitHub。完整说明见[隐私声明](PRIVACY.md)。

## 从源码构建

需要 JDK 17 或更高版本，以及 Android SDK 37。装 Android Studio 最省事。

```powershell
.\gradlew assembleDebug
```

APK 在 `app/build/outputs/apk/debug/`。debug 版的包名带 `.debug` 后缀，可以和正式包同时安装。

运行单元测试：

```powershell
.\gradlew testDebugUnitTest
```

主要目录（`app/src/main/java/io/github/gwj0323/klang/`）：

| 目录 | 内容 |
| :--- | :--- |
| `ui` | 界面（Jetpack Compose） |
| `playback` | 播放服务（Media3） |
| `cloud` | 网易云、QQ 音乐、B站接口 |
| `lyrics` | 歌词获取和解析 |
| `dsp` | 音效 |
| `data` | 本地曲库、歌单、下载、收听记录 |
| `analysis` | 听歌统计、音质分析 |

## 反馈

问题和建议请提交 [Issue](https://github.com/gwj0323/klang-android/issues)，写明手机型号、系统版本和操作步骤。闪退可以附上设置 → 关于里导出的崩溃日志。请不要贴 Cookie 或登录令牌。

## 用到的项目

| 项目 | 许可证 | 用途 |
| :--- | :--- | :--- |
| [AndroidX Media3、Jetpack Compose](https://github.com/androidx) | Apache-2.0 | 播放、界面 |
| [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) | Apache-2.0 | 底栏的玻璃效果 |
| [TagLib](https://github.com/taglib/taglib)（[安卓封装](https://github.com/Kyant0/taglib)） | LGPL-2.1 / MPL-1.1，封装为 Apache-2.0 | 给下载的歌写标签 |
| [OkHttp](https://github.com/square/okhttp)、[Coil](https://github.com/coil-kt/coil)、[ZXing](https://github.com/zxing/zxing) | Apache-2.0 | 网络、图片、二维码 |
| PyNCM（greats3an / mos9527，原仓库已下架） | Apache-2.0 | 网易云请求加密方式 |
| [QQMusicApi](https://github.com/luren-dc/QQMusicApi) | GPL-3.0 | QQ 音乐请求格式 |
| [Melodia](https://github.com/rinchao0721/Melodia) | MIT | 界面和交互参考 |
| [LRCLIB](https://lrclib.net) | — | 歌词库 |

## 许可证和声明

代码以 [GPL-3.0](LICENSE) 发布。

这是第三方客户端，与网易云音乐、QQ 音乐、哔哩哔哩没有关系，也没有得到它们的授权。音乐、封面和歌词的版权归原权利人所有，请遵守各平台的用户协议，仅供个人学习和使用。平台接口随时可能变化，相关功能可能失效。
