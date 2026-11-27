package io.nekohasekai.sagernet.ui

import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R

internal fun Context.showAtollConnectionDetails(id: String, details: ConnectionLog.Details) {
    val missing = getString(R.string.logcat_connection_unobserved)
    val result = when {
        details.errors.isNotEmpty() -> getString(R.string.logcat_connection_errors, details.errors.joinToString("\n"))
        details.transferFinished -> getString(R.string.logcat_connection_transfer_finished)
        else -> missing
    }
    val report = buildList {
        details.destination?.let { add(getString(R.string.logcat_connection_destination, it)) }
        details.domain?.let { add(getString(R.string.logcat_connection_domain, it)) }
        details.app?.let { add(getString(R.string.logcat_connection_app, it)) }
        add(getString(R.string.logcat_connection_dns, details.dns.joinToString("\n").ifEmpty { missing }))
        add(getString(R.string.logcat_connection_rules, details.rules.joinToString("\n").ifEmpty { missing }))
        add(getString(R.string.logcat_connection_outbound, details.outbounds.joinToString("\n").ifEmpty { missing }))
        add(getString(R.string.logcat_connection_result, result))
        if (details.rules.isEmpty() || details.dns.isEmpty()) {
            add(getString(R.string.logcat_connection_debug_hint))
        }
        add(getString(R.string.logcat_connection_excerpt, details.lines.joinToString("\n")))
    }.joinToString("\n\n")
    MaterialAlertDialogBuilder(this)
        .setTitle(getString(R.string.logcat_connection_title, id))
        .setMessage(report)
        .setPositiveButton(android.R.string.ok, null)
        .show()
}
