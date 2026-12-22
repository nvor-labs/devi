package org.vorkinn.devi.containers

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface ContainerService {
    /** The containers on every environment's host the server follows, as they are now and then on each change. */
    fun containers(): Flow<List<Container>>
}
