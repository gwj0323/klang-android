package io.github.gwj0323.klang.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 生成基线配置文件：冷启动 → 首页滑动 → 依次切到曲库、我的、搜索。
 * 走过的代码路径会写进 app/src/release/generated/baselineProfiles，随 APK 一起安装时预编译。
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = "io.github.gwj0323.klang", includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        device.wait(Until.hasObject(By.text("首页")), 10_000)
        scrollMain(device)
        tap(device, "曲库")
        scrollMain(device)
        tap(device, "我的")
        scrollMain(device)
        runCatching { device.findObject(By.desc("搜索"))?.click() }
        device.waitForIdle()
        tap(device, "首页")
    }

    private fun tap(device: UiDevice, text: String) {
        runCatching { device.findObject(By.text(text))?.click() }
        device.waitForIdle()
        Thread.sleep(600)
    }

    /** 列表会随数据加载重组，每次滑动前重新查找，失效就跳过。 */
    private fun scrollMain(device: UiDevice) {
        for (dir in listOf(Direction.DOWN, Direction.UP)) {
            runCatching {
                val list = device.findObject(By.scrollable(true)) ?: return
                list.setGestureMargin(device.displayWidth / 5)
                list.fling(dir)
            }
            device.waitForIdle()
        }
    }
}
