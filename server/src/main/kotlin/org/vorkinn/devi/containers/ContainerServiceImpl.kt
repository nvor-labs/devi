package org.vorkinn.devi.containers

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.transform

/** Each minute a host reports all its containers one by one, which this sends the app as a list or two. */
private val MIN_INTERVAL = 1.seconds

class ContainerServiceImpl(private val containers: StateFlow<List<Container>>) : ContainerService {
    override fun containers(): Flow<List<Container>> = containers.transform {
        emit(it)
        // Whatever changes meanwhile comes as one, as a StateFlow skips to its latest value.
        delay(MIN_INTERVAL)
    }
}
