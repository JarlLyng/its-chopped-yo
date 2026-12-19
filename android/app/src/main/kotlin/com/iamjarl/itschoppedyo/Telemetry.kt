package com.iamjarl.itschoppedyo

import android.app.Application
import android.content.Context
import com.iamjarl.itschoppedyo.core.Scrub
import io.sentry.Breadcrumb
import io.sentry.SentryEvent
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid
import io.sentry.protocol.Message
import io.sentry.protocol.User

/**
 * Anonymous crash reports, the owner's decision (AGENTS.md, "Telemetry"): errors and crashes only,
 * no sessions, no tracing, no feature counts, nothing that watches. Built after the hub's recipe
 * (`PROJECT_STANDARDS.md`, "Privacy-first"). Anonymous is a recipe, not Sentry's default, so
 * everything here exists to keep any ID and the user's files off the report. Without a DSN in the
 * build (Gradle property `sentryDsn`) the SDK never starts: nothing is sent and nothing is written.
 * The same rules as Telemetry.swift on iOS.
 */
object Telemetry {
    /** The one user every install reports as. */
    const val ANONYMOUS_USER = "anonymous"

    /** The DSN the build has, or null when it has none or only part of one. */
    fun dsn(raw: String = BuildConfig.SENTRY_DSN): String? =
        raw.trim().takeIf { it.startsWith("https://") && it.contains("@") }

    /** Starts Sentry if the build has a whole DSN. */
    fun start(context: Context) {
        val dsn = dsn() ?: return
        SentryAndroid.init(context) { options ->
            options.dsn = dsn
            options.environment = if (BuildConfig.DEBUG) "debug" else "production"
            // Which R8 mapping reads this build's stack traces (bundle-release.sh keeps it).
            BuildConfig.SENTRY_PROGUARD_UUID.takeIf { it.isNotEmpty() }?.let { options.proguardUuid = it }
            options.isSendDefaultPii = false
            options.tracesSampleRate = null
            // Crash reports only: no sessions, so no session `did` from the installation file.
            options.isEnableAutoSessionTracking = false
            // Nothing that watches: no screenshot of the user's files and no view hierarchy.
            options.isAttachScreenshot = false
            options.isAttachViewHierarchy = false
            options.beforeSend = SentryOptions.BeforeSendCallback { event, _ -> anonymize(event) }
            options.beforeBreadcrumb = SentryOptions.BeforeBreadcrumbCallback { crumb, _ -> scrub(crumb) }
        }
        // Before any event, so nothing falls back to an installation ID.
        io.sentry.Sentry.setUser(User().apply { id = ANONYMOUS_USER })
    }

    /**
     * One shared user, no device ID, and no file names or paths in the message, the exception
     * values or the breadcrumbs.
     */
    fun anonymize(event: SentryEvent): SentryEvent {
        event.user = User().apply { id = ANONYMOUS_USER }
        event.contexts.device?.id = null
        event.message?.let { m ->
            event.message = Message().apply {
                formatted = (m.formatted ?: m.message)?.let(Scrub::paths)
            }
        }
        event.exceptions?.forEach { e -> e.value = e.value?.let(Scrub::paths) }
        event.breadcrumbs?.forEach { scrub(it) }
        return event
    }

    private fun scrub(crumb: Breadcrumb): Breadcrumb {
        crumb.message = crumb.message?.let(Scrub::paths)
        for (key in crumb.data.keys.toList()) {
            val value = crumb.data[key]
            if (value is String) crumb.setData(key, Scrub.paths(value))
        }
        return crumb
    }
}

/** Starts the crash reports (when the build has a DSN) before any screen. */
class ChoppedApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Telemetry.start(this)
    }
}
