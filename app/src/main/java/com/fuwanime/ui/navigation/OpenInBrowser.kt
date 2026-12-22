package com.fuwanime.ui.navigation

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Opens [url] in an external browser.
 *
 * A verified App Link resolves ACTION_VIEW for the picks host back to this app, and querying
 * with that specific URL only returns our own activity, so browsers are resolved with a
 * host-less https probe first and the real URL is then sent to the browser package directly.
 */
fun openInBrowser(context: Context, url: String) {
    val probe = Intent(Intent.ACTION_VIEW)
        .addCategory(Intent.CATEGORY_DEFAULT)
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .setData(Uri.parse("https://"))
    val candidates = runCatching {
        context.packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
    }.getOrDefault(emptyList())
    val browser = pickBrowserPackage(context.packageName, candidates) ?: return
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addCategory(Intent.CATEGORY_DEFAULT)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setPackage(browser),
        )
    }
}
