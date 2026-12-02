package com.nanoterm.app.session

import com.nanoterm.ssh.HostKeyPrompt
import com.nanoterm.ssh.PresentedHostKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Bridges the SSH transport thread (which must block during key exchange) and the UI dialog
 * asking the user to trust a new host key. Unanswered prompts time out as "not trusted".
 */
class HostKeyBroker {
    class Request(val key: PresentedHostKey, internal val answer: CompletableFuture<Boolean>) {
        fun respond(trust: Boolean) { answer.complete(trust) }
    }

    private val _pending = MutableStateFlow<Request?>(null)
    val pending: StateFlow<Request?> = _pending

    private val lock = Any()

    val prompt = HostKeyPrompt { key ->
        // One dialog at a time; concurrent connections queue here.
        synchronized(lock) {
            val request = Request(key, CompletableFuture())
            _pending.value = request
            try {
                request.answer.get(3, TimeUnit.MINUTES)
            } catch (e: Exception) {
                false
            } finally {
                _pending.compareAndSet(request, null)
            }
        }
    }
}
