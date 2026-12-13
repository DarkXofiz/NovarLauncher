package com.tungsten.fcl.activity

import android.content.Context
import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tungsten.fclauncher.utils.FCLPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** UIManager sayfaları ve switchUI geçişi. */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @Before
    fun setup() {
        FCLPath.loadPaths(ApplicationProvider.getApplicationContext<Context>())
    }

    /** 启动 MainActivity 并等待 uiManager 初始化，block 在测试线程执行 */
    private fun withMainActivity(block: (MainActivity) -> Unit) {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.use {
            block(waitForUiManager(scenario))
        }
    }

    /** 在主线程执行 UI 操作（runOnMainSync 内抛出的断言异常会传播到测试线程） */
    private fun onMain(action: () -> Unit) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action)
    }

    private fun waitForUiManager(scenario: ActivityScenario<MainActivity>): MainActivity {
        val deadline = SystemClock.uptimeMillis() + 15000
        var activity: MainActivity? = null
        while (SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { activity = it }
            val a = activity
            if (a != null) {
                var ready = false
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    // lateinit 属性外部无法用 ::isInitialized，访问失败即未初始化
                    ready = runCatching {
                        a.uiManager
                        true
                    }.getOrDefault(false)
                }
                if (ready) return a
            }
            Thread.sleep(100)
        }
        fail("MainActivity uiManager 未初始化")
        error("unreachable")
    }

    /** 等待主线程条件满足（条件放最后，支持尾随 lambda） */
    private fun waitForCondition(timeoutMs: Long = 8000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            var result = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                result = condition()
            }
            if (result) return
            Thread.sleep(100)
        }
        fail("等待条件超时")
    }

    @Test
    fun uiManagerHasAllEightUIs() {
        withMainActivity { activity ->
            onMain {
                val ui = activity.uiManager
                assertNotNull(ui.mainUI)
                assertNotNull(ui.manageUI)
                assertNotNull(ui.downloadUI)
                assertNotNull(ui.controllerUI)
                assertNotNull(ui.multiplayerUI)
                assertNotNull(ui.settingUI)
                assertNotNull(ui.accountUI)
                assertNotNull(ui.versionUI)
                // 初始页为主界面
                assertEquals(ui.mainUI, ui.currentUI)
                // İndirme paneli başlangıçta gizli
                assertEquals(View.GONE, activity.binding.rightMenu.visibility)
            }
        }
    }

    @Test
    fun switchUIChangesCurrentUI() {
        withMainActivity { activity ->
            val ui = activity.uiManager
            onMain {
                assertEquals(ui.mainUI, ui.currentUI)
                ui.switchUI(ui.settingUI)
            }
            waitForCondition { ui.currentUI === ui.settingUI }
            onMain { ui.switchUI(ui.mainUI) }
            waitForCondition { ui.currentUI === ui.mainUI }
        }
    }
}
