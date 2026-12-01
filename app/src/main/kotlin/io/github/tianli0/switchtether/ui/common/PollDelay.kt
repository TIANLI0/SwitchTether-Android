package io.github.tianli0.switchtether.ui.common

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The wait between two polls of a page whose visibility is this flow (true while started).
 *
 * Waits [millis], or until the page is hidden, and then for as long as it stays hidden, so a page
 * left in the back stack or behind the home screen stops asking the computer, and one shown again
 * polls at once instead of finishing the old wait.
 */
suspend fun StateFlow<Boolean>.pollDelay(millis: Long) {
    withTimeoutOrNull(millis) { first { !it } }
    first { it }
}
