package com.mindunlock.app.data.repository

/** A bare host always uses TLS. Legacy LAN HTTP must be typed explicitly. */
internal object SyncEndpointPolicy {
    private val label = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

    fun baseUrl(input: String, port: Int): String {
        val raw = input.trim()
        val scheme = when {
            raw.startsWith("https://", ignoreCase = true) -> "https"
            raw.startsWith("http://", ignoreCase = true) -> "http"
            raw.contains("://") -> throw IllegalArgumentException("فقط HTTP یا HTTPS پشتیبانی می‌شود.")
            else -> "https"
        }
        val host = cleanHost(raw).lowercase()
        require(port in 1..65535) { "پورت باید بین ۱ تا ۶۵۵۳۵ باشد." }
        require(host.length in 1..253 && host.split('.').all { label.matches(it) }) {
            "نام میزبان یا نشانی IPv4 را بدون پورت، مسیر یا اطلاعات ورود وارد کنید."
        }
        if (scheme == "http") {
            require(privateV4(host) || host.endsWith(".local")) {
                "برای HTTP فقط نشانی خصوصی IPv4 یا نام محلی با پسوند local مجاز است."
            }
        }
        return "$scheme://$host:$port"
    }

    fun privateV4(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        val numbers = parts.map {
            val n = it.toIntOrNull() ?: return false
            if (n !in 0..255 || it != n.toString()) return false
            n
        }
        return numbers[0] == 10 || (numbers[0] == 172 && numbers[1] in 16..31) ||
            (numbers[0] == 192 && numbers[1] == 168)
    }

    fun cleanHost(input: String): String = input.trim()
        .replaceFirst(Regex("(?i)^https?://"), "")
        .removeSuffix("/")
}
