package app.pinnace.android

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.geometry.Rect
import app.pinnace.android.ui.PinnaceApp
import app.pinnace.android.ui.remote.PipAspectThrottle
import app.pinnace.android.ui.remote.PipAspectThrottle.Decision
import app.pinnace.android.ui.remote.PipController
import app.pinnace.android.ui.remote.pipAspect
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * One activity. The remote screen asks it for picture-in-picture while a display is streaming;
 * automatic entry lets the system animate the home gesture into the PiP window, and the activity
 * and the video Surface survive the switch because the configuration changes are handled here.
 */
class MainActivity : ComponentActivity(), PipController {

    private val pip = MutableStateFlow(false)
    override val inPictureInPicture: StateFlow<Boolean> = pip.asStateFlow()

    private var pipSourceRect: Rect? = null

    /** Keeps aspect-ratio updates inside the system's picture-in-picture quota. */
    private val throttle = PipAspectThrottle()

    /** The aspect ratio waiting for the quota interval to pass, if one came too soon. */
    private var pendingAspect: Pair<Int, Int>? = null
    private val handler = Handler(Looper.getMainLooper())
    private val applyPending = Runnable {
        val aspect = pendingAspect ?: return@Runnable
        pendingAspect = null
        throttle.applied(aspect, SystemClock.uptimeMillis())
        push(enabledParams(aspect))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PinnaceApp(
                container = (application as PinnaceApplication).container,
                pip = this,
            )
        }
    }

    override fun setPictureInPicture(enabled: Boolean, sourceRect: Rect?) {
        // The composition can be disposed while the activity is being destroyed, as when the PiP
        // window is closed; there is nothing left to configure then.
        if (isDestroyed) return
        pipSourceRect = sourceRect
        val aspect = if (enabled) aspectOf(sourceRect) else null

        when (val decision = throttle.request(enabled, aspect, SystemClock.uptimeMillis())) {
            Decision.Unchanged -> {
                // This request matches what the system holds; drop a change still waiting.
                handler.removeCallbacks(applyPending)
                pendingAspect = null
            }

            Decision.ApplyNow -> {
                handler.removeCallbacks(applyPending)
                pendingAspect = null
                push(if (enabled) enabledParams(aspect) else disabledParams())
            }

            is Decision.ApplyAfter -> {
                pendingAspect = aspect
                handler.removeCallbacks(applyPending)
                handler.postDelayed(applyPending, decision.delayMs)
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(applyPending)
        pendingAspect = null
        super.onDestroy()
    }

    private fun aspectOf(sourceRect: Rect?): Pair<Int, Int>? =
        sourceRect
            ?.takeIf { it.width >= 1f && it.height >= 1f }
            ?.let { pipAspect(it.width, it.height) }

    private fun enabledParams(aspect: Pair<Int, Int>?): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAutoEnterEnabled(true)
            .setSeamlessResizeEnabled(true)
        val source = pipSourceRect?.takeIf { it.width >= 1f && it.height >= 1f }
        if (source != null) {
            // The hint is in screen coordinates; the picture rect is in window coordinates.
            val location = IntArray(2)
            window.decorView.getLocationOnScreen(location)
            builder.setSourceRectHint(
                android.graphics.Rect(
                    location[0] + source.left.roundToInt(),
                    location[1] + source.top.roundToInt(),
                    location[0] + source.right.roundToInt(),
                    location[1] + source.bottom.roundToInt(),
                ),
            )
        }
        if (aspect != null) {
            builder.setAspectRatio(Rational(aspect.first, aspect.second))
        }
        return builder.build()
    }

    private fun disabledParams(): PictureInPictureParams =
        PictureInPictureParams.Builder()
            .setAutoEnterEnabled(false)
            .build()

    /**
     * Hands [params] to the system. The system refuses aspect-ratio changes beyond its quota and
     * reports that through an [IllegalStateException]; the previous params stay in force, and the
     * refusal must not take the session down.
     */
    private fun push(params: PictureInPictureParams) {
        try {
            setPictureInPictureParams(params)
        } catch (refused: IllegalStateException) {
            Log.w(TAG, "Picture-in-picture params refused", refused)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip.value = isInPictureInPictureMode
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
