package com.autodiag.core.can

import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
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
        transport.observeIncoming().collect { chunk ->
            val timestamp = System.nanoTime()
            decoder.acceptEvents(chunk.toString(Charsets.US_ASCII), timestamp).forEach { event ->
                when (event) {
                    is SlcanParser.Event.Frame -> _frames.emit(event.frame)
                    is SlcanParser.Event.Error -> _errors.emit(event)
                }
            }
        }
    }

    fun stop() {
        job.cancel()
        decoder.reset()
    }
}
