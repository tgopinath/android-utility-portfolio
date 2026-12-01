package com.yourstudio.calculatorhub.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

data class RateTable(val provider: String, val base: String, val date: String, val names: Map<String, String>, val perBase: Map<String, BigDecimal>)

/** Swap the implementation in AppModule to change provider. */
interface ExchangeRateProvider {
    val name: String
    suspend fun latest(): RateTable
}

/**
 * Frankfurter (https://frankfurter.dev): free, no key, European Central Bank reference
 * rates published once per working day (~30 currencies; no AED/SAR). Verified 2026-11-26.
 */
class FrankfurterProvider @Inject constructor() : ExchangeRateProvider {
    override val name = "European Central Bank via Frankfurter"
    private val baseUrl = "https://api.frankfurter.dev/v1"

    override suspend fun latest(): RateTable = withContext(Dispatchers.IO) {
        val names = JSONObject(get("$baseUrl/currencies"))
        val latest = JSONObject(get("$baseUrl/latest?base=EUR"))
        val rates = latest.getJSONObject("rates")
        val perBase = buildMap {
            put("EUR", BigDecimal.ONE)
            rates.keys().forEach { put(it, BigDecimal(rates.get(it).toString())) }
        }
        RateTable(name, latest.getString("base"), latest.getString("date"), names.keys().asSequence().associateWith { names.getString(it) }, perBase)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.setRequestProperty("Accept", "application/json")
        try {
            if (c.responseCode != 200) throw IOException("Rate service returned ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }
}

data class CachedRates(val table: RateTable?, val fetchedAt: Long?)

@Singleton
class ExchangeRateRepository @Inject constructor(private val provider: ExchangeRateProvider, private val dao: CurrencyDao) {
    val cached: Flow<CachedRates> = combine(dao.rates(), dao.meta()) { rates, meta ->
        if (rates.isEmpty() || meta == null) CachedRates(null, null)
        else CachedRates(RateTable(meta.provider, meta.base, meta.rateDate, rates.associate { it.code to it.name }, rates.associate { it.code to BigDecimal(it.perBase) }), meta.fetchedAt)
    }

    /** Downloads fresh rates; on failure the previous cache is untouched and the error is returned. */
    suspend fun refresh(): Result<Unit> = runCatching {
        val t = provider.latest()
        require(t.perBase.size > 1) { "The rate service returned no rates" }
        dao.replace(
            t.perBase.map { (code, v) -> CurrencyRateEntity(code, t.names[code] ?: code, v.toPlainString()) },
            CurrencyMetaEntity(provider = t.provider, base = t.base, rateDate = t.date, fetchedAt = System.currentTimeMillis()),
        )
    }
}
