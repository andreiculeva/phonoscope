package io.github.andreiculeva.phonoscope

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import io.github.andreiculeva.phonoscope.core.*
import io.github.andreiculeva.phonoscope.ui.*

class MainActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var host: FrameLayout
    private var sidebar: Sidebar? = null
    lateinit var frame: Frame
        private set
    private val stack = ArrayList<Screen>()
    private val tick: () -> Unit = { stack.lastOrNull()?.update() }
    private var back: OnBackInvokedCallback? = null
    private var asked: Ask? = null
    private var reporting = false

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        Settings.init(base)
        // Android 12 and later remember the look by themselves
        if (Build.VERSION.SDK_INT < 31 && Settings.look != 0) applyOverrideConfiguration(Configuration().apply {
            fontScale = 0f // Leaves the text size as the phone has it
            uiMode = if (Settings.look == 2) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        })
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Kit.init(this)
        Engine.init(this)
        val language = resources.configuration.locales.toLanguageTags()
        if (language != lastLanguage) { lastLanguage = language; Engine.context(applicationContext) }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        else @Suppress("DEPRECATION") { window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION }
        root = LinearLayout(this).apply {
            setBackgroundColor(Kit.c.ground)
            setOnApplyWindowInsetsListener { v, i ->
                @Suppress("DEPRECATION")
                if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { v.setPadding(it.left, it.top, it.right, buttons(i)) }
                else v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, buttons(i))
                i
            }
        }
        setContentView(root)
        fill(state?.getStringArrayList("routes") ?: listOfNotNull("home", intent.getStringExtra(ROUTE)))
    }

    /** Divides the window and opens the pages in it. */
    private fun fill(routes: List<String>) {
        frame = Frame.of(resources.configuration)
        root.removeAllViews(); stack.clear()
        sidebar = if (frame.sidebar) Sidebar(this).also { root.addView(it, lp(dp(Frame.SIDE_DP), MATCH)) } else null
        host = FrameLayout(this)
        root.addView(host, lp(0, MATCH, 1f))
        for (r in routes) add(screen(r) ?: continue)
        if (stack.isEmpty()) add(HomeScreen(this))
        settle()
    }

    /** Turned round, folded open or put beside another app: the same pages, laid out for the new room. */
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (Frame.of(resources.configuration) == frame) return
        stack.lastOrNull()?.leave()
        fill(stack.map { it.route })
    }

    private fun screen(r: String): Screen? = when {
        r == "home" -> HomeScreen(this)
        r == "search" -> SearchScreen(this)
        r == "settings" -> SettingsScreen(this)
        r == "unlock" -> UnlockScreen(this)
        r.startsWith("section:") -> safe { Section.valueOf(r.substringAfter(":")) }?.let { SectionScreen(this, it) }
        else -> null
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); i.getStringExtra(ROUTE)?.let { r -> screen(r)?.let { if (stack.last().route != r) push(it) } } }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putStringArrayList("routes", ArrayList(stack.map { it.route })) }

    /** Height of the three navigation buttons, which nothing may show through. Zero with gestures. */
    private fun buttons(i: WindowInsets): Int =
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.tappableElement()).bottom else i.tappableElementInsets.bottom

    fun bottomInset(i: WindowInsets): Int {
        @Suppress("DEPRECATION")
        val all = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).bottom else i.systemWindowInsetBottom
        return (all - buttons(i)).coerceAtLeast(0)
    }

    private fun add(s: Screen) { stack += s; host.addView(s.view, FrameLayout.LayoutParams(MATCH, MATCH)); s.view.requestApplyInsets() }

    /** Only the page on top is drawn, sampled for and read out. */
    private fun settle() {
        stack.forEachIndexed { i, s -> s.view.visibility = if (i == stack.lastIndex) View.VISIBLE else View.GONE }
        if (Build.VERSION.SDK_INT >= 33) {
            if (stack.size > 1 && back == null) back = OnBackInvokedCallback { pop() }.also { onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) }
            else if (stack.size == 1) back?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it); back = null }
        }
        sidebar?.select(stack.last { it.listed }.route)
        if (awake) watch()
        stack.last().update()
    }

    private var awake = false
    private fun watch() = Engine.watch("ui", stack.last().sections)

    fun push(s: Screen) {
        stack.last().leave()
        val below = stack.last().view
        add(s); settle()
        below.visibility = View.VISIBLE
        s.view.translationX = minOf(host.width * 0.12f, dpf(48f)); s.view.alpha = 0f
        s.view.animate().translationX(0f).alpha(1f).setDuration(180).setInterpolator(DecelerateInterpolator(1.6f)).withEndAction { if (stack.lastOrNull() === s) below.visibility = View.GONE }
    }

    /** Opens a page from the list at the side. Back leads home from there, however many were opened before. */
    fun go(s: Screen) {
        if (stack.last().route == s.route) return
        stack.last().leave()
        while (stack.size > 1) host.removeView(stack.removeAt(stack.lastIndex).view)
        if (s.route != stack[0].route) add(s)
        settle()
        stack.last().view.apply { alpha = 0.3f; animate().alpha(1f).setDuration(120) }
    }

    /** Goes to a section, unless it is already the page on top. */
    fun show(s: Section) { SectionScreen(this, s).let { if (stack.last().route != it.route) push(it) } }

    fun pop() {
        if (stack.size < 2) { finish(); return }
        val s = stack.removeAt(stack.lastIndex)
        s.leave(); settle()
        s.view.animate().translationX(minOf(host.width * 0.12f, dpf(48f))).alpha(0f).setDuration(140).withEndAction { host.removeView(s.view) }
    }

    @SuppressLint("GestureBackNavigation")
    @Deprecated("Android 13 and later use the callback above")
    override fun onBackPressed() { if (stack.size > 1) pop() else @Suppress("DEPRECATION") super.onBackPressed() }

    override fun onStart() { super.onStart(); awake = true; Engine.listen(tick); watch(); applyAwake() }
    override fun onStop() { super.onStop(); awake = false; Engine.forget(tick); Engine.leave("ui") }
    override fun onResume() { super.onResume(); stack.lastOrNull()?.update() }

    fun applyAwake() { if (Settings.awake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    fun lookChanged() { if (Build.VERSION.SDK_INT >= 31) Settings.applyLook(this) else recreate() }

    // Permissions

    fun ask(a: Ask) {
        if (a == Ask.UNLOCK) { push(UnlockScreen(this)); return }
        val p = a.permissions(); if (p.isEmpty()) return
        asked = a
        requestPermissions(p, 1)
    }

    fun startMonitor() {
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2) else MonitorService.start(this)
    }

    override fun onRequestPermissionsResult(code: Int, names: Array<out String>, results: IntArray) {
        if (results.isEmpty()) return
        if (code == 2) { if (has(Manifest.permission.POST_NOTIFICATIONS)) MonitorService.start(this) else { say(R.string.need_notifications); stack.last().update() }; return }
        val a = asked ?: return
        asked = null
        Engine.permissionsChanged()
        // After two refusals Android stops asking, and only its own settings can undo that
        if (!a.granted(this) && names.none { shouldShowRequestPermissionRationale(it) }) { say(R.string.need_settings); open(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
        stack.last().update()
    }

    // Sharing

    fun say(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    fun open(i: Intent) { try { startActivity(i) } catch (e: ActivityNotFoundException) { say(R.string.no_app) } }

    fun copy(label: String, text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
        // Android 13 and later show it themselves
        if (Build.VERSION.SDK_INT < 33) say(R.string.copied)
    }

    fun shareText(text: String) = open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

    /** Reads every section once, sensors included, before writing the report. */
    fun shareReport() {
        if (reporting) return
        reporting = true
        say(R.string.report_wait)
        Engine.watch("report", Section.entries.toSet())
        host.postDelayed({ reporting = false; Engine.leave("report"); if (!isDestroyed) shareText(Report.write(this, Engine.data)) }, 2500)
    }

    companion object {
        /** Opens the app at one page, such as "section:HEAT". */
        const val ROUTE = "route"
        private var lastLanguage = ""
    }
}
