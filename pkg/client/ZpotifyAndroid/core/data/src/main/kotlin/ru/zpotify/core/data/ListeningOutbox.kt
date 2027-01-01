package ru.zpotify.core.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

enum class ListeningResultStatus { ACCEPTED, RETRY_LATER, REJECTED }

const val MAX_LISTENING_OUTBOX_EVENTS: Int = 1000
const val MAX_LISTENING_BATCH_EVENTS: Int = 100

/**
 * Pure outbox reducer: ACCEPTED and REJECTED results remove sent events; RETRY_LATER, missing results,
 * and transport failures (null results) keep them. Oldest events beyond [MAX_LISTENING_OUTBOX_EVENTS]
 * are dropped when appending.
 */
fun reduceListeningOutbox(
    current: List<ListeningEvent>,
    incoming: List<ListeningEvent> = emptyList(),
    batchResults: Map<String, ListeningResultStatus>? = null,
): List<ListeningEvent> {
    val filtered =
        if (batchResults == null) {
            current
        } else {
            current.filter { event -> batchResults[event.eventId] !in REMOVING_STATUSES }
        }
    if (incoming.isEmpty() && filtered.size == current.size) return filtered
    return (filtered + incoming)
        .distinctBy { it.eventId }
        .takeLast(MAX_LISTENING_OUTBOX_EVENTS)
}

fun outboxBatchHasRemaining(
    batch: List<ListeningEvent>,
    remaining: List<ListeningEvent>,
): Boolean {
    val remainingIds = remaining.mapTo(HashSet()) { it.eventId }
    return batch.any { it.eventId in remainingIds }
}

private val REMOVING_STATUSES = setOf(ListeningResultStatus.ACCEPTED, ListeningResultStatus.REJECTED)

/**
 * Account-scoped persistent outbox. Each account gets its own JSON file in [rootDir], written atomically
 * (temp file + rename) on [ioDispatcher]. All public methods are safe to call from any thread and never
 * perform disk IO on the caller's thread.
 */
@Suppress("TooManyFunctions")
class ListeningOutboxStore(
    private val rootDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()
    private var activeAccount: String? = null
    private var events: List<ListeningEvent> = emptyList()

    fun accountFile(accountKey: String): File = File(rootDir, outboxFileName(accountKey))

    suspend fun activate(accountKey: String): List<ListeningEvent> =
        mutex.withLock {
            val loaded = withContext(ioDispatcher) { readFile(accountKey) }.takeLast(MAX_LISTENING_OUTBOX_EVENTS)
            activeAccount = accountKey
            events = loaded
            loaded
        }

    suspend fun currentAccount(): String? = mutex.withLock { activeAccount }

    suspend fun snapshot(): List<ListeningEvent> = mutex.withLock { events.toList() }

    suspend fun peekBatch(maxCount: Int = MAX_LISTENING_BATCH_EVENTS): List<ListeningEvent> =
        mutex.withLock { events.take(maxCount) }

    suspend fun enqueue(incoming: List<ListeningEvent>) {
        if (incoming.isEmpty()) return
        mutex.withLock {
            val account = activeAccount ?: return@withLock
            withContext(ioDispatcher) {
                val updated = reduceListeningOutbox(current = events, incoming = incoming)
                persistFile(account, updated)
                events = updated
            }
        }
    }

    /**
     * Applies batch results for [accountKey]. Returns true if events from [batch] remain queued
     * (or if the transport failed with null [batchResults]). Stale responses for a previous account
     * are ignored and return false.
     */
    suspend fun applyBatchResult(
        accountKey: String,
        batch: List<ListeningEvent>,
        batchResults: Map<String, ListeningResultStatus>?,
    ): Boolean =
        mutex.withLock {
            if (activeAccount != accountKey) return@withLock false
            if (batchResults == null) return@withLock true
            withContext(ioDispatcher) {
                val updated = reduceListeningOutbox(current = events, batchResults = batchResults)
                if (updated.size != events.size) persistFile(accountKey, updated)
                events = updated
                outboxBatchHasRemaining(batch, updated)
            }
        }

    suspend fun clearAccount(accountKey: String) {
        mutex.withLock {
            withContext(ioDispatcher) {
                accountFile(accountKey).delete()
                tempFile(accountKey).delete()
            }
            if (activeAccount == accountKey) {
                activeAccount = null
                events = emptyList()
            }
        }
    }

    private fun tempFile(accountKey: String): File = File(rootDir, outboxFileName(accountKey) + ".tmp")

    private fun readFile(accountKey: String): List<ListeningEvent> {
        val file = accountFile(accountKey)
        if (!file.isFile) return emptyList()
        return try {
            ListeningOutboxJson.decode(file.readText(Charsets.UTF_8))
        } catch (_: IOException) {
            emptyList()
        }
    }

    @Suppress("SwallowedException")
    private fun persistFile(
        accountKey: String,
        events: List<ListeningEvent>,
    ) {
        try {
            rootDir.mkdirs()
            val target = accountFile(accountKey)
            val temp = tempFile(accountKey)
            temp.writeText(ListeningOutboxJson.encode(events), Charsets.UTF_8)
            moveAtomic(temp, target)
        } catch (_: IOException) {
            // Analytics persistence is best-effort and must never affect playback.
        }
    }

    @Suppress("SwallowedException")
    private fun moveAtomic(
        temp: File,
        target: File,
    ) {
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}

private const val HASH_BYTES = 16
private const val BYTE_MASK = 0xFF

internal fun outboxFileName(accountKey: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(accountKey.toByteArray(Charsets.UTF_8))
    val hex = digest.take(HASH_BYTES).joinToString("") { byte -> "%02x".format(byte.toInt() and BYTE_MASK) }
    return "playback-outbox-$hex.json"
}
