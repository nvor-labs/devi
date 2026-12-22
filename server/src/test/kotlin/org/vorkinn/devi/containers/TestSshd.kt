package org.vorkinn.devi.containers

import org.testcontainers.containers.GenericContainer
import org.testcontainers.images.builder.Transferable

private const val PORT = 22

/**
 * What a host runs instead of whatever the key's holder asks for: here it takes note of it, and answers as Docker
 * would.
 */
private val RESTART =
    """
    #!/bin/sh
    echo "${'$'}SSH_ORIGINAL_COMMAND" >> /tmp/asked
    case "${'$'}SSH_ORIGINAL_COMMAND" in
        slow) sleep 60 ;;
        dropped) kill ${'$'}PPID ;;
        missing) echo 'Error response from daemon: No such container: missing' >&2; exit 1 ;;
        silent) exit 1 ;;
        *) echo "${'$'}SSH_ORIGINAL_COMMAND" ;;
    esac
    """
        .trimIndent()

/** The user has to have a password for sshd to let it in, even with a key. */
private val START =
    """
    set -e
    adduser -D devi-restart
    echo "devi-restart:${'$'}(head -c 32 /dev/urandom | base64)" | chpasswd
    ssh-keygen -q -t ed25519 -N '' -f /tmp/key
    ssh-keygen -q -t ed25519 -N '' -f /tmp/other-key
    mkdir -p /home/devi-restart/.ssh
    echo "restrict,command=\"/usr/local/bin/devi-restart\" ${'$'}(cat /tmp/key.pub)" > /home/devi-restart/.ssh/authorized_keys
    exec /usr/sbin/sshd -D -e
    """
        .trimIndent()

/**
 * A host which lets a key restart containers and nothing else, in a container which every test shares. Testcontainers
 * removes it once the tests are done.
 */
object TestSshd {
    private val container =
        GenericContainer("testcontainers/sshd:1.3.0")
            .withExposedPorts(PORT)
            .withCopyToContainer(Transferable.of(RESTART, "755".toInt(radix = 8)), "/usr/local/bin/devi-restart")
            // The image's entrypoint is `sh -c`. A single string would be split at its spaces.
            .withCommand(*arrayOf(START))
            .also { it.start() }

    /** The host as Devi is told of it, or with a [hostKey] or a [privateKey] which isn't the right one. */
    fun host(hostKey: String = hostKey(), privateKey: String = "key", port: Int = container.firstMappedPort) =
        RestartHost(container.host, hostKey, read("/tmp/$privateKey").toByteArray(), port)

    /** The public key of one of the host's own key pairs, or of the user's. */
    fun publicKey(path: String) = read("$path.pub")

    fun forget() {
        container.execInContainer("rm", "-f", "/tmp/asked")
    }

    /** Everything a client has asked for since [forget]. */
    fun asked(): List<String> = read("/tmp/asked").lines().filter { it.isNotEmpty() }

    private fun hostKey() = publicKey("/etc/ssh/ssh_host_ed25519_key")

    private fun read(path: String): String = container.execInContainer("cat", path).stdout
}
