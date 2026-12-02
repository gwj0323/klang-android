# Klang for Android

Klang 的安卓原生版本：Kotlin + Jetpack Compose + Media3。与 Windows 版（`Klang.WinUI`）各自独立实现，功能逐步对齐。

## 当前进度（MVP）

- 通过 MediaStore 读取本机音乐（按拼音排序、搜索）
- Media3 后台播放：通知栏、锁屏、蓝牙按键、音频焦点、拔耳机暂停
- 随机 / 循环、拖动进度
- 同步歌词：LRCLIB 联网查找（可在菜单关闭），缓存在应用私有目录；支持译文行与增强 LRC

## 构建

需要 JDK 17+ 和 Android SDK（装 Android Studio 最省事，它自带 JDK）。工具链：AGP 9.5、Kotlin 2.4、Gradle 9.9、compileSdk 37。

- Android Studio：直接打开 `android/` 目录。
- 命令行：

  ```powershell
  cd android
  .\gradlew assembleDebug
  ```

  APK 输出在 `app/build/outputs/apk/debug/`。

CI（`.github/workflows/build-android.yml`）会在改动 `android/` 的 PR 上构建 debug APK。

## 规划

1. 网易云音乐 / QQ 音乐（从 `Klang.WinUI/Services/Netease`、`QQMusic` 翻译）
2. 本地 `.lrc`（通过 SAF 授权文件夹）、播放队列与进度持久化
3. 音效：Biquad EQ、AutoEq 以 Media3 `AudioProcessor` 实现
4. 沉浸式界面：AGSL 流体背景、逐字歌词
