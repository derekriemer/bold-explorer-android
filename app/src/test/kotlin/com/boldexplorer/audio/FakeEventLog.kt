package com.boldexplorer.audio

/** Records appends in memory so log writers can be tested without a Context or a file. */
class FakeEventLog(
    private val onAppend: (LogEntry) -> Unit,
) : LogSink {
    override fun append(entry: LogEntry) = onAppend(entry)
}
