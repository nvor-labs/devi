package org.vorkinn.devi.devices

import org.testcontainers.containers.GenericContainer
import org.testcontainers.images.builder.Transferable

private const val PORT = 22
private const val SCREENSHOT = "/usr/local/sbin/kiosk-screenshot"
private const val UPDATE = "/usr/local/sbin/kiosk-update"
private const val SYSTEMCTL = "/usr/bin/systemctl"

/** What the tablet was told to run, a command on each line. */
private const val RAN = "/tmp/ran"
private const val STATE = "/home/kiosk/.local/state/the-max-mix"

/**
 * The start of a PNG and then as much as a busy screen's has, of every value a byte can have, for whatever changes line
 * ends or characters on the way.
 */
private const val TAKE_PICTURE =
    """{ printf '\211PNG\r\n\032\n'; head -c 3000000 /dev/urandom; } | tee /tmp/picture.png"""

/** Like the tablets, nikolai may do everything as root. */
private const val SUDO = """exec "$@""""

/** Tailscale lets a machine in without a key or a password. sshd does so for an account whose password is empty. */
private val START =
    """
    set -e
    adduser -D nikolai
    passwd -d nikolai
    mkdir -p $STATE
    exec /usr/sbin/sshd -D -e -o PermitEmptyPasswords=yes
    """
        .trimIndent()

/** What [KITCHEN] is called in the dev environment, which its Pi keeps in another file. */
const val KITCHEN_ON_DEV = "5e6f7a8b9c0d"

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
    fun screenshotsAre(command: String = TAKE_PICTURE) = container.copyFileToContainer(executable(command), SCREENSHOT)

    /** A tablet which has only ever been on dev has no [production] ID. */
    fun isRegistered(production: Boolean) {
        val registry = """{"deviceId":"$KITCHEN","secret":"${"0123456789abcdef".repeat(4)}"}"""
        run("cd $STATE && ${if (production) "echo '$registry' >" else "rm -f"} registry.json")
        run("""cd $STATE && echo '{"deviceId":"$KITCHEN_ON_DEV"}' > setup-done.json""")
    }

    fun hasNoScreenshots() = run("rm -f $SCREENSHOT")

    /** Has the tablet run [command] to say what its channel has, and forgets what it [ran]. */
    fun updatesAre(command: String) {
        run("rm -f $RAN")
        container.copyFileToContainer(executable(noting("kiosk-update") + command), UPDATE)
    }

    fun hasNoUpdates() = run("rm -f $UPDATE")

    fun startsServices(yes: Boolean) =
        container.copyFileToContainer(
            executable(noting("systemctl") + "exit ${if (yes) 0 else 1}"),
            SYSTEMCTL,
        )

    /** The update commands it has run, in order. */
    fun ran(): List<String> =
        container.execInContainer("sh", "-c", "cat $RAN 2> /dev/null").stdout.lines().filter { it.isNotEmpty() }

    fun letsDeviIn(yes: Boolean) = run(if (yes) "passwd -d nikolai" else "echo nikolai:secret | chpasswd")

    /** The last picture it took. */
    fun picture(): ByteArray = container.copyFileFromContainer("/tmp/picture.png") { it.readAllBytes() }

    private fun run(script: String) {
        val result = container.execInContainer("sh", "-c", script)
        check(result.exitCode == 0) { result.stderr }
    }
}

/** Has a script note that it ran as [name], and with what. */
private fun noting(name: String) = """echo "$name $*" >> $RAN""" + "\n"

private fun executable(script: String) = Transferable.of("#!/bin/sh\n$script\n", "755".toInt(radix = 8))
