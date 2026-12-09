package app.pinnace.android.session

/**
 * Keeps the last Surface buffer visible until the decoder can present a picture from the
 * keyframe boundary after Host confirmation. Control and video have separate transport paths,
 * so a decoded frame that was already queued when the Host replied is insufficient.
 */
internal class LaunchReveal {
    private class Attempt(val id: Long) {
        var confirmedAtUs: Long? = null
        var keyframeUs: Long? = null
        var submitted = false
        var presented = false
    }

    @Volatile
    private var attempt: Attempt? = null

    val isHolding: Boolean get() = attempt != null

    @Synchronized
    fun hold(id: Long) {
        attempt = Attempt(id)
    }

    @Synchronized
    fun confirm(id: Long, nowUs: Long) {
        val current = attempt?.takeIf { it.id == id } ?: return
        current.confirmedAtUs = nowUs
    }

    fun onKeyframe(presentationTimeUs: Long) {
        if (attempt == null) return
        synchronized(this) {
            val current = attempt ?: return
            val confirmed = current.confirmedAtUs ?: return
            if (presentationTimeUs > confirmed && current.keyframeUs == null) {
                current.keyframeUs = presentationTimeUs
            }
        }
    }

    fun canSubmit(presentationTimeUs: Long): Boolean {
        if (attempt == null) return true
        synchronized(this) {
            val current = attempt ?: return true
            val keyframe = current.keyframeUs ?: return false
            if (presentationTimeUs < keyframe) return false
            current.submitted = true
            return true
        }
    }

    fun onPresented(presentationTimeUs: Long): Long? {
        if (attempt == null) return null
        synchronized(this) {
            val current = attempt ?: return null
            val keyframe = current.keyframeUs ?: return null
            if (!current.submitted || current.presented || presentationTimeUs < keyframe) return null
            current.presented = true
            return current.id
        }
    }

    @Synchronized
    fun finish(id: Long): Boolean {
        val current = attempt ?: return false
        if (current.id != id || !current.presented) return false
        attempt = null
        return true
    }

    @Synchronized
    fun retryPresentation(id: Long): Boolean {
        val current = attempt ?: return false
        if (current.id != id || !current.presented) return false
        current.presented = false
        return true
    }

    @Synchronized
    fun holdsPreviousPicture(id: Long): Boolean =
        attempt?.let { it.id == id && !it.submitted } == true

    @Synchronized
    fun cancel() {
        attempt = null
    }
}
