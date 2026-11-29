package io.github.tianli0.switchtether.data

import android.util.AtomicFile
import io.github.tianli0.switchtether.remote.protocol.ProtocolJson
import io.github.tianli0.switchtether.security.BlobCipher
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** Pending text is scoped to the original pairing and session, and survives UI process death. */
class OutgoingJournal(
    private val dir: File,
    private val cipher: BlobCipher,
    private val pairing: suspend () -> Pairing?,
) {
    data class Pairing(val serverId: String, val deviceId: String)

    @Serializable
    data class Text(val commandId: String, val text: String, val afterSeq: Long)

    private val lock = Mutex()
    private var generation = 0

    suspend fun bind(sessionId: String): Conversation? = lock.withLock {
        val owner = pairing() ?: return null
        Conversation(owner, sessionId, generation)
    }

    inner class Conversation internal constructor(
        private val owner: Pairing,
        sessionId: String,
        private val version: Int,
    ) {
        private val aad = "switchtether-outbox:v1\n" + owner.serverId + "\n" + owner.deviceId + "\n" + sessionId
        private val file = AtomicFile(File(serverDir(owner.serverId), SessionCache.safe(aad) + ".bin"))

        private suspend fun <T> access(block: () -> T): T = withContext(Dispatchers.IO) {
            lock.withLock {
                check(version == generation && pairing() == owner)
                block()
            }
        }

        private fun read(): List<Text> {
            val encrypted = try {
                file.readFully()
            } catch (_: java.io.FileNotFoundException) {
                return emptyList()
            }
            val plain = checkNotNull(cipher.open(encrypted, aad.toByteArray()))
            return ProtocolJson.decodeFromString<List<Text>>(plain.decodeToString())
        }

        suspend fun load(): List<Text> = access { read() }

        suspend fun put(text: Text, replacing: String = text.commandId) = access {
            val entries = read().toMutableList()
            val index = entries.indexOfFirst { it.commandId == replacing }
            if (index >= 0) entries[index] = text
            else {
                check(entries.size < 100)
                entries.add(text)
            }
            write(entries)
        }

        suspend fun remove(commandIds: Set<String>) = access {
            val before = read()
            val after = before.filterNot { it.commandId in commandIds }
            if (before.size != after.size) write(after)
        }

        private fun write(entries: List<Text>) {
            if (entries.isEmpty()) {
                file.delete()
                return
            }
            val encoded = ProtocolJson.encodeToString(entries).encodeToByteArray()
            val encrypted = checkNotNull(cipher.seal(encoded, aad.toByteArray()))
            val stream = file.startWrite()
            try {
                stream.write(encrypted)
                file.finishWrite(stream)
            } catch (e: IOException) {
                file.failWrite(stream)
                throw e
            }
        }
    }

    suspend fun forget(serverId: String) = withContext(Dispatchers.IO) {
        lock.withLock { serverDir(serverId).deleteRecursively() }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock {
            generation++
            cipher.destroy()
            dir.deleteRecursively()
        }
    }

    private fun serverDir(serverId: String) = File(dir, SessionCache.safe(serverId))
}
