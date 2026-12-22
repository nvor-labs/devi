package org.vorkinn.devi.hosts

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface HostService {
    /** The Pis and servers on the tailnet, as they are now and then on each change. */
    fun hosts(): Flow<List<Host>>
}
