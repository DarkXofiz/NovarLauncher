package com.tungsten.fcl.activity

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.forEach
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.mio.device.VulkanCapabilities
import com.mio.device.VulkanCheckManager
import com.mio.device.VulkanEnsureResult
import com.mio.device.normalizeMcVersion
import com.mio.device.supportFor
import com.mio.download.DownloadManager
import com.mio.manager.RendererManager
import com.mio.plugin.DriverPlugin
import com.mio.promo.QuarkPromo
import com.mio.ui.dialog.RendererSelectDialog
import com.mio.ui.dialog.VulkanCheckDialog
import com.mio.ui.popup.VersionSwitchPopup
import com.mio.util.DisplayUtil
import com.mio.util.ImageUtil
import com.tungsten.fcl.R
import com.tungsten.fcl.databinding.ActivityMainBinding
import com.tungsten.fcl.game.TexturesLoader
import com.tungsten.fcl.setting.Accounts
import com.tungsten.fcl.setting.ConfigHolder
import com.tungsten.fcl.setting.Controllers
import com.tungsten.fcl.setting.Profile
import com.tungsten.fcl.setting.Profiles
import com.tungsten.fcl.ui.UIManager
import com.tungsten.fcl.ui.download.common.DownloadSearchViewModel
import com.tungsten.fcl.ui.download.modpack.LocalModpackPage
import com.tungsten.fcl.ui.main.MainUI
import com.tungsten.fcl.ui.version.VersionListViewModel
import com.tungsten.fcl.ui.version.Versions
import com.tungsten.fcl.upgrade.UpdateChecker
import com.tungsten.fcl.util.LegalAgreement
import com.tungsten.fclauncher.utils.FCLPath
import com.tungsten.fclcore.auth.Account
import com.tungsten.fclcore.auth.yggdrasil.TextureModel
import com.tungsten.fclcore.fakefx.beans.property.ObjectProperty
import com.tungsten.fclcore.fakefx.beans.property.SimpleObjectProperty
import com.tungsten.fclcore.mod.RemoteMod
import com.tungsten.fclcore.mod.RemoteMod.IMod
import com.tungsten.fclcore.mod.RemoteModRepository
import com.tungsten.fclcore.util.Logging.LOG
import com.tungsten.fclcore.util.fakefx.BindingMapping
import com.tungsten.fcllibrary.component.FCLActivity
import com.tungsten.fcllibrary.component.dialog.FCLAlertDialog
import com.tungsten.fcllibrary.component.theme.ThemeEngine
import com.tungsten.fcllibrary.component.ui.FCLPage
import com.tungsten.fcllibrary.util.ConvertUtils
import com.tungsten.fcllibrary.util.shareLogFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.logging.Level
import java.util.stream.Stream
import kotlin.system.exitProcess
import android.view.ContextThemeWrapper
import android.widget.PopupMenu
import com.mio.ui.view.NavItem
import com.mio.util.openLink
import com.tungsten.fcl.ui.download.DownloadUI
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

class MainActivity : FCLActivity() {
    companion object {
        private lateinit var instance: WeakReference<MainActivity>

        private const val DISCORD_URL = "https://discord.gg/ffhvuXTwyV"

        @JvmStatic
        fun getInstance(): MainActivity {
            return instance.get()!!
        }
    }

    lateinit var binding: ActivityMainBinding
    private var _uiManager: UIManager? = null
    lateinit var uiManager: UIManager
    private lateinit var currentAccount: ObjectProperty<Account?>
    var isVersionLoading = false
    private var modpackHandled = false
    lateinit var permissionResultLauncher: ActivityResultLauncher<String>
    private lateinit var sharedPreferences: SharedPreferences
    /** İndirme ekranında hangi yan menü öğesi vurgulanacak (Modlar / Kaynak Paketleri) */
    private var packsSection = false

    /** Ayarlar ekranı "Hakkında" üzerinden mi açıldı */
    private var aboutSection = false

    private var currentPosition = 0
    private var statusResetJob: Job? = null

    var mediaPlayer: MediaPlayer? = null
    private var videoPosition = 0

    private var downloadPanelOpen = false

    private var hasTasks = false

    /** 通知点击进入后待执行的"定位到下载页"请求（uiManager 初始化前先排队） */
    private var pendingOpenDownload = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        modpackHandled = savedInstanceState?.getBoolean("modpack_handled") ?: false
        instance = WeakReference(this)
        binding = ActivityMainBinding.inflate(layoutInflater)
        sharedPreferences = getSharedPreferences("launcher", MODE_PRIVATE)
        setContentView(binding.root)
        // 协议版本更新后，进程被回收再由系统直接恢复主界面时不会经过启动页：回到启动页重新确认
        if (!LegalAgreement.isAccepted(this)) {
            startActivity(Intent(this, SplashActivity::class.java))
            finish()
            return
        }
        loadBackground()
        ThemeEngine.getInstance().addRefreshListener(themeRefreshListener)

        RemoteMod.registerEmptyRemoteMod(
            RemoteMod(
                "",
                "",
                getString(R.string.mods_broken_dependency_title),
                getString(R.string.mods_broken_dependency_desc),
                ArrayList(),
                "",
                "",
                object : IMod {
                    @Throws(IOException::class)
                    override fun loadDependencies(modRepository: RemoteModRepository): List<RemoteMod> {
                        throw IOException()
                    }

                    @Throws(IOException::class)
                    override fun loadVersions(modRepository: RemoteModRepository): Stream<RemoteMod.Version> {
                        throw IOException()
                    }

                    override fun loadScreenshots(modRepository: RemoteModRepository): MutableList<RemoteMod.Screenshot> {
                        throw IOException()
                    }
                },
                114514,
                ""
            )
        )

        if (!ConfigHolder.isInit()) {
            try {
                ConfigHolder.init()
                //当强制关闭进程时，不会经过SplashActivity，此时需要重新初始化
                RendererManager.init(this@MainActivity)
            } catch (e: IOException) {
                LOG.log(Level.WARNING, e.message)
            }
        }

        binding.apply {
            uiLayout.post {
                account.setOnClickListener { openAccounts() }
                brand.setOnClickListener { home.isSelected = true }

                uiManager = UIManager(this@MainActivity, uiLayout)
                _uiManager = uiManager
                uiManager.registerDefaultBackEvent {
                    if (uiManager.currentUI === uiManager.mainUI) {
                        val i = Intent(Intent.ACTION_MAIN)
                        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        i.addCategory(Intent.CATEGORY_HOME)
                        startActivity(i)
                        exitProcess(0)
                    } else {
                        home.isSelected = true
                    }
                }
                uiManager.init()
                uiManager.pageSelectedListener = { position ->
                    currentPosition = position
                    navFor(position)?.let {
                        refreshMenuView(it)
                        it.isSelected = true
                    } ?: refreshMenuView(null)
                    updateNavHighlight()
                }
                listOf(home, manage, download, controller, multiplayer, setting).forEach {
                    it.onSelect = ::onNavSelected
                }
                home.setOnClickListener { home.isSelected = true }
                home.setOnLongClickListener {
                    shareLogFile(this@MainActivity, FCLPath.getLatestGameLog())
                    true
                }
                versions.setOnClickListener { openVersions() }
                download.setOnClickListener { openDownload(DownloadUI.PAGE_ID_DOWNLOAD_MOD) }
                packs.setOnClickListener { openDownload(DownloadUI.PAGE_ID_DOWNLOAD_RESOURCE_PACK) }
                setting.setOnClickListener { openSettings(0) }
                about.setOnClickListener { openSettings(3) }
                discord.setOnClickListener { openLink(this@MainActivity, DISCORD_URL) }
                github.setOnClickListener { openLink(this@MainActivity, MainUI.GITHUB_URL) }
                windowMinimize.setOnClickListener { moveTaskToBack(true) }
                windowMaximize.setOnClickListener {
                    val show = !leftMenu.isVisible
                    leftMenu.isVisible = show
                    brand.isVisible = show
                }
                windowClose.setOnClickListener { confirmExit() }
                home.isSelected = true
                updateNavHighlight()

                UpdateChecker.getInstance().checkAuto(this@MainActivity).start()
                if (!checkNotificationPermission() && getSharedPreferences(
                        "launcher",
                        MODE_PRIVATE
                    ).getBoolean("check_notification_permission", true)
                ) {
                    getSharedPreferences("launcher", MODE_PRIVATE).edit {
                        putBoolean("check_notification_permission", false)
                    }
                    FCLAlertDialog.Builder(this@MainActivity)
                        .setMessage(getString(R.string.notification_permission))
                        .setPositiveButton {
                            requestNotificationPermission()
                        }
                        .setNegativeButton {}
                        .create()
                        .show()
                }
                if (!modpackHandled) {
                    handleModpack(intent)
                }
                setupAccountDisplay()
                setupVersionDisplay()
            }
        }
        permissionResultLauncher =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            }
        // 下载管理：有任务时右侧菜单顶部显示波浪进度，点击切换为下载面板内容
        binding.downloadPanel.onCloseRequest = { closeDownloadPanel() }
        binding.downloadWaveProgress.setOnClickListener {
            if (downloadPanelOpen) closeDownloadPanel() else openDownloadPanel()
        }
        lifecycleScope.launch {
            var tasksEmpty = true
            DownloadManager.tasks.collect { tasks ->
                binding.downloadPanel.updateTasks(tasks)
                hasTasks = tasks.isNotEmpty()
                if (tasks.isEmpty()) {
                    if (downloadPanelOpen) closeDownloadPanel()
                    binding.downloadWaveProgress.visibility = View.GONE
                } else if (tasksEmpty) {
                    // 从无任务变为有任务：自动展开面板
                    openDownloadPanel()
                }
                tasksEmpty = tasks.isEmpty()
            }
        }
        // 聚合进度随任务进度变化实时推送，驱动波浪指示器
        lifecycleScope.launch {
            DownloadManager.progress.collect { progress ->
                binding.downloadWaveProgress.setProgress(progress)
            }
        }
        // 通知点击进入：定位到下载页并展开面板（此时 uiManager 可能尚未初始化，先排队）
        handleNotificationIntent(intent)
        applyPendingOpenDownload()
        setupLiveBackground()
    }

    /** 通知点击进入启动器时，切换到下载页并展开面板 */
    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(DownloadManager.EXTRA_OPEN_PANEL, false) == true) {
            pendingOpenDownload = true
            applyPendingOpenDownload()
        }
    }

    private fun applyPendingOpenDownload() {
        if (!pendingOpenDownload) return
        if (_uiManager == null) return
        uiManager.switchUI(uiManager.downloadUI)
        openDownloadPanel()
        pendingOpenDownload = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            _uiManager?.onBackPressed()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("modpack_handled", modpackHandled)
    }

    override fun onPause() {
        super.onPause()
        _uiManager?.onPause()
        if (shouldPlayVideo() && binding.videoView.isPlaying) {
            videoPosition = binding.videoView.currentPosition
            binding.videoView.pause()
        }
    }

    override fun onResume() {
        super.onResume()
        _uiManager?.onResume()
        if (shouldPlayVideo() && !binding.videoView.isPlaying) {
            binding.videoView.seekTo(videoPosition)
            binding.videoView.start()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // 亮暗切换时 FCLActivity.onConfigurationChanged 会调 refreshTheme，
        // 背景由 themeRefreshListener 统一刷新；强制亮/暗模式（AppCompat 不触发
        // onConfigurationChanged）由 LauncherSettingPage 切换时显式 refreshTheme
    }

    /** 按当前亮暗模式加载主界面背景（Theme.getBackground 按亮暗动态返回）。
     *  ThemeEngine 的刷新回调是全局 Handler 异步排队，Activity 销毁后仍未执行的
     *  回调会持有已销毁实例，这里需跳过 */
    private fun loadBackground() {
        if (isDestroyed || isFinishing) return
        ImageUtil.loadInto(
            binding.background,
            ThemeEngine.getInstance().getTheme().getBackground(this)
        )
    }

    /** 主题刷新时重新加载背景与按钮配色（onDestroy 注销，防止持有已销毁实例） */
    private val themeRefreshListener = Runnable {
        loadBackground()
    }

    override fun onDestroy() {
        super.onDestroy()
        ThemeEngine.getInstance().removeRefreshListener(themeRefreshListener)
        // 配置变化重建后 ViewModel 保留：下载页缓存在其中的列表 adapter 仍引用本实例及其页面视图，及时释放
        if (isChangingConfigurations) {
            ViewModelProvider(this).get(DownloadSearchViewModel::class.java).releaseAdapters()
        }
        if (shouldPlayVideo()) {
            mediaPlayer = null
            binding.videoView.stopPlayback()
        }
    }

    private fun navFor(position: Int): NavItem? = when (position) {
        0 -> binding.home
        1 -> binding.manage
        2 -> binding.download
        3 -> binding.controller
        4 -> binding.multiplayer
        5 -> binding.setting
        else -> null
    }

    private fun onNavSelected(view: NavItem) {
        refreshMenuView(view)
        binding.apply {
            when (view) {
                home -> uiManager.switchUI(uiManager.mainUI)

                manage -> {
                    val version = Profiles.getSelectedProfile().selectedVersion
                    if (version == null) {
                        refreshMenuView(null)
                        uiManager.switchUI(uiManager.versionUI)
                    } else {
                        uiManager.manageUI.setVersion(version, Profiles.getSelectedProfile())
                        uiManager.switchUI(uiManager.manageUI)
                    }
                }

                download -> {
                    packsSection = false
                    uiManager.switchUI(uiManager.downloadUI)
                }

                controller -> uiManager.switchUI(uiManager.controllerUI)

                multiplayer -> uiManager.switchUI(uiManager.multiplayerUI)

                setting -> {
                    aboutSection = false
                    uiManager.switchUI(uiManager.settingUI)
                }
            }
        }
        updateNavHighlight()
    }

    fun refreshMenuView(view: NavItem?) {
        binding.apply {
            listOf(home, manage, download, controller, multiplayer, setting).forEach {
                if (it !== view) it.isSelected = false
            }
        }
    }

    /** Yan menüde görünen vurguyu açık olan sayfaya göre ayarlar. */
    private fun updateNavHighlight() {
        binding.apply {
            val active = when (currentPosition) {
                0 -> home
                7 -> versions
                2 -> if (packsSection) packs else download
                5 -> if (aboutSection) about else setting
                else -> null
            }
            listOf(home, versions, download, packs, setting, about).forEach {
                it.isActivated = it === active
            }
            homeArt.isVisible = currentPosition == 0
        }
    }

    private fun openDownload(pageId: Int) {
        binding.download.isSelected = true
        uiManager.switchUI(uiManager.downloadUI)
        uiManager.downloadUI.showDownloadPage(pageId)
        packsSection = pageId == DownloadUI.PAGE_ID_DOWNLOAD_RESOURCE_PACK
        updateNavHighlight()
    }

    private fun openSettings(tab: Int) {
        binding.setting.isSelected = true
        uiManager.switchUI(uiManager.settingUI)
        uiManager.settingUI.tabLayout.selectTab(uiManager.settingUI.tabLayout.getTabAt(tab))
        aboutSection = tab == 3
        updateNavHighlight()
    }

    private fun openVersions() {
        refreshMenuView(null)
        uiManager.switchUI(uiManager.versionUI)
    }

    private fun openAccounts() {
        refreshMenuView(null)
        uiManager.switchUI(uiManager.accountUI)
    }

    /** Ana sayfadaki "Hızlı Erişim" kutuları. */
    fun openQuickMods() = openDownload(DownloadUI.PAGE_ID_DOWNLOAD_MOD)

    fun openQuickPacks() = openDownload(DownloadUI.PAGE_ID_DOWNLOAD_RESOURCE_PACK)

    fun openQuickSettings() = openSettings(0)

    fun openQuickFiles() {
        binding.manage.isSelected = true
    }

    /** Oyna butonunun yanındaki ok: yan menüde yeri olmayan işlevler burada. */
    fun showPlayMenu(anchor: View) {
        val popup = PopupMenu(
            ContextThemeWrapper(this, com.google.android.material.R.style.Theme_MaterialComponents),
            anchor
        )
        val selected = Profiles.getSelectedVersion() ?: getString(R.string.version_no_version)
        popup.menu.add(getString(R.string.nv_selected_version, selected)).isEnabled = false
        fun item(title: Int, action: () -> Unit) {
            popup.menu.add(title).setOnMenuItemClickListener {
                action()
                true
            }
        }
        item(R.string.nv_change_version) {
            VersionSwitchPopup(this).show(anchor, binding.rightMenu) { id -> launchVersion(id) }
        }
        item(R.string.nv_version_settings) { openVersionSettings() }
        item(R.string.nv_game_files) { openQuickFiles() }
        item(R.string.nv_renderer) { chooseRendererAndLaunch() }
        item(R.string.controller) { binding.controller.isSelected = true }
        item(R.string.terracotta) { binding.multiplayer.isSelected = true }
        item(R.string.nv_share_log) { shareLogFile(this, FCLPath.getLatestGameLog()) }
        item(R.string.nv_terminal) { startActivity(Intent(this, ShellActivity::class.java)) }
        popup.show()
    }

    private fun chooseRendererAndLaunch() {
        // Seçim dialog kapanmadan ayara yazıldığı için eski değer önceden saklanır
        val previousRenderer = Profiles.getSelectedProfile().versionSetting.renderer
        RendererSelectDialog(this, false) { picked ->
            val profile = Profiles.getSelectedProfile()
            val versionId = profile.selectedVersion
            val override = versionId?.let { profile.getEffectiveRendererOverride(it) }
            if (versionId != null && override != null && override != picked.id) {
                val builder = FCLAlertDialog.Builder(this)
                builder.setAlertLevel(FCLAlertDialog.AlertLevel.INFO)
                builder.setMessage(
                    getString(
                        R.string.message_warn_renderer_override_shadow,
                        versionId,
                        RendererManager.getRenderer(override).des
                    )
                )
                builder.setPositiveButton(getString(R.string.renderer_update_override)) {
                    profile.setRendererOverride(versionId, picked.id)
                    launchSelected()
                }
                builder.setNeutralButton(getString(R.string.renderer_clear_override)) {
                    profile.setRendererOverride(versionId, null)
                    launchSelected()
                }
                builder.setNegativeButton(getString(R.string.dialog_negative)) {
                    profile.versionSetting.renderer = previousRenderer
                }
                builder.create().show()
            } else {
                launchSelected()
            }
        }.show()
    }

    private fun openVersionSettings() {
        val profile = Profiles.getSelectedProfile()
        val version = profile.selectedVersion
        if (version == null || profile.versionSetting.isUsesGlobal) {
            openSettings(0)
        } else {
            binding.manage.isSelected = true
            uiManager.manageUI.tabLayout.selectTab(uiManager.manageUI.tabLayout.getTabAt(0))
        }
    }

    private fun confirmExit() {
        FCLAlertDialog.Builder(this)
            .setMessage(getString(R.string.nv_exit_confirm))
            .setPositiveButton {
                finishAffinity()
                exitProcess(0)
            }
            .setNegativeButton {}
            .create()
            .show()
    }

    /** Durum çubuğunda kısa süreli mesaj gösterir, sonra normal duruma döner. */
    private fun showStatus(message: String) {
        binding.statusText.text = message
        statusResetJob?.cancel()
        statusResetJob = lifecycleScope.launch {
            delay(3000)
            resetStatus()
        }
    }

    private fun resetStatus() {
        binding.statusText.setText(if (isVersionLoading) R.string.nv_loading else R.string.nv_ready)
    }

    private fun openDownloadPanel() {
        if (downloadPanelOpen) return
        downloadPanelOpen = true
        binding.downloadPanel.visibility = View.VISIBLE
        binding.downloadWaveProgress.visibility = View.GONE
        binding.rightMenu.apply {
            animate().cancel()
            visibility = View.VISIBLE
            alpha = 0f
            animate().alpha(1f).setDuration(200).start()
        }
    }

    private fun closeDownloadPanel() {
        if (!downloadPanelOpen) return
        downloadPanelOpen = false
        binding.rightMenu.apply {
            animate().cancel()
            animate().alpha(0f).setDuration(200).withEndAction {
                if (!downloadPanelOpen) visibility = View.GONE
            }.start()
        }
        binding.downloadWaveProgress.visibility =
            if (hasTasks) View.VISIBLE else View.GONE
    }

    fun launchSelected() = launchVersion(Profiles.getSelectedVersion())

    /**
     * 启动指定版本（null 表示当前选中版本，与启动按钮一致）；
     * 控制器未初始化时提示并晃动启动按钮
     */
    private fun launchVersion(versionId: String?) {
        val selectedProfile = Profiles.getSelectedProfile()
        // 版本仓库仍在后台加载：此时无法校验版本，提示后中止
        if (!selectedProfile.repository.isLoaded) {
            showStatus(getString(R.string.version_loading))
            return
        }
        if (!Controllers.isInitialized()) {
            showStatus(getString(R.string.message_loading_controllers))
            return
        }
        QuarkPromo.interceptLaunch(this) {
            DriverPlugin.selected = runCatching {
                DriverPlugin.driverList.find {
                    it.driver == selectedProfile.getVersionSetting(versionId).driver
                }
            }.getOrNull() ?: DriverPlugin.driverList[0]
            refreshScreenSize()
            DisplayUtil.refreshDisplayMetrics(this)
            checkVulkanThenLaunch(selectedProfile, versionId)
        }
    }

    /**
     * 启动前校验 26.2+（带 Vulkan 渲染后端）版本的设备支持情况：
     * OpenGL 后端不经过 Vulkan，直接启动；缓存判定支持则直接启动，
     * 无缓存时询问是否检测，不支持时按已缓存结论警告并提示可改用 OpenGL 后端
     */
    private fun checkVulkanThenLaunch(profile: Profile, versionId: String?) {
        lifecycleScope.launch {
            val launchId = versionId ?: Profiles.getSelectedVersion()
            val gameVersion = withContext(Dispatchers.IO) {
                launchId?.let {
                    runCatching { profile.repository.getGameVersion(it).orElse(null) }.getOrNull()
                }
            }
            if (gameVersion == null || !VulkanCheckManager.hasVulkanBackend(gameVersion)) {
                doLaunchVersion(profile, versionId)
                return@launch
            }
            val versionSetting = profile.getVersionSetting(launchId)
            if (versionSetting.isNotCheckVulkan) {
                doLaunchVersion(profile, versionId)
                return@launch
            }
            //显式选择 OpenGL 后端时不经过 Vulkan，无需检测
            if (versionSetting.graphicsBackend == "opengl") {
                doLaunchVersion(profile, versionId)
                return@launch
            }
            val useCustomDriver = !versionSetting.isVKDriverSystem
            val driver = if (useCustomDriver) {
                DriverPlugin.driverList.find { it.driver == versionSetting.driver }
                    ?: DriverPlugin.driverList[0]
            } else null
            when (VulkanCheckManager.ensureSupported(gameVersion, useCustomDriver, driver)) {
                VulkanEnsureResult.SUPPORTED -> doLaunchVersion(profile, versionId)
                VulkanEnsureResult.NEED_CHECK ->
                    promptVulkanCheck(gameVersion, useCustomDriver, driver, profile, versionId)

                VulkanEnsureResult.UNSUPPORTED ->
                    warnVulkanUnsupported(profile, versionId)
            }
        }
    }

    /** 缓存判定不支持时沿用已缓存结论警告，不再重复检测；可改用 OpenGL 后端启动 */
    private fun warnVulkanUnsupported(profile: Profile, versionId: String?) {
        val builder = FCLAlertDialog.Builder(this)
        builder.setAlertLevel(FCLAlertDialog.AlertLevel.ALERT)
        builder.setMessage(getString(R.string.vulkan_check_launch_warning_cached))
        builder.setPositiveButton(getString(R.string.vulkan_check_launch_continue)) {
            doLaunchVersion(profile, versionId)
        }
        builder.setNegativeButton { }
        builder.create().show()
    }

    /** 无有效检测结果时询问用户是否立即检测；取消则不检测直接启动 */
    private fun promptVulkanCheck(
        gameVersion: String,
        useCustomDriver: Boolean,
        driver: DriverPlugin.Driver?,
        profile: Profile,
        versionId: String?
    ) {
        val builder = FCLAlertDialog.Builder(this)
        builder.setAlertLevel(FCLAlertDialog.AlertLevel.INFO)
        builder.setMessage(getString(R.string.vulkan_check_launch_tip))
        builder.setPositiveButton(getString(R.string.dialog_positive)) {
            lifecycleScope.launch {
                runVulkanCheckAndDecide(gameVersion, useCustomDriver, driver, profile, versionId)
            }
        }
        builder.setNegativeButton { doLaunchVersion(profile, versionId) }
        builder.create().show()
    }

    /** 执行检测并弹出结果对话框，用户确认后按支持情况继续启动 */
    private suspend fun runVulkanCheckAndDecide(
        gameVersion: String,
        useCustomDriver: Boolean,
        driver: DriverPlugin.Driver?,
        profile: Profile,
        versionId: String?
    ) {
        val capabilities = withContext(Dispatchers.IO) {
            VulkanCheckManager.check(useCustomDriver, driver)
        }
        // 对话框展示实际生效的驱动：请求自定义驱动但加载失败回落系统加载器时显示系统驱动
        val usedCustomDriver = capabilities?.usedCustomDriver == true
        val driverName = if (usedCustomDriver) driver?.driver else null
        VulkanCheckDialog(this, capabilities, usedCustomDriver, driverName) {
            decideVulkanLaunch(gameVersion, capabilities, profile, versionId)
        }.show()
    }

    /** 检测后不满足依赖时警告缺失项，仍允许用户继续启动 */
    private fun decideVulkanLaunch(
        gameVersion: String,
        capabilities: VulkanCapabilities?,
        profile: Profile,
        versionId: String?
    ) {
        val support = capabilities?.supportFor(normalizeMcVersion(gameVersion))
        if (support?.isSupported == true) {
            doLaunchVersion(profile, versionId)
            return
        }
        val message = if (support == null) {
            //检测失败没有缺失项可展示，使用不含明细的说明
            getString(R.string.vulkan_check_launch_warning_cached)
        } else {
            getString(
                R.string.vulkan_check_launch_warning,
                support.missingRequired.joinToString("\n") { "· ${it.dependency.name}" }
            )
        }
        val builder = FCLAlertDialog.Builder(this)
        builder.setAlertLevel(FCLAlertDialog.AlertLevel.ALERT)
        builder.setMessage(message)
        builder.setPositiveButton(getString(R.string.vulkan_check_launch_continue)) {
            doLaunchVersion(profile, versionId)
        }
        builder.setNegativeButton { }
        builder.create().show()
    }

    private fun doLaunchVersion(profile: Profile, versionId: String?) {
        Versions.launch(this, profile, versionId)
    }

    private fun setupAccountDisplay() {
        binding.apply {
            currentAccount = object : SimpleObjectProperty<Account?>() {
                override fun invalidated() {
                    val account = get()
                    if (account == null) {
                        accountName.stringProperty().unbind()
                        avatar.imageProperty().unbind()
                        accountName.text = getString(R.string.account_state_no_account)
                        avatar.setBackgroundDrawable(
                            TexturesLoader.toAvatar(
                                TexturesLoader.getDefaultSkin(TextureModel.ALEX).image(),
                                ConvertUtils.dip2px(
                                    this@MainActivity, 52f
                                )
                            ).toDrawable(resources)
                        )
                    } else {
                        accountName.stringProperty()
                            .bind(BindingMapping.of(account) { obj: Account -> obj.character })
                        avatar.imageProperty().unbind()
                        avatar.imageProperty().bind(
                            TexturesLoader.avatarBinding(
                                account, ConvertUtils.dip2px(
                                    this@MainActivity, 52f
                                )
                            )
                        )
                    }
                }
            }
            (currentAccount as SimpleObjectProperty<Account?>).bind(Accounts.selectedAccountProperty())
        }
    }

    fun refreshAvatar(account: Account) {
        lifecycleScope.launch {
            if (currentAccount.get() === account) {
                binding.avatar.imageProperty().unbind()
                binding.avatar.imageProperty().bind(
                    TexturesLoader.avatarBinding(
                        currentAccount.get(), ConvertUtils.dip2px(
                            this@MainActivity, 52f
                        )
                    )
                )
            }
        }
    }

    private fun setupVersionDisplay() {
        // 选中版本变化或版本仓库刷新完成时刷新主界面版本显示（Repository 单例 StateFlow，随 Activity 生命周期取消）：
        // 启动阶段版本在后台加载，加载完成前保持进度态，完成后由 versionsRefreshed tick 重载
        lifecycleScope.launch {
            combine(Profiles.selectedVersion, Profiles.versionsRefreshed) { version, tick -> version to tick }
                .collect {
                    isVersionLoading = !Profiles.getSelectedProfile().repository.isLoaded
                    resetStatus()
                }
        }
        // 预创建版本列表 VM（selectedProfile/tick 驱动，自动加载并随版本刷新重算），
        // 主界面快速切换弹窗与版本列表页共享同一份状态
        ViewModelProvider(this).get(VersionListViewModel::class.java)
    }

    fun checkNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            true
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_DENIED
        }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            )
        ) {
            try {
                val intent = Intent()
                intent.action = Settings.ACTION_APP_NOTIFICATION_SETTINGS
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                intent.putExtra(Settings.EXTRA_CHANNEL_ID, applicationInfo.uid)
                startActivity(intent)
            } catch (_: Exception) {
                val intent = Intent()
                intent.action = Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                intent.data = Uri.fromParts("package", packageName, null)
                startActivity(intent)
            }
        } else {
            permissionResultLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    fun shouldPlayVideo(): Boolean {
        return File(FCLPath.LIVE_BACKGROUND_PATH).exists()
    }

    fun setupLiveBackground() {
        if (shouldPlayVideo()) {
            binding.videoView.visibility = View.VISIBLE
            binding.videoView.setVideoPath(FCLPath.LIVE_BACKGROUND_PATH)
            binding.videoView.setOnPreparedListener {
                mediaPlayer = it
                it.isLooping = true
                setLiveBackgroundVolume()
                binding.videoView.start()
            }
            binding.videoView.setOnCompletionListener {
                binding.videoView.seekTo(0)
                binding.videoView.start()
            }
            binding.videoView.setOnErrorListener { _, _, _ ->
                mediaPlayer = null
                return@setOnErrorListener true
            }
        } else {
            mediaPlayer = null
            binding.videoView.visibility = View.GONE
            binding.videoView.stopPlayback()
        }
    }

    fun setLiveBackgroundVolume() {
        mediaPlayer?.let {
            val volume = sharedPreferences.getInt("videoBackgroundVolume", 100) / 100f
            it.setVolume(volume, volume)
        }
    }

    private fun handleModpack(intent: Intent) {
        val path = intent.getStringExtra("modpack_cache_path") ?: return
        modpackHandled = true
        val file = File(path)
        if (!file.exists()) return
        Toast.makeText(
            this,
            getString(R.string.modpack_external_detected, file.name),
            Toast.LENGTH_SHORT
        ).show()
        binding.download.isSelected = true
        val downloadUI = uiManager.downloadUI
        val page = LocalModpackPage(
            this,
            FCLPage.PAGE_ID_TEMP,
            Profiles.getSelectedProfile(),
            null,
            file
        )
        downloadUI.showTempPage(page)
    }

    private fun refreshScreenSize() {
        DisplayUtil.screenWidth = binding.root.width
        DisplayUtil.screenHeight = binding.root.height
    }
}