package app.pinnace.android

import androidx.annotation.StringRes
import androidx.test.platform.app.InstrumentationRegistry

/**
 * The app's own wording for [id], in whatever language the device shows the app in. The UI tests
 * look their screens up by it rather than by English text, which is also what lets an
 * `assertDoesNotExist` mean something on a phone set to another language.
 */
internal fun appString(@StringRes id: Int): String =
    InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
