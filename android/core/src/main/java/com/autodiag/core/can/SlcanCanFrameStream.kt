package com.autodiag.core.can

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.TransportConnectionSession
import kotlinx.coroutines.flow.StateFlow
import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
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

    /** Current transport generation/state, exposed read-only for capture lifecycle handling. */
    val connectionSession: StateFlow<TransportConnectionSession> get() = transport.connectionSession

    private val job: Job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        var incomingJob: Job? = null
        try {
            transport.connectionSession.collect { session ->
                // Join the previous reader before touching the decoder. The generation
                // changes even when StateFlow conflates intermediate reconnect states.
                incomingJob?.cancelAndJoin()
                incomingJob = null
                decoder.reset()

                if (session.state == ConnectionState.CONNECTED) {
                    incomingJob = launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            transport.observeIncoming().collect { chunk ->
                                val timestamp = System.nanoTime()
                                val events = decoder.acceptEvents(chunk.toString(Charsets.US_ASCII), timestamp)
                                events.forEach { event ->
                                    when (event) {
                                        is SlcanParser.Event.Frame -> _frames.emit(event.frame)
                                        is SlcanParser.Event.Error -> _errors.emit(event)
                                    }
                                }
                            }
                        } finally {
                            // Drop unterminated bytes when this exact transport session ends.
                            decoder.reset()
                        }
                    }
                }
            }
        } finally {
            incomingJob?.cancel()
        }
    }

    fun stop() {
        // Cancelling the parent also cancels its session-scoped incoming collector.
        job.cancel()
    }
}
