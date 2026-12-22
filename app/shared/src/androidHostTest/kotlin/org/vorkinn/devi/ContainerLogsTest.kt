package org.vorkinn.devi

import kotlin.test.assertEquals
import org.junit.Test
import org.vorkinn.devi.devices.DeviceEnvironment

private const val LAST_HOUR = "&g0.range_input=1h&g0.relative_time=last_1_hour"

class ContainerLogsTest {

    @Test
    fun `links to the last hour of what a container logged, by its name alone`() {
        assertEquals(
            "https://logs.countdown.run/select/vmui/#/?query=%7Bservice%3D%22redis%22%7D$LAST_HOUR",
            container("redis", host = "countdown-prod").logsUrl(),
        )
    }

    @Test
    fun `links to dev's VictoriaLogs for a container in dev`() {
        assertEquals(
            "https://logs.countdown.build/select/vmui/#/?query=%7Bservice%3D%22redis%22%7D$LAST_HOUR",
            container("redis", host = "nikolai-server", environment = DeviceEnvironment.DEV).logsUrl(),
        )
    }

    @Test
    fun `keeps a name's quotes, backslashes and other odd characters inside the filter`() {
        val query = "%7Bservice%3D%22a%5C%22b%5C%5Cc%20d%26e%23f%2B%C3%A9%22%7D"

        assertEquals(
            "https://logs.countdown.run/select/vmui/#/?query=$query$LAST_HOUR",
            container("""a"b\c d&e#f+é""").logsUrl(),
        )
    }
}
