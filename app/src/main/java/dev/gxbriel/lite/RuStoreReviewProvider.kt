package dev.gxbriel.lite

import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import java.lang.ref.WeakReference
import ru.rustore.sdk.review.RuStoreReviewManagerFactory
import ru.rustore.sdk.review.errors.RuStoreInvalidReviewInfo
import ru.rustore.sdk.review.errors.RuStoreRequestLimitReached
import ru.rustore.sdk.review.errors.RuStoreReviewExists

/** Requests a fresh ReviewInfo only in a safe foreground window. */
internal class RuStoreReviewProvider(activity: ComponentActivity, private val online: () -> Boolean,
    private val safe: () -> Boolean) : ReviewProvider {
    private val owner = WeakReference(activity)
    private val handler = Handler(Looper.getMainLooper())

    override fun launchReview(beforeRequest: () -> Boolean, onLaunched: () -> Unit, onFinished: () -> Unit,
        onUnavailable: (String) -> Unit, onError: (String) -> Unit) {
        val activity = owner.get()
        if (activity == null || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !online() || !safe()) {
            onUnavailable("foreground_or_network_unavailable")
            return
        }
        var done = false
        val timeout = Runnable { if (!done) { done = true; onError("timeout") } }
        fun finish(action: () -> Unit) {
            if (done) return
            done = true
            handler.removeCallbacks(timeout)
            action()
        }
        fun failed(error: Throwable) = finish {
            when (error) {
                is RuStoreReviewExists -> onUnavailable("already_rated")
                is RuStoreRequestLimitReached -> onUnavailable("rate_limit")
                is RuStoreInvalidReviewInfo -> onUnavailable("invalid_review_info")
                else -> when (error.javaClass.simpleName) {
                    "RuStoreNotInstalledException", "RuStoreOutdatedException", "RuStoreUserUnauthorizedException" ->
                        onUnavailable(error.javaClass.simpleName)
                    else -> onError(error.javaClass.simpleName)
                }
            }
        }
        handler.postDelayed(timeout, 30_000L)
        try {
            val manager = RuStoreReviewManagerFactory.create(activity.applicationContext)
            // Persist immediately before the SDK request. Fail closed if the write fails.
            if (!beforeRequest()) {
                finish { onUnavailable("save_failed") }
                return
            }
            manager.requestReviewFlow().addOnSuccessListener { info ->
                val current = owner.get()
                if (done) return@addOnSuccessListener
                if (current == null || !current.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !online() || !safe()) {
                    finish { onUnavailable("foreground_or_network_unavailable") }
                    return@addOnSuccessListener
                }
                try {
                    handler.removeCallbacks(timeout)
                    handler.postDelayed(timeout, 120_000L)
                    onLaunched()
                    manager.launchReviewFlow(info)
                        .addOnSuccessListener { finish(onFinished) }
                        .addOnFailureListener { failed(it) }
                } catch (error: Exception) { failed(error) }
            }.addOnFailureListener { failed(it) }
        } catch (error: Exception) { failed(error) }
    }
}
