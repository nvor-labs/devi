package org.vorkinn.devi.hosts

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import org.slf4j.LoggerFactory

private val FETCH_INTERVAL = 30.seconds

/** @param fetch asks for the hosts, which it does again and again for as long as someone is watching them */
class HostServiceImpl(private val fetch: suspend () -> List<Host>) : HostService {
    private val log = LoggerFactory.getLogger(HostServiceImpl::class.java)

    override fun hosts(): Flow<List<Host>> = flow {
        while (true) {
            fetchOrNull()?.let { emit(it) }
            delay(FETCH_INTERVAL)
        }
    }
        .distinctUntilChanged()

    @Suppress("TooGenericExceptionCaught") // Whatever fails, it has to be tried again.
    private suspend fun fetchOrNull(): List<Host>? =
        try {
            fetch()
        } catch (e: Exception) {
            // A lost connection can look like a cancellation, so only stop if it's this coroutine that was cancelled.
            currentCoroutineContext().ensureActive()
            log.error("Couldn't fetch the hosts", e)
            null
        }
}
