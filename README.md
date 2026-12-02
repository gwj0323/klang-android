# Klang for Android

Klang 的安卓原生版本：Kotlin + Jetpack Compose + Media3。与 Windows 版（`Klang.WinUI`）各自独立实现，业务逻辑从 C# 翻译而来，功能逐步对齐。

界面与交互参考了 [rinchao0721/Melodia](https://github.com/rinchao0721/Melodia)（MIT）。

## 已实现

### 云端音乐
- 网易云音乐：扫码 / Cookie 登录；每日推荐、私人 FM（含“不喜欢”）、我的歌单、我喜欢的音乐；红心；热门评论；搜索
- QQ 音乐：微信 / QQ 扫码登录（凭证自动刷新）；雷达推荐、我的歌单；搜索
- 音质可选（网易云：标准 / 极高 / 无损 / Hi-Res / 超清母带；QQ：标准 / 320k / 无损），取不到时自动降级
- 边下边播，播过的歌留在本地缓存（上限可调，按最近使用淘汰）
- 登录凭据用 Android Keystore 加密保存；音频与封面只从对应平台的域名下载

### 播放
- Media3 后台播放：通知栏、锁屏、蓝牙按键、音频焦点、拔耳机暂停
- 播放队列（下一首播放、加入队列、移出、清空）、随机 / 循环、变速不变调、睡眠定时

### 沉浸式播放页与歌词
- 随封面主色变化的流动背景
- 逐字歌词（网易云 yrc / 增强 LRC），翻译与罗马音副行
- 歌词时间校准（整体提前 / 延后，长按正在演唱的那一句自动对齐，按歌曲保存）
- 歌词来源：网易云 / QQ 曲目用平台歌词；本地歌曲先在网易云按歌名歌手时长匹配，再退到 LRCLIB

### 本地曲库
- MediaStore 读取本机音乐，按拼音排序、搜索

## 构建

需要 JDK 17+ 和 Android SDK（装 Android Studio 最省事，它自带 JDK）。工具链：AGP 9.5、Kotlin 2.4、Gradle 9.9、compileSdk 37。

```powershell
cd android
.\gradlew assembleDebug
```

APK 输出在 `app/build/outputs/apk/debug/`。CI（`.github/workflows/build-android.yml`）会在改动 `android/` 的 PR 上构建 debug APK。

## 规划

3. 曲库管理：按歌手 / 专辑 / 文件夹分组、排序筛选、本地歌单、播放队列与进度记忆、本地 .lrc
4. 音效：5 段均衡器、AutoEq 耳机补偿、回放增益、交叉淡入淡出
5. 分析：伪无损检测、BPM / 调性、听歌统计
6. AI 功能（视手机性能）
