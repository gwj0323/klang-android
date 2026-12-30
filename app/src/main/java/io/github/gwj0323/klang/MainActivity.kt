package io.github.gwj0323.klang

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.gwj0323.klang.ui.KlangApp
import io.github.gwj0323.klang.ui.theme.KlangTheme

@androidx.annotation.OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    private val cloud: CloudViewModel by viewModels()

    private val audioPermission =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasAudioPermission()) {
                vm.refreshLibrary()
            } else {
                // 拒绝后系统不再弹窗时，只能引导到设置里手动打开
                vm.onPermissionDenied(permanently = !shouldShowRequestPermissionRationale(audioPermission))
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            // 强调色跟随当前歌曲封面（设置里可关）
            val coverTheme by vm.settings.coverTheme.flow.collectAsStateWithLifecycle()
            val player by vm.player.collectAsStateWithLifecycle()
            val palette = io.github.gwj0323.klang.ui.rememberCoverPalette(player.song)
            val seed = palette.takeIf { coverTheme && player.song != null && it != io.github.gwj0323.klang.ui.CoverPalette.DEFAULT }?.accent
            val themeMode by vm.settings.themeMode.flow.collectAsStateWithLifecycle()
            val liquidGlass by vm.settings.liquidGlass.flow.collectAsStateWithLifecycle()
            // 不在这里读值：拖滑块时只让玻璃控件自己重画，不重组整个界面
            val glassClarity = vm.settings.glassClarity.flow.collectAsStateWithLifecycle()
            val systemDark =androidx.compose.foundation.isSystemInDarkTheme()
            val dark = when (themeMode) {
                "light" -> false
                "dark" -> true
                else -> systemDark
            }
            // 状态栏 / 导航栏图标颜色跟着应用的深浅色走，而不是系统的
            androidx.compose.runtime.LaunchedEffect(dark) {
                val style = if (dark) androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            KlangTheme(seed = seed, darkTheme = dark) {
                androidx.compose.runtime.CompositionLocalProvider(
                    io.github.gwj0323.klang.ui.LocalGlassEnabled provides liquidGlass,
                    io.github.gwj0323.klang.ui.LocalGlassClarity provides glassClarity,
                ) {
                    KlangApp(
                        vm = vm,
                        cloud = cloud,
                        onRequestPermission = ::askForPermissions,
                        onOpenSettings = ::openAppSettings,
                    )
                }
            }
        }
        if (savedInstanceState == null && !hasAudioPermission()) askForPermissions()
    }

    override fun onStart() {
        super.onStart()
        // 每次回到前台都重新查一次 MediaStore，新拷进来的歌能马上出现
        if (hasAudioPermission()) vm.refreshLibrary()
        vm.autoCheckUpdate()
        cloud.refreshHomeIfNewDay()
    }

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    private fun askForPermissions() {
        val perms = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
        )
    }
}
