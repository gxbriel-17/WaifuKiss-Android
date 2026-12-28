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

    override fun canLaunchReview(): String? {
        val activity = owner.get() ?: return "activity_missing"
        if (activity.isFinishing || activity.isDestroyed ||
            !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return "activity_not_resumed"
        if (!online()) return "offline"
        if (!safe()) return "unsafe_window"
        return null
    }

    override fun launchReview(
        beforeRequest: () -> Boolean, onRequest: () -> Unit, onLaunched: () -> Unit,
        onFinished: () -> Unit, onUnavailable: (String) -> Unit, onError: (String) -> Unit,
        onAlreadyRated: () -> Unit
    ) {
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
                is RuStoreReviewExists -> onAlreadyRated()
                is RuStoreRequestLimitReached -> onUnavailable("rate_limit")
                is RuStoreInvalidReviewInfo -> onUnavailable("invalid_review_info")
                else -> when (error.javaClass.simpleName) {
                    "RuStoreNotInstalledException", "RuStoreOutdatedException", "RuStoreUserUnauthorizedException" ->
                        onUnavailable(error.javaClass.simpleName)
                    else -> onError(error.javaClass.simpleName)
                }
            }
        }
        try {
            val failure = canLaunchReview()
            if (failure != null) { finish { onUnavailable(failure) }; return }
            val activity = owner.get() ?: run { finish { onUnavailable("activity_missing") }; return }
            val manager = RuStoreReviewManagerFactory.create(activity.applicationContext)
            if (!beforeRequest()) { finish { onUnavailable("save_failed") }; return }
            val request = manager.requestReviewFlow()
            onRequest()
            handler.postDelayed(timeout, 30_000L)
            request.addOnSuccessListener { info ->
                if (done) return@addOnSuccessListener
                val reason = canLaunchReview()
                if (reason != null) { finish { onUnavailable(reason) }; return@addOnSuccessListener }
                try {
                    handler.removeCallbacks(timeout)
                    handler.postDelayed(timeout, 120_000L)
                    val launch = manager.launchReviewFlow(info)
                    launch.addOnSuccessListener {
                        if (!done) {
                            onLaunched()
                            finish(onFinished)
                        }
                    }.addOnFailureListener { failed(it) }
                } catch (error: Exception) { failed(error) }
            }.addOnFailureListener { failed(it) }
        } catch (error: Exception) { failed(error) }
    }
}
