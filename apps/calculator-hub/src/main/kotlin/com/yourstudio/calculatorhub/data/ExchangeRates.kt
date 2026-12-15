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
 * Frankfurter v2 (https://frankfurter.dev): free, no key. Reference rates from the ECB and other
 * central banks, about 160 world currencies (crypto and metals are left out). Each currency
 * carries its own publication date; the table shows the newest. Verified 2026-12-15: 161 currencies.
 */
class FrankfurterProvider @Inject constructor() : ExchangeRateProvider {
    override val name = "European Central Bank and other central banks via Frankfurter"
    private val baseUrl = "https://api.frankfurter.dev/v2"

    override suspend fun latest(): RateTable = withContext(Dispatchers.IO) {
        parse(get("$baseUrl/currencies"), get("$baseUrl/rates?base=EUR"))
    }

    companion object {
        /** Builds the table from the two v2 responses; only type "currency" is kept. */
        fun parse(currenciesJson: String, ratesJson: String): RateTable {
            val cur = org.json.JSONArray(currenciesJson)
            val names = mutableMapOf<String, String>()
            for (i in 0 until cur.length()) {
                val c = cur.getJSONObject(i)
                if (c.optString("type", "currency") == "currency") names[c.getString("iso_code")] = c.optString("name", c.getString("iso_code"))
            }
            val rates = org.json.JSONArray(ratesJson)
            val perBase = linkedMapOf("EUR" to BigDecimal.ONE)
            var date = ""
            for (i in 0 until rates.length()) {
                val r = rates.getJSONObject(i)
                val code = r.getString("quote")
                if (code !in names) continue
                val v = BigDecimal(r.get("rate").toString())
                if (v.signum() <= 0) continue
                perBase[code] = v
                r.optString("date").takeIf { it > date }?.let { date = it }
            }
            names.putIfAbsent("EUR", "Euro")
            return RateTable("European Central Bank and other central banks via Frankfurter", "EUR", date, names.filterKeys { it in perBase }, perBase)
        }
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
