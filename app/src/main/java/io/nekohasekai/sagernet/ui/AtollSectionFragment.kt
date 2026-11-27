package io.nekohasekai.sagernet.ui

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.format.Formatter
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.bg.BaseService.State
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.ktx.launchCustomTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal data class AtollConnectionState(
    val state: State = State.Idle,
    val profileId: Long = 0L,
    val profileName: String? = null,
    val speed: SpeedDisplayData? = null,
    val previousSession: SpeedDisplayData? = null,
)

class AtollSectionFragment : Fragment() {

    private val main get() = requireActivity() as MainActivity
    private val tab get() = requireArguments().getInt(TAB)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val page = column()
        page.setPadding(dp(16), dp(12), dp(16), dp(16))
        ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = dp(16) + bars.left, top = dp(12) + bars.top, right = dp(16) + bars.right)
            insets
        }
        return ScrollView(requireContext()).apply {
            isFillViewport = true
            setBackgroundColor(color(R.color.atoll_background))
            addView(page, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val page = (view as ScrollView).getChildAt(0) as LinearLayout
        when (tab) {
            R.id.atoll_nav_config -> configuration(page)
            R.id.atoll_nav_tools -> tools(page)
            R.id.atoll_nav_more -> more(page)
            else -> home(page)
        }
    }

    private fun home(page: LinearLayout) {
        val header = LinearLayout(requireContext()).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(requireContext()).apply {
            setImageResource(R.drawable.ic_jc_launcher)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        header.addView(label(getString(R.string.app_name), 34f, bold = true).apply {
            typeface = Typeface.create("serif", Typeface.BOLD)
            setPadding(dp(9), 0, 0, 0)
        })
        append(page, header, 4)

        val hero = card(page, padding = 18)
        val status = label("", 13f, bold = true, tint = R.color.atoll_accent_text)
        val headline = label(getString(R.string.atoll_ready), 27f, bold = true)
        val profile = label(getString(R.string.atoll_direct_config), 15f, tint = R.color.atoll_secondary)
        val power = MaterialButton(requireContext()).apply {
            isAllCaps = false
            cornerRadius = dp(21)
            backgroundTintList = ColorStateList.valueOf(color(R.color.atoll_accent))
            setTextColor(color(R.color.atoll_on_accent))
            setPadding(dp(21), 0, dp(21), 0)
            minHeight = dp(48)
            setOnClickListener { main.toggleAtollConnection() }
        }
        append(hero, status)
        append(hero, headline, 5)
        append(hero, profile, 4)
        hero.addView(power, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val activity = card(page)
        val activityTitle = label(getString(R.string.atoll_last_session), 17f, bold = true)
        val activityRow = LinearLayout(requireContext()).apply { gravity = Gravity.TOP }
        val down = metric(activityRow, R.string.atoll_download)
        val up = metric(activityRow, R.string.atoll_upload)
        val total = metric(activityRow, R.string.atoll_session_total)
        val activityEmpty = label(getString(R.string.atoll_no_session), 14f, tint = R.color.atoll_secondary)
        append(activity, activityTitle)
        append(activity, activityRow, 8)
        append(activity, activityEmpty, 6)

        val recent = card(page)
        append(recent, label(getString(R.string.atoll_recent), 17f, bold = true))
        val recentRows = column()
        append(recent, recentRows, 4)
        append(recent, action(R.string.atoll_view_logs) { open(R.id.nav_logcat) })

        val shortcuts = card(page)
        append(shortcuts, label(getString(R.string.atoll_links), 17f, bold = true))
        append(shortcuts, action(R.string.atoll_nodes, R.string.atoll_nodes_detail) { open(R.id.nav_configuration) }, 4)
        append(shortcuts, action(R.string.atoll_rules, R.string.atoll_rules_detail) { open(R.id.nav_route) })
        append(shortcuts, action(R.string.atoll_diagnostic) { diagnose() })

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    main.atollState.collectLatest { ui ->
                        status.setText(when (ui.state) {
                            State.Connecting -> R.string.atoll_connecting
                            State.Connected -> R.string.atoll_connected
                            State.Stopping -> R.string.atoll_stopping
                            else -> R.string.atoll_stopped
                        })
                        headline.setText(if (ui.state.started) R.string.atoll_session else R.string.atoll_ready)
                        power.setText(if (ui.state.canStop) R.string.atoll_stop else R.string.atoll_start)
                        power.isEnabled = ui.state != State.Stopping
                        activityTitle.setText(if (ui.state.connected) R.string.atoll_session else R.string.atoll_last_session)
                        val speed = if (ui.state.connected) ui.speed else ui.previousSession
                        activityRow.visibility = if (speed == null) View.GONE else View.VISIBLE
                        activityEmpty.visibility = if (speed == null) View.VISIBLE else View.GONE
                        if (speed != null) {
                            down.text = if (ui.state.connected) rate(speed.rxRateProxy + speed.rxRateDirect) else bytes(speed.rxTotal)
                            up.text = if (ui.state.connected) rate(speed.txRateProxy + speed.txRateDirect) else bytes(speed.txTotal)
                            total.text = bytes(speed.rxTotal + speed.txTotal)
                        }
                    }
                }
                launch {
                    main.atollState.map { it.profileId to it.profileName }.distinctUntilChanged().collectLatest { (id, name) ->
                        profile.text = if (id == 0L) getString(R.string.atoll_direct_config) else {
                            name?.takeIf(String::isNotBlank)
                                ?: withContext(Dispatchers.IO) { ProfileManager.getProfile(id)?.displayName() }
                                ?: getString(R.string.atoll_no_profile)
                        }
                    }
                }
                launch { observeRecent(recentRows) }
            }
        }
    }

    private suspend fun observeRecent(rows: LinearLayout) {
        val file = File(requireContext().cacheDir, "neko.log")
        var previous: String? = null
        rows.addView(label(getString(R.string.atoll_no_recent), 13f, tint = R.color.atoll_secondary))
        while (kotlin.coroutines.coroutineContext.isActive) {
            val snapshot = withContext(Dispatchers.IO) { ConnectionLog.readTail(file).orEmpty() }
            if (snapshot != previous) {
                previous = snapshot
                val recent = withContext(Dispatchers.Default) { ConnectionLog.recent(snapshot, 4) }
                rows.removeAllViews()
                for ((id, details) in recent) {
                    val host = details.domain ?: details.destination ?: continue
                    val caption = listOfNotNull(details.app, details.outbounds.firstOrNull()).joinToString(" · ")
                    rows.addView(action(host, caption) { requireContext().showAtollConnectionDetails(id, details) })
                }
                if (rows.childCount == 0) rows.addView(label(getString(R.string.atoll_no_recent), 13f, tint = R.color.atoll_secondary))
            }
            delay(1600)
        }
    }

    private fun configuration(page: LinearLayout) {
        sectionHeader(page, R.string.atoll_config, R.string.atoll_config_hint)
        val routes = card(page)
        append(routes, action(R.string.atoll_nodes, R.string.atoll_nodes_detail) { open(R.id.nav_configuration) })
        append(routes, action(R.string.atoll_groups, R.string.atoll_groups_detail) { open(R.id.nav_group) })
        append(routes, action(R.string.atoll_rules, R.string.atoll_rules_detail) { open(R.id.nav_route) })
        append(card(page), action(R.string.atoll_network_settings, R.string.atoll_network_settings_detail) { open(R.id.nav_settings) })
    }

    private fun tools(page: LinearLayout) {
        sectionHeader(page, R.string.atoll_tools, R.string.atoll_tools_hint)
        val observation = card(page)
        append(observation, action(R.string.atoll_diagnostic, R.string.atoll_diagnostic_detail) { diagnose() })
        append(observation, action(R.string.atoll_logs, R.string.atoll_logs_detail) { open(R.id.nav_logcat) })
        val maintenance = card(page)
        append(maintenance, action(R.string.atoll_toolkit, R.string.atoll_toolkit_detail) { open(R.id.nav_tools) })
        if (DataStore.enableClashAPI) {
            append(maintenance, action(R.string.atoll_dashboard, R.string.atoll_dashboard_detail) { open(R.id.nav_traffic) })
        }
    }

    private fun more(page: LinearLayout) {
        sectionHeader(page, R.string.atoll_more, R.string.atoll_more_hint)
        val app = card(page)
        append(app, action(R.string.atoll_preferences, R.string.atoll_preferences_detail) { open(R.id.nav_settings) })
        append(app, action(R.string.atoll_about, R.string.atoll_about_detail) { open(R.id.nav_about) })
        val project = card(page)
        append(project, action(R.string.atoll_source, R.string.atoll_source_detail) { main.launchCustomTab(PROJECT_URL) })
        append(project, action(R.string.atoll_issues, R.string.atoll_issues_detail) { main.launchCustomTab("$PROJECT_URL/issues") })
    }

    private var diagnosticRunning = false

    private fun diagnose() {
        if (!main.atollState.value.state.connected) {
            main.snackbar(R.string.atoll_diagnostic_requires_connection).show()
            return
        }
        if (diagnosticRunning) return
        diagnosticRunning = true
        main.snackbar(R.string.atoll_diagnostic_testing).show()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { main.connectionDiagnostic() }
                val phase = result.optString("phase")
                val status = when (phase) {
                    "ok" -> R.string.diagnostic_success
                    "dns" -> R.string.diagnostic_dns_failed
                    "dial" -> R.string.diagnostic_dial_failed
                    "tls" -> R.string.diagnostic_tls_failed
                    "http" -> R.string.diagnostic_http_failed
                    else -> R.string.diagnostic_invalid_url
                }
                val lines = buildList {
                    add(getString(status))
                    result.optInt("statusCode").takeIf { it > 0 }?.let { add(getString(R.string.diagnostic_http_status, it)) }
                    result.optLong("elapsedMs", -1).takeIf { it >= 0 }?.let { add(getString(R.string.diagnostic_elapsed, it)) }
                    result.optLong("dialMs", -1).takeIf { it >= 0 }?.let { add(getString(R.string.diagnostic_dial_time, it)) }
                    result.optLong("tlsMs", -1).takeIf { it >= 0 }?.let { add(getString(R.string.diagnostic_tls_time, it)) }
                }
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.atoll_diagnostic)
                    .setMessage(lines.joinToString("\n"))
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                main.snackbar(R.string.atoll_diagnostic_failed).show()
            } finally {
                diagnosticRunning = false
            }
        }
    }

    private fun sectionHeader(parent: LinearLayout, @StringRes title: Int, @StringRes hint: Int) {
        append(parent, label(getString(title), 31f, bold = true), 4)
        append(parent, label(getString(hint), 14f, tint = R.color.atoll_secondary), 4)
    }

    private fun open(@IdRes id: Int) {
        main.openAtollDetail(id)
    }

    private fun metric(parent: LinearLayout, @StringRes title: Int): TextView {
        val group = column()
        val value = label("", 16f, bold = true)
        append(group, label(getString(title), 12f, tint = R.color.atoll_secondary))
        append(group, value, 3)
        parent.addView(group, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(6)
        })
        return value
    }

    private fun action(@StringRes title: Int, @StringRes subtitle: Int? = null, click: () -> Unit): View =
        action(getString(title), subtitle?.let { getString(it) }.orEmpty(), click)

    private fun action(title: String, subtitle: String, click: () -> Unit): View =
        LinearLayout(requireContext()).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(49)
            setPadding(dp(2), dp(7), dp(2), dp(7))
            val selector = TypedValue()
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, selector, true)) {
                setBackgroundResource(selector.resourceId)
            }
            val copy = column()
            append(copy, label(title, 15f, bold = true).apply { maxLines = 2 })
            if (subtitle.isNotBlank()) {
                append(copy, label(subtitle, 13f, tint = R.color.atoll_secondary).apply { maxLines = 2 }, 2)
            }
            addView(copy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(label("›", 21f, tint = R.color.atoll_accent_text).apply {
                setPadding(dp(8), 0, dp(2), 0)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
            isFocusable = true
            setOnClickListener { click() }
        }

    private fun card(parent: LinearLayout, padding: Int = 14): LinearLayout = column().apply {
        background = GradientDrawable().apply {
            setColor(color(R.color.atoll_surface))
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), color(R.color.atoll_line))
        }
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        append(parent, this, 12)
    }

    private fun label(value: CharSequence, size: Float, bold: Boolean = false, @ColorRes tint: Int = R.color.atoll_ink) =
        TextView(requireContext()).apply {
            text = value
            textSize = size
            setTextColor(color(tint))
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun column() = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }

    private fun append(parent: LinearLayout, child: View, top: Int = 0) {
        parent.addView(child, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(top) })
    }

    private fun color(@ColorRes id: Int) = ContextCompat.getColor(requireContext(), id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun bytes(size: Long) = Formatter.formatFileSize(requireContext(), size.coerceAtLeast(0))
    private fun rate(size: Long) = getString(R.string.atoll_rate, bytes(size))

    companion object {
        private const val TAB = "atoll_tab"
        private const val PROJECT_URL = "https://github.com/LauritzWu/Atoll"

        fun newInstance(@IdRes tab: Int) = AtollSectionFragment().apply {
            arguments = Bundle().apply { putInt(TAB, tab) }
        }
    }
}
