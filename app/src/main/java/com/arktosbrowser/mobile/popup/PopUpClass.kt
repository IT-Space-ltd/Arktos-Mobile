// SPDX-License-Identifier: MPL-2.0
// Copyright 2020 CookieJarApps and Arktos contributors

package com.arktosbrowser.mobile.popup

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import com.arktosbrowser.mobile.translate.TranslateBridge
import java.util.Locale
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.constraintlayout.widget.ConstraintLayout
import com.arktosbrowser.mobile.AppTheme
import com.arktosbrowser.mobile.BuildConfig
import com.arktosbrowser.mobile.IncognitoActivity
import com.arktosbrowser.mobile.R
import com.arktosbrowser.mobile.adblock.allowlist.AllowListModel
import com.arktosbrowser.mobile.browser.MenuDividerClass
import com.arktosbrowser.mobile.browser.MenuItemClass
import com.arktosbrowser.mobile.browser.SiteOverrides
import com.arktosbrowser.mobile.browser.SiteSettings
import com.arktosbrowser.mobile.browser.TabsManager
import com.arktosbrowser.mobile.browser.activity.BrowserActivity
import com.arktosbrowser.mobile.controller.UIController
import com.arktosbrowser.mobile.database.Bookmark
import com.arktosbrowser.mobile.database.HistoryEntry
import com.arktosbrowser.mobile.download.DownloadsActivity
import com.arktosbrowser.mobile.download.DownloadSettings
import com.arktosbrowser.mobile.download.DownloadSettingsActivity
import com.arktosbrowser.mobile.di.injector
import com.arktosbrowser.mobile.dialog.BrowserDialog
import com.arktosbrowser.mobile.dialog.DialogItem
import com.arktosbrowser.mobile.engine.Engines
import com.arktosbrowser.mobile.engine.Page
import com.arktosbrowser.mobile.engine.PageAttributes
import com.arktosbrowser.mobile.extensions.color
import com.arktosbrowser.mobile.extensions.copyToClipboard
import com.arktosbrowser.mobile.rust.ArktosCore
import com.arktosbrowser.mobile.extensions.drawable
import com.arktosbrowser.mobile.extensions.snackbar
import com.arktosbrowser.mobile.history.HistoryActivity
import com.arktosbrowser.mobile.preference.UserPreferences
import com.arktosbrowser.mobile.reading.activity.ReadingActivity
import com.arktosbrowser.mobile.settings.activity.SettingsActivity
import com.arktosbrowser.mobile.utils.IntentUtils
import com.arktosbrowser.mobile.utils.Utils
import com.arktosbrowser.mobile.utils.isSpecialUrl
import com.arktosbrowser.mobile.view.UrlInitializer
import org.json.JSONArray
import org.json.JSONObject
import io.github.rosemoe.sora.widget.CodeEditor
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import javax.inject.Inject
import kotlin.math.roundToInt


class PopUpClass {
    private var list: ListView? = null
    private var uiController: UIController? = null

    @Inject
    lateinit var userPreferences: UserPreferences

    @Inject
    lateinit var tabsManager: TabsManager

    @Inject
    lateinit var allowListModel: AllowListModel

    @Inject
    lateinit var siteSettings: SiteSettings

    @Inject
    lateinit var translateBridge: TranslateBridge

    private data class PopupSetup(
        val popupView: View,
        val popupWindow: PopupWindow,
        val relView: RelativeLayout,
        val container: ConstraintLayout,
        val currentView: Page?,
        val currentUrl: String?,
        val intent: Intent?,
        val resolved: ComponentName?
    )

