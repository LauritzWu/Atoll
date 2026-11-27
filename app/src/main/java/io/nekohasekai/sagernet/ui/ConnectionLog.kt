package io.nekohasekai.sagernet.ui

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

internal object ConnectionLog {
    private val colorCodes = Regex("""(?:\u001B\[|\[(?=[0-9;]+m))[0-9;]*m""")
    private val event = Regex("""^(TRACE|DEBUG|INFO|WARN|ERROR|FATAL|PANIC)\[\d+] \[(\d+) [^\]]+] (.+)$""")
    private val inboundDestination = Regex("""^inbound/.*?: .*?\binbound (?:packet )?connection to (.+)$""")
    private val mappedDomain = Regex("""^router: found (?:fakeip|reserve mapped) domain: (\S+)$""")
    private val sniffedDomain = Regex("""^router: sniffed protocol: [^,]+, domain: ([^,]+)(?:, .+)?$""")
    private val outbound = Regex("""^(?:outbound|endpoint)/([^\s:\[]+(?:\[.*?])?): outbound .*?\bconnection to (.+)$""")
    private val errorLevels = setOf("ERROR", "FATAL", "PANIC")
    private const val summaryLimit = 5
    private const val detailLimit = 40

    data class Details(
        val destination: String?,
        val domain: String?,
        val app: String?,
        val dns: List<String>,
        val rules: List<String>,
        val outbounds: List<String>,
        val errors: List<String>,
        val transferFinished: Boolean,
        val lines: List<String>,
    )

    fun idRange(line: String): IntRange? = event.matchEntire(line)?.groups?.get(2)?.range

    fun readTail(file: File, limit: Long = 50 * 1024L): String? = try {
        RandomAccessFile(file, "r").use { reader ->
            val length = reader.length()
            val start = (length - limit).coerceAtLeast(0)
            val beginsMidLine = start > 0 && run {
                reader.seek(start - 1)
                reader.read() != '\n'.code
            }
            reader.seek(start)
            val bytes = ByteArray((length - start).toInt())
            val count = reader.read(bytes).coerceAtLeast(0)
            val tail = String(bytes, 0, count, Charsets.UTF_8)
            colorCodes.replace(if (beginsMidLine) tail.substringAfter('\n', "") else tail, "")
        }
    } catch (_: IOException) {
        null
    }

    fun recent(log: String, limit: Int): List<Pair<String, Details>> =
        log.lines().asReversed().asSequence()
            .mapNotNull(event::matchEntire)
            .filter { line ->
                val message = line.groupValues[3]
                inboundDestination.matches(message) || outbound.matches(message)
            }
            .map { it.groupValues[2] }
            .distinct()
            .take(limit)
            .map { it to inspect(log, it) }
            .toList()

    fun inspect(log: String, id: String): Details {
        val entries = log.lineSequence()
            .mapNotNull { line -> event.matchEntire(line)?.takeIf { it.groupValues[2] == id } }
            .toList()
        val messages = entries.map { it.groupValues[3] }
        val outboundEvents = messages.mapNotNull(outbound::matchEntire)
        val dnsMessages = messages.filter { it.startsWith("dns: ") }.map { it.removePrefix("dns: ") }
        return Details(
            destination = messages.firstNotNullOfOrNull { inboundDestination.matchEntire(it)?.groupValues?.get(1) }
                ?: outboundEvents.firstOrNull()?.groupValues?.get(2),
            domain = messages.firstNotNullOfOrNull { sniffedDomain.matchEntire(it)?.groupValues?.get(1) }
                ?: messages.firstNotNullOfOrNull { mappedDomain.matchEntire(it)?.groupValues?.get(1) },
            app = messages.firstOrNull { it.startsWith("router: found package name: ") }
                ?.removePrefix("router: found package name: ")?.takeIf { it.isNotBlank() },
            dns = dnsMessages.filter { it.startsWith("selected ") }.ifEmpty {
                dnsMessages.filterNot { it.startsWith("match[") }
            }.distinct().takeLast(summaryLimit),
            rules = messages.filter { it.startsWith("router: match[") }
                .map { it.removePrefix("router: ") }.distinct().takeLast(summaryLimit),
            outbounds = outboundEvents.map { it.groupValues[1] }
                .distinct().takeLast(summaryLimit),
            errors = entries.filter { it.groupValues[1] in errorLevels }
                .map { it.groupValues[3] }.distinct().takeLast(summaryLimit),
            transferFinished = messages.any {
                it == "connection: connection upload finished" || it == "connection: connection download finished"
            },
            lines = entries.takeLast(detailLimit).map { it.value },
        )
    }
}
