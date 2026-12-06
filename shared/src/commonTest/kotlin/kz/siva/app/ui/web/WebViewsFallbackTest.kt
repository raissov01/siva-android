package kz.siva.app.ui.web

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class WebViewsFallbackTest {
    /** a platform whose cookie callback never fires must not keep the web screens in «clearing» for good */
    @Test fun clearingEndsByFallbackWhenThePlatformNeverCallsDone() = runTest {
        val d = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(d)
        try {
            WebViews.clear { /* the callback never fires */ }
            assertTrue(WebViews.clearing)
            advanceTimeBy(CLEAR_FALLBACK_TIMEOUT - 1)
            assertTrue(WebViews.clearing)
            advanceTimeBy(2)
            assertFalse(WebViews.clearing)
        } finally { Dispatchers.resetMain() }
    }
}

private const val CLEAR_FALLBACK_TIMEOUT = 10_000L
