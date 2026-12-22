package org.vorkinn.devi.devices

import kotlin.test.Test
import kotlin.test.assertEquals

class UpdateReportTest {

    private fun result(result: String, latest: String? = "v2.139.0-beta+1ada1d2") =
        updateResult(
            """
            {
              "channel": "beta",
              "current": "v2.138.0+5e8c0aa",
              "installed": null,
              "failed": null,
              "busy": false,
              "offeredAt": null,
              "result": "$result",
              "latest": ${latest?.let { "\"$it\"" }}
            }
            """
        )

    @Test
    fun `says what the tablet does, with the version as people know it`() {
        assertEquals(UpdateResult.UpToDate, result("up-to-date"))
        assertEquals(UpdateResult.Installing("v2.139.0-beta"), result("available"))
        assertEquals(UpdateResult.Installed("v2.139.0-beta"), result("installed"))
    }

    @Test
    fun `says why the tablet installs nothing`() {
        assertEquals(
            UpdateResult.Refused("v2.139.0-beta failed on this tablet before, so it isn't installed again"),
            result("failed"),
        )
        assertEquals(
            UpdateResult.Refused("There is no version on this tablet's channel yet"),
            result("none", latest = null),
        )
        assertEquals(
            UpdateResult.Refused("The tablet couldn't reach the updates on GitHub"),
            result("unreachable", latest = null),
        )
    }

    @Test
    fun `claims no more than that it has started when it can't tell`() {
        assertEquals(UpdateResult.Started, updateResult(""))
        assertEquals(UpdateResult.Started, updateResult("""{"result": "avail"""))
        assertEquals(UpdateResult.Started, result("postponed"))
        assertEquals(UpdateResult.Started, result("available", latest = null))
    }
}
