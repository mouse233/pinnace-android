package app.pinnace.android.ui.connect

import app.pinnace.android.session.AdmissionState
import app.pinnace.android.ui.remote.LauncherLoadingStage
import app.pinnace.core.ffi.HostInfo
import app.pinnace.core.ffi.HostPlatform
import app.pinnace.core.ffi.MacUser
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectStartupProgressTest {

    @Test
    fun `startup progress advances monotonically through admission, session start, and launcher prep`() {
        val user = MacUser(name = "Ann", picture = null, computerName = "Ann's Mac")
        val admitted = AdmissionState.Admitted(
            HostInfo(
                computerName = "Ann's Mac",
                platform = HostPlatform.MACOS,
                version = "0.1.7",
                features = emptyList(),
                agentProviders = emptyList(),
                controller = null,
                locked = null,
            ),
        )
        val sequence = listOf(
            startupProgress(null, null),
            startupProgress(AdmissionState.Connecting, null),
            startupProgress(AdmissionState.WaitingForHost, null),
            startupProgress(AdmissionState.CheckingCode(1), null),
            startupProgress(AdmissionState.AwaitingPassword(user, rejected = false), null),
            startupProgress(admitted, null),
            startupProgress(admitted, SessionStartupStage.StartingSession),
            startupProgress(
                admitted,
                SessionStartupStage.LoadingLauncher(LauncherLoadingStage.SessionReady),
            ),
            startupProgress(
                admitted,
                SessionStartupStage.LoadingLauncher(LauncherLoadingStage.Contents),
            ),
            startupProgress(
                admitted,
                SessionStartupStage.LoadingLauncher(LauncherLoadingStage.Icons),
            ),
            startupProgress(
                admitted,
                SessionStartupStage.LoadingLauncher(LauncherLoadingStage.Previews),
            ),
            startupProgress(
                admitted,
                SessionStartupStage.LoadingLauncher(LauncherLoadingStage.Decoding),
            ),
        )

        sequence.forEach { value ->
            assertTrue("progress $value is within (0, 1]", value > 0f && value <= 1f)
        }
        for (i in 1 until sequence.size) {
            assertTrue(
                "stage $i (${sequence[i]}) must not regress from ${sequence[i - 1]}",
                sequence[i] >= sequence[i - 1],
            )
        }
        assertTrue(
            "launcher loading must advance beyond session start",
            sequence.last() > startupProgress(admitted, SessionStartupStage.StartingSession),
        )
    }
}