    //PopupWindow display method
    fun showPopupWindow(view: View, activity: BrowserActivity) {
        view.context.injector.inject(this)
        val setup = createPopupSetup(view, activity)
        applyNavbarLayout(setup)

        // Per-site JS/cookie quick-toggles (#305): only offered when the
        // current page has a real host to key the override on.
        val hasSiteHost = SiteOverrides.siteHost(setup.currentUrl) != null
        val jsToggleTitle = if (siteSettings.javaScriptEnabled(setup.currentUrl)) {
            R.string.block_javascript
        } else {
            R.string.allow_javascript
        }
        val cookieToggleTitle = if (siteSettings.cookiesEnabled(setup.currentUrl)) {
            R.string.block_cookies_site
        } else {
            R.string.allow_cookies_site
        }

        val finalMenu = buildFinalMenu(activity, setup, hasSiteHost, jsToggleTitle, cookieToggleTitle)
        showAtConfiguredLocation(view, setup)
        bindMenuList(view, activity, setup, finalMenu)
    }

    private fun createPopupSetup(view: View, activity: BrowserActivity): PopupSetup {
        val inflater = view.context.getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
        val popupView = if(userPreferences.bottomBar) {
            inflater.inflate(R.layout.toolbar_menu_btm, null)
        } else {
            inflater.inflate(R.layout.toolbar_menu, null)
        }
        val r = view.context.resources
        val px = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 228f, r.displayMetrics).roundToInt()

        uiController = view.context as UIController
        val popupWindow = PopupWindow(popupView, px, LinearLayout.LayoutParams.WRAP_CONTENT, true)
        popupWindow.isOutsideTouchable = true
        popupWindow.isFocusable = true
        popupWindow.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val relView = popupView.findViewById<RelativeLayout>(R.id.toolbar_menu)
        applyPopupTheme(popupView, activity)

        val currentView = activity.tabsManager.currentTab
        val currentUrl = uiController!!.getTabModel().currentTab?.url
        bindNavigationButtons(popupView, activity, popupWindow, currentView, currentUrl)

