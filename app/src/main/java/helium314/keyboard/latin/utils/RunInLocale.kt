// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import helium314.keyboard.compat.locale
import java.util.Locale

private val resourcesLocaleLock = Any()

@SuppressLint("AppBundleLocaleChanges")
fun <T> runInLocale(context: Context, locale: Locale, run: (Context) -> T): T {
    val config = Configuration(context.resources.configuration)
    config.setLocale(locale)
    val localeContext = context.createConfigurationContext(config) ?: context
    return run(localeContext)
}

// slower than context and deprecated, but still better than original style
fun <T> runInLocale(resources: Resources, locale: Locale, run: (Resources) -> T): T {
    synchronized(resourcesLocaleLock) {
        val originalConfig = Configuration(resources.configuration)
        if (originalConfig.locale() == locale) return run(resources)
        val config = Configuration(originalConfig)
        config.setLocale(locale)
        @Suppress("deprecation") val res = Resources(resources.assets, resources.displayMetrics, config)
        // res shares the AssetManager, which is now set to the other locale. Restore it afterwards
        // so the rest of the app does not keep reading strings in that locale.
        try {
            return run(res)
        } finally {
            @Suppress("deprecation") resources.updateConfiguration(originalConfig, resources.displayMetrics)
        }
    }
}
