package com.example.data.source

/**
 * Shared M3U catchup / timeshift URL template resolver supporting `default`, `append`,
 * `shift`, and `flussonic` template styles and standard IPTV time placeholders.
 */
object CatchupUrlResolver {

    fun resolve(
        baseUrl: String,
        catchupSourceTemplate: String,
        catchupStartEpoch: Long,
        catchupDurationMin: Int,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L
    ): String {
        val template = catchupSourceTemplate.trim()
        if (template.isEmpty()) return baseUrl

        val durationSec = catchupDurationMin.coerceAtLeast(1) * 60L
        val endEpoch = catchupStartEpoch + durationSec
        val offsetSec = (nowEpochSec - catchupStartEpoch).coerceAtLeast(0L)

        val expanded = template
            .replace("\${start}", catchupStartEpoch.toString())
            .replace("\${timestamp}", catchupStartEpoch.toString())
            .replace("\${utc}", catchupStartEpoch.toString())
            .replace("\${lutc}", nowEpochSec.toString())
            .replace("\${duration}", durationSec.toString())
            .replace("\${end}", endEpoch.toString())
            .replace("\${utcend}", endEpoch.toString())
            .replace("\${offset}", offsetSec.toString())

        return when {
            expanded.contains("://") -> expanded
            expanded.startsWith("?") || expanded.startsWith("&") -> {
                val queryPart = expanded.trimStart('?', '&')
                if (queryPart.isEmpty()) {
                    baseUrl
                } else {
                    val separator = if ('?' in baseUrl) "&" else "?"
                    baseUrl + separator + queryPart
                }
            }
            else -> expanded
        }
    }
}