        val intent = currentUrl?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) }
        val packageManager: PackageManager = activity.packageManager
        val resolved = intent?.resolveActivity(packageManager)
        if (resolved == null || resolved.packageName == activity.applicationContext.packageName || currentUrl.isSpecialUrl()) {
            popupView.findViewById<ImageButton>(R.id.open_in_app).visibility = View.GONE
        }
        bindActionButtons(popupView, activity, popupWindow, intent)

        return PopupSetup(
            popupView = popupView,
            popupWindow = popupWindow,
            relView = relView,
            container = popupView.findViewById(R.id.transparent_container),
            currentView = currentView,
            currentUrl = currentUrl,
            intent = intent,
            resolved = resolved
        )
    }

    private fun applyPopupTheme(popupView: View, activity: BrowserActivity) {
        if(activity.isIncognito()){
            popupView.findViewById<ConstraintLayout>(R.id.transparent_container).setBackgroundResource(R.drawable.toolbar_dark)
        }
        else{
            when(userPreferences.resolvedTheme(activity)){
                AppTheme.DARK, AppTheme.ARKTOS_DARK -> popupView.findViewById<ConstraintLayout>(R.id.transparent_container).setBackgroundResource(R.drawable.toolbar_dark)
                AppTheme.BLACK -> popupView.findViewById<ConstraintLayout>(R.id.transparent_container).setBackgroundResource(R.drawable.toolbar_black)
                else -> {}
            }
        }
    }

    private fun bindNavigationButtons(
        popupView: View,
        activity: BrowserActivity,
        popupWindow: PopupWindow,
        currentView: Page?,
        currentUrl: String?
    ) {
        popupView.findViewById<ImageButton>(R.id.back_option).setOnClickListener {
            currentView?.goBack()
        }
        popupView.findViewById<ImageButton>(R.id.forward_option).setOnClickListener {
            currentView?.goForward()
        }
        popupView.findViewById<ImageButton>(R.id.close_option).setOnClickListener {
            if(Build.VERSION.SDK_INT >= 21){
                activity.finishAndRemoveTask()
            }
            else{
                activity.finish()
            }
        }
        popupView.findViewById<ImageButton>(R.id.bookmark_option).setOnClickListener {
            if (currentUrl != null && currentView != null) {
                val bookmark = Bookmark.Entry(currentUrl, currentView.title, 0, Bookmark.Folder.Root)
                activity.bookmarksDialogBuilder.showAddBookmarkDialog(activity, uiController!!, bookmark)
            }
            popupWindow.dismiss()
        }
    }

    private fun bindActionButtons(
        popupView: View,
        activity: BrowserActivity,
        popupWindow: PopupWindow,
        intent: Intent?
    ) {
        popupView.findViewById<ImageButton>(R.id.open_in_app).setOnClickListener {
            intent ?: return@setOnClickListener
            openInExternalApp(activity, intent)
            popupWindow.dismiss()
        }
    }

    private fun applyNavbarLayout(setup: PopupSetup) {
        if(!userPreferences.navbar) return
        val r = setup.popupView.context.resources
        setup.popupView.findViewById<LinearLayout>(R.id.topBar).visibility = View.GONE
        val noTopMenu = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 56f, r.displayMetrics).roundToInt()
        setup.container.setPadding(
            setup.container.paddingLeft,
            setup.container.paddingTop - noTopMenu,
            setup.container.paddingRight,
            setup.container.paddingBottom
        )
    }

    private fun buildFinalMenu(
        activity: BrowserActivity,
        setup: PopupSetup,
        hasSiteHost: Boolean,
        jsToggleTitle: Int,
        cookieToggleTitle: Int
    ): MutableList<Any> {
        val menu = mutableListOf<Any>(
                MenuDividerClass(),
                MenuItemClass("new_tab", R.string.action_new_tab, R.drawable.ic_round_add, true),
                MenuItemClass("new_private_tab", R.string.action_incognito, R.drawable.incognito_mode, true),
                MenuItemClass("new_remote_tab", R.string.action_new_remote_tab, R.drawable.ic_settings_sync_layers, BuildConfig.IS_GECKO),
                MenuDividerClass(),
                MenuItemClass("share", R.string.action_share, R.drawable.ic_share_black, setup.currentUrl != null && !setup.currentUrl.isSpecialUrl()),
                MenuItemClass("open_in_app", R.string.open_in_app, R.drawable.ic_round_open_in_new, userPreferences.navbar && !activity.isIncognito() && setup.resolved != null && setup.resolved.packageName != activity.applicationContext.packageName && !setup.currentUrl.isSpecialUrl()),
                MenuItemClass("translate", R.string.translator, R.drawable.translate, userPreferences.translateExtension),
                MenuItemClass("print", R.string.action_print, R.drawable.ic_round_print, setup.currentView != null),
                MenuDividerClass(),
                MenuItemClass("history", R.string.action_history, R.drawable.ic_history, true),
                MenuItemClass("bookmarks", R.string.action_bookmarks, R.drawable.ic_action_star, true),
                MenuItemClass("downloads", R.string.action_downloads, R.drawable.ic_file_download_black, true),
                MenuDividerClass(),
                MenuItemClass("find_in_page", R.string.action_find, R.drawable.ic_search, setup.currentView != null),
                MenuItemClass("copy_link", R.string.dialog_copy_link, R.drawable.ic_content_copy_black, setup.currentUrl != null && !setup.currentUrl.isSpecialUrl()),
                MenuItemClass("reading_mode", R.string.reading_mode, R.drawable.ic_action_reading, setup.currentUrl != null && !setup.currentUrl.isSpecialUrl()),
                MenuDividerClass(),
                MenuItemClass("toggle_javascript", jsToggleTitle, R.drawable.ic_baseline_code, hasSiteHost),
                MenuItemClass("toggle_cookies", cookieToggleTitle, R.drawable.ic_round_storage, hasSiteHost),
                MenuItemClass("page_tools", R.string.dialog_tools_title, R.drawable.ic_page_tools, setup.currentView != null),
                MenuItemClass("add_to_homepage", R.string.action_add_to_homescreen, R.drawable.ic_round_smartphone, setup.currentView?.url?.let { it.isNotBlank() && !it.isSpecialUrl() } == true),
                MenuItemClass("settings", R.string.settings, R.drawable.ic_round_settings, true),
                MenuItemClass("close_app", R.string.close_app, R.drawable.ic_action_delete, true)
        )

        val incognitoMenu = mutableListOf<Any>(
                MenuItemClass("new_tab", R.string.action_new_tab, R.drawable.ic_round_add, true),
                MenuDividerClass(),
                MenuItemClass("print", R.string.action_print, R.drawable.ic_round_print, setup.currentView != null),
                MenuItemClass("find_in_page", R.string.action_find, R.drawable.ic_search, setup.currentView != null),
                MenuItemClass("copy_link", R.string.dialog_copy_link, R.drawable.ic_content_copy_black, setup.currentUrl != null && !setup.currentUrl.isSpecialUrl()),
                MenuItemClass("add_to_homepage", R.string.action_add_to_homescreen, R.drawable.ic_round_smartphone, setup.currentView?.url?.let { it.isNotBlank() && !it.isSpecialUrl() } == true),
                MenuDividerClass(),
                MenuItemClass("bookmarks", R.string.action_bookmarks, R.drawable.ic_action_star, true),
                MenuItemClass("reading_mode", R.string.reading_mode, R.drawable.ic_action_reading, setup.currentUrl != null && !setup.currentUrl.isSpecialUrl()),
                MenuDividerClass(),
                MenuItemClass("toggle_javascript", jsToggleTitle, R.drawable.ic_baseline_code, hasSiteHost),
                MenuItemClass("toggle_cookies", cookieToggleTitle, R.drawable.ic_round_storage, hasSiteHost),
                MenuDividerClass(),
                MenuItemClass("settings", R.string.settings, R.drawable.ic_round_settings, true),
                MenuItemClass("close_app", R.string.close_app, R.drawable.ic_action_delete, true),
                MenuItemClass("exit_private", R.string.quit_private, R.drawable.incognito_mode, true)
        )

        val finalMenu = if(activity.isIncognito()) incognitoMenu else menu
        finalMenu.removeAll { it is MenuItemClass && !it.enabled }
        if (userPreferences.bottomBar) finalMenu.reverse()
        return finalMenu
    }

    private fun showAtConfiguredLocation(view: View, setup: PopupSetup) {
        //Set the location of the window on the screen
        if (userPreferences.bottomBar) {
            setup.popupWindow.animationStyle = R.style.ToolbarAnimReverse
            setup.popupWindow.showAtLocation(view, Gravity.BOTTOM or Gravity.END, 0, 0)
            setup.relView.gravity = Gravity.BOTTOM
        } else {
            setup.popupWindow.animationStyle = R.style.ToolbarAnim
            setup.popupWindow.showAtLocation(view, Gravity.TOP or Gravity.END, 0, 0)
        }
    }

    private fun bindMenuList(
        view: View,
        activity: BrowserActivity,
        setup: PopupSetup,
        finalMenu: MutableList<Any>
    ) {
        val adapter = MenuItemAdapter(view.context, finalMenu)
        list = setup.popupView.findViewById(R.id.menuList)
        list?.adapter = adapter
        list?.setOnItemClickListener { _, _, position, _ ->
            val item = finalMenu[position] as? MenuItemClass ?: return@setOnItemClickListener
            handleMenuItemClick(item.id, activity, setup.popupWindow, setup.currentView, setup.currentUrl, setup.intent)
            setup.popupWindow.dismiss()
        }
    }

    private fun handleMenuItemClick(
        id: String,
        activity: BrowserActivity,
        popupWindow: PopupWindow,
        currentView: Page?,
        currentUrl: String?,
        intent: Intent?
    ) {
        when(id){
            "new_tab" -> uiController!!.newTabButtonClicked() // 0 - New tab
            "new_remote_tab" -> {
                popupWindow.dismiss()
                showRemoteTabsPicker(activity)
            }
            "new_private_tab" -> activity.startActivity(Intent(activity, IncognitoActivity::class.java)) // 1 - New incognito tab
            "share" -> IntentUtils(activity).shareUrl(currentUrl, currentView?.title) // 2 - Share
            "print" -> currentView?.createWebPagePrint() // 3 - Print
            "history" -> activity.startActivity(Intent(activity, HistoryActivity::class.java)) // 4 - History
            "downloads" -> activity.startActivity(
                if (DownloadSettings.externalManager(activity))
                    DownloadSettingsActivity.externalIntent()
                else Intent(activity, DownloadsActivity::class.java)
            ) // 5 - Download
            "find_in_page" -> activity.findInPage() // 6 - Find in Page
            "copy_link" -> copyCurrentLink(activity, currentUrl)
            "add_to_homepage" -> addCurrentPageToHomepage(activity, currentView)
            "bookmarks" -> activity.openBookmarksDrawer() // 9 - Bookmarks
            "reading_mode" -> openReadingMode(activity, currentUrl)
            "toggle_javascript" -> toggleJavaScript(currentView)
            "toggle_cookies" -> toggleCookies(currentView)
            "page_tools" -> showPageToolsDialog(activity)
            "settings" -> activity.startActivity(Intent(activity, SettingsActivity::class.java))
            "close_app" -> activity.closeApp()
            "exit_private" -> exitPrivateMode(activity, activity)
            "translate" -> translateCurrentPage(activity, currentView)
            "open_in_app" -> openInExternalApp(activity, intent)
        }
    }

    private fun copyCurrentLink(activity: BrowserActivity, currentUrl: String?) {
        if (currentUrl != null && !currentUrl.isSpecialUrl()) { // 7 - Copy link
            activity.clipboardManager.copyToClipboard(ArktosCore.stripUrl(currentUrl))
            activity.snackbar(R.string.message_link_copied)
        }
    }

    private fun addCurrentPageToHomepage(activity: BrowserActivity, currentView: Page?) {
        if (currentView != null && currentView.url.isNotBlank() && !currentView.url.isSpecialUrl()) {
            HistoryEntry(currentView.url, currentView.title).also {
                Utils.createShortcut(activity, it, currentView.favicon ?: activity.webPageBitmap!!)
            }
        }
    }

    private fun openReadingMode(context: Context, currentUrl: String?) {
        if (currentUrl != null) { // 10 - Reading mode
            ReadingActivity.launch(context, currentUrl, false)
        }
    }

    private fun toggleJavaScript(tab: Page?) {
        tab?.let {
            val enabled = siteSettings.toggleJavaScript(it.url)
            it.setPageAttribute(PageAttributes.JAVASCRIPT_ENABLED, enabled)
            it.reload()
        }
    }

    private fun toggleCookies(tab: Page?) {
        tab?.let {
            val enabled = siteSettings.toggleCookies(it.url)
            Engines.defaultProfile.acceptsCookies = enabled
            it.reload()
        }
    }

    private fun exitPrivateMode(context: Context, activity: BrowserActivity) {
        context.startActivity(Intent(context, BrowserActivity::class.java))
        activity.finish()
    }

    private fun translateCurrentPage(activity: BrowserActivity, currentView: Page?) {
        val target = activity.resources.configuration.locales[0]?.language
            ?: Locale.getDefault().language
        currentView?.let { translateBridge.translatePage(it, activity, target) }
    }

    private fun openInExternalApp(activity: BrowserActivity, intent: Intent?) {
        intent ?: return
        val components = arrayOf(ComponentName(activity, BrowserActivity::class.java))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
            activity.startActivity(Intent.createChooser(intent, null).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS,components))
        else activity.startActivity(intent)
    }

    private fun showPageToolsDialog(activity: BrowserActivity) {
        val currentTab = activity.tabsManager.currentTab ?: return
        val isAllowedAds = allowListModel.isUrlAllowedAds(currentTab.url)
        val whitelistString = if (isAllowedAds) {
            R.string.dialog_adblock_enable_for_site
        } else {
            R.string.dialog_adblock_disable_for_site
        }
        val jsEnabledString = if (siteSettings.javaScriptEnabled(currentTab.url)) {
            R.string.block_javascript
        } else {
            R.string.allow_javascript
        }

        BrowserDialog.showWithIcons(activity, activity.getString(R.string.dialog_tools_title),
            desktopModeItem(activity),
            inspectItem(activity, currentTab),
            cookieEditorItem(activity, currentTab),
            pageSourceItem(activity, currentTab),
            adblockItem(activity, currentTab, isAllowedAds, whitelistString),
            javaScriptItem(activity, currentTab, jsEnabledString)
        ) // 14 - Page Tools
    }

    private fun desktopModeItem(activity: BrowserActivity) = DialogItem(
        icon = activity.drawable(R.drawable.ic_action_desktop),
        title = R.string.dialog_toggle_desktop
    ) {
        activity.tabsManager.currentTab?.apply {
            toggleDesktopUA()
            reload()
            // TODO add back drawer closing
        }
    }

    private fun inspectItem(activity: BrowserActivity, currentTab: Page) = DialogItem(
        icon = activity.drawable(R.drawable.ic_page_tools),
        title = R.string.inspect
    ) {
        val builder = AlertDialog.Builder(activity)
        val inflater = activity.layoutInflater
        builder.setTitle(R.string.inspect)
        val dialogLayout = inflater.inflate(R.layout.dialog_edit_text, null)
        val editText = dialogLayout.findViewById<EditText>(R.id.dialog_edit_text)
        builder.setView(dialogLayout)
        builder.setPositiveButton("OK") { _, _ -> currentTab.loadUrl("javascript:(function() {" + editText.text.toString() + "})()") }
        builder.show()
    }

    private fun cookieEditorItem(activity: BrowserActivity, currentTab: Page) = DialogItem(
        icon = activity.drawable(R.drawable.ic_round_storage),
        title = R.string.edit_cookies
    ) {
        val profile = Engines.defaultProfile
        if (profile.getCookie(currentTab.url) != null) {
            val builder = MaterialAlertDialogBuilder(activity)
            val inflater = activity.layoutInflater
            builder.setTitle(R.string.edit_cookies)
            val dialogLayout = inflater.inflate(R.layout.dialog_multi_line, null)
            val editText = dialogLayout.findViewById<EditText>(R.id.dialog_multi_line)
            editText.setText(profile.getCookie(currentTab.url))
            builder.setView(dialogLayout)
            builder.setPositiveButton("OK") { _, _ ->
                val cookiesList = editText.text.toString().split(";")
                cookiesList.forEach { item ->
                    profile.setCookie(currentTab.url, item)
                }
            }
            builder.show()
        }
    }

    private fun pageSourceItem(activity: BrowserActivity, currentTab: Page) = DialogItem(
        icon = activity.drawable(R.drawable.ic_baseline_code),
        title = R.string.page_source
    ) {
        currentTab.runJavaScript("""(function() {
            return "<html>" + document.getElementsByTagName('html')[0].innerHTML + "</html>";
        })()""".trimMargin()) {
            showPageSourceDialog(activity, currentTab, it)
        }
    }

    private fun showPageSourceDialog(activity: BrowserActivity, currentTab: Page, source: String?) {
        // Hacky workaround for weird WebView encoding bug
        var name = source?.replace("\\u003C", "<")
        name = name?.replace("\\n", System.getProperty("line.separator") ?: "\n")
        name = name?.replace("\\t", "")
        name = name?.replace("\\\"", "\"")
        name = name?.let { n -> if (n.length > 1) n.substring(1, n.length - 1) else n }

        val builder = MaterialAlertDialogBuilder(activity)
        val inflater = activity.layoutInflater
        builder.setTitle(R.string.page_source)
        val dialogLayout = inflater.inflate(R.layout.dialog_view_source, null)
        val editText = dialogLayout.findViewById<CodeEditor>(R.id.dialog_multi_line)
        editText.setText(name)
        builder.setView(dialogLayout)
        builder.setPositiveButton("OK") { _, _ ->
            editText.setText(editText.text.toString().replace("\'", "\\\'"));
            currentTab.runJavaScript(
                "document.documentElement.innerHTML = " + org.json.JSONObject.quote(editText.text.toString()) + ";"
            ) {}
        }
        builder.show()
    }

    private fun adblockItem(
        activity: BrowserActivity,
        currentTab: Page,
        isAllowedAds: Boolean,
        whitelistString: Int
    ) = DialogItem(
        icon = activity.drawable(R.drawable.ic_block),
        colorTint = activity.color(R.color.error_red).takeIf { isAllowedAds },
        title = whitelistString,
        isConditionMet = !currentTab.url.isSpecialUrl()
    ) {
        if (isAllowedAds) {
            allowListModel.removeUrlFromAllowList(currentTab.url)
        } else {
            allowListModel.addUrlToAllowList(currentTab.url)
        }
        activity.tabsManager.currentTab?.reload()
    }

    private fun javaScriptItem(activity: BrowserActivity, currentTab: Page, jsEnabledString: Int) = DialogItem(
        icon = activity.drawable(R.drawable.ic_action_delete),
        title = jsEnabledString,
        isConditionMet = SiteOverrides.siteHost(currentTab.url) != null
    ) {
        val enabled = siteSettings.toggleJavaScript(currentTab.url)
        currentTab.setPageAttribute(PageAttributes.JAVASCRIPT_ENABLED, enabled)
        activity.tabsManager.currentTab?.reload()
    }


    private fun remoteTabRows(dataRoot: String): List<Pair<String, String?>> = runCatching {
        val doc = JSONObject(ArktosCore.syncTabPeers(dataRoot, "default"))
        val peers = doc.optJSONArray("peers") ?: JSONArray()
        buildList<Pair<String, String?>> {
            for (i in 0 until peers.length()) {
                addAll(remotePeerRows(peers.getJSONObject(i)))
            }
        }
    }.getOrDefault(emptyList())

    private fun remotePeerRows(peer: JSONObject): List<Pair<String, String?>> = buildList {
        add("— ${peer.optString("device_id", "?")} —" to null)
        val windows = peer.optJSONArray("windows") ?: return@buildList
        for (w in 0 until windows.length()) {
            addAll(remoteWindowRows(windows.getJSONObject(w)))
        }
    }

    private fun remoteWindowRows(window: JSONObject): List<Pair<String, String?>> = buildList {
        val tabs = window.optJSONArray("tabs") ?: return@buildList
        for (t in 0 until tabs.length()) {
            remoteTabRow(tabs.getJSONObject(t))?.let(::add)
        }
    }

    private fun remoteTabRow(tab: JSONObject): Pair<String, String?>? {
        val url = tab.optString("url", "")
        if (url.isEmpty()) return null
        val title = tab.optString("title", "")
        return (if (title.isNotEmpty()) "$title\n$url" else url) to url
    }

    /**
     * "New remote tab" picker — the peer devices' tab presence feed
     * (the same rows the Synchronization screen lists), opening the
     * tapped URL as a fresh foreground tab. An empty list shows when
     * no peer has reported tabs — same shape as an empty bookmarks
     * view, headers are inert.
     */
    private fun showRemoteTabsPicker(activity: BrowserActivity) {
        val rows = remoteTabRows(activity.filesDir.absolutePath)

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.sync_remote_tabs_title)
            .setItems(rows.map { it.first }.toTypedArray()) { _, which ->
                rows[which].second?.let { url ->
                    activity.tabsManager.newTab(activity, UrlInitializer(url), false)
                    uiController?.tabClicked(activity.tabsManager.last())
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}