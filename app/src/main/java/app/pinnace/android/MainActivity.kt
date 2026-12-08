package app.pinnace.android

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.geometry.Rect
import app.pinnace.android.ui.PinnaceApp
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
        setPictureInPictureParams(
            if (enabled) enabledParams() else disabledParams(),
        )
    }

    private fun enabledParams(): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
            .setAutoEnterEnabled(true)
            .setSeamlessResizeEnabled(true)
        val source = pipSourceRect?.takeIf { it.width >= 1f && it.height >= 1f } ?: return builder.build()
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
        val (numerator, denominator) = pipAspect(source.width, source.height)
        builder.setAspectRatio(Rational(numerator, denominator))
        return builder.build()
    }

    private fun disabledParams(): PictureInPictureParams =
        PictureInPictureParams.Builder()
            .setAutoEnterEnabled(false)
            .build()

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip.value = isInPictureInPictureMode
    }
}
