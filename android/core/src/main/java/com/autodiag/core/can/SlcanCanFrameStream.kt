package com.autodiag.core.can

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Bridges WiCAN SLCAN byte chunks into decoded frames and explicit parser diagnostics. */
class SlcanCanFrameStream(
    private val transport: WiCanTransport,
    scope: CoroutineScope
) {
    private val decoder = SlcanCodec.StreamDecoder()
    private val _frames = MutableSharedFlow<CanFrame>(extraBufferCapacity = 512)
    val frames: SharedFlow<CanFrame> = _frames.asSharedFlow()
    private val _errors = MutableSharedFlow<SlcanParser.Event.Error>(extraBufferCapacity = 64)
    val errors: SharedFlow<SlcanParser.Event.Error> = _errors.asSharedFlow()

    private val job: Job = scope.launch {
        transport.connectionSession.collectLatest { session ->
            // The generation is monotonic, so a fast DISCONNECTED/RECONNECTING ->
            // CONNECTED sequence cannot hide the session boundary through StateFlow conflation.
            decoder.reset()
            if (session.state != ConnectionState.CONNECTED) {
                return@collectLatest
            }

            try {
                transport.observeIncoming().collect { chunk ->
                    val timestamp = System.nanoTime()
                    decoder.acceptEvents(chunk.toString(Charsets.US_ASCII), timestamp).forEach { event ->
                        when (event) {
                            is SlcanParser.Event.Frame -> _frames.emit(event.frame)
                            is SlcanParser.Event.Error -> _errors.emit(event)
                        }
                    }
                }
            } finally {
                // A cancelled collector is the end of one transport session. Drop any
                // unterminated bytes so they can never be joined to a later TCP session.
                decoder.reset()
            }
        }
    }

    fun stop() {
        // The coroutine owns the decoder; its finally block performs the reset.
        job.cancel()
    }
}
