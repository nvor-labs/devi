package org.vorkinn.devi.devices

import org.testcontainers.containers.GenericContainer
import org.testcontainers.images.builder.Transferable

private const val PORT = 22
private const val SCREENSHOT = "/usr/local/sbin/kiosk-screenshot"

/**
 * The start of a PNG and then as much as a busy screen's has, of every value a byte can have, for whatever changes line
 * ends or characters on the way.
 */
private const val TAKE_PICTURE = """{ printf '\211PNG\r\n\032\n'; head -c 3000000 /dev/urandom; } | tee /tmp/picture.png"""

/** Like the tablets, admin may do everything as root. */
private const val SUDO = "#!/bin/sh\nexec \"\$@\"\n"

/** Tailscale lets a machine in without a key or a password. sshd does so for an account whose password is empty. */
private val START =
    """
    set -e
    adduser -D admin
    passwd -d admin
    mkdir -p /home/kiosk/.local/state/the-max-mix
    echo '{"deviceId":"$KITCHEN","secret":"${"0123456789abcdef".repeat(4)}"}' \
        > /home/kiosk/.local/state/the-max-mix/registry.json
    exec /usr/sbin/sshd -D -e -o PermitEmptyPasswords=yes
    """
        .trimIndent()

/**
 * The Pi of the tablet [KITCHEN], in a container which every test shares. Testcontainers removes it once the tests are
 * done.
 */
object TestTablet {
    private val container =
        GenericContainer("testcontainers/sshd:1.3.0")
            .withExposedPorts(PORT)
            .withCopyToContainer(executable(SUDO), "/usr/bin/sudo")
            // The image's entrypoint is `sh -c`. A single string would be split at its spaces.
            .withCommand(*arrayOf(START))
            .also { it.start() }

    val address: String = container.host
    val port: Int = container.firstMappedPort

    /** Has the tablet run [command] for a screenshot. */
    fun screenshotsAre(command: String = TAKE_PICTURE) =
        container.copyFileToContainer(executable("#!/bin/sh\n$command\n"), SCREENSHOT)

    fun hasNoScreenshots() = run("rm -f $SCREENSHOT")

    fun letsDeviIn(yes: Boolean) = run(if (yes) "passwd -d admin" else "echo admin:secret | chpasswd")

    /** The last picture it took. */
    fun picture(): ByteArray = container.copyFileFromContainer("/tmp/picture.png") { it.readAllBytes() }

    private fun run(script: String) {
        val result = container.execInContainer("sh", "-c", script)
        check(result.exitCode == 0) { result.stderr }
    }
}

private fun executable(script: String) = Transferable.of(script, "755".toInt(radix = 8))
