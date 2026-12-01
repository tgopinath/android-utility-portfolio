package com.yourstudio.calculatorhub.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.yourstudio.calculatorhub.domain.TariffSlab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalculatorHubDataTest {
    private lateinit var db: CalculatorHubDatabase
    private lateinit var repo: CalculatorHubRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), CalculatorHubDatabase::class.java).allowMainThreadQueries().build()
        repo = CalculatorHubRepository(db)
    }
    @After fun tearDown() = db.close()

    @Test fun ageProfilesAreNotDuplicated() = runTest {
        assertTrue(repo.saveAgeProfile("Asha", LocalDate.parse("1995-03-04")))
        assertFalse(repo.saveAgeProfile("Asha ", LocalDate.parse("1995-03-04")))
        assertTrue(repo.saveAgeProfile("Asha", LocalDate.parse("1996-03-04")))
        assertEquals(2, repo.ageProfiles.first().size)
    }

    @Test fun tariffSaveByNameUpdates() = runTest {
        val slabs = listOf(TariffSlab(BigDecimal("100"), BigDecimal("3")), TariffSlab(null, BigDecimal("5.5")))
        repo.saveTariff("Home", slabs, BigDecimal("40"), BigDecimal("5"))
        repo.saveTariff("Home", slabs.take(1).map { it.copy(upTo = null) }, BigDecimal("60"), BigDecimal("0"))
        val all = repo.tariffs.first()
        assertEquals(1, all.size)
        val p = repo.toProfile(all.single())
        assertEquals(1, p.slabs.size); assertEquals(0, BigDecimal("60").compareTo(p.fixedCharge))
    }

    @Test fun slabCodecRoundTrip() {
        val slabs = listOf(TariffSlab(BigDecimal("50"), BigDecimal("1.5")), TariffSlab(null, BigDecimal("7")))
        assertEquals(slabs, SlabCodec.decode(SlabCodec.encode(slabs)))
    }

    @Test fun bmiHistoryAndEraser() = runTest {
        repo.saveBmi(175.0, 70.0, 22.9); repo.saveBmi(175.0, 72.0, 23.5)
        assertEquals(2, repo.bmiRecords.first().size)
        CalculatorHubEraser(db).eraseAll()
        assertTrue(repo.bmiRecords.first().isEmpty())
    }

    private class FakeProvider(var fail: Boolean = false) : ExchangeRateProvider {
        override val name = "Test"
        override suspend fun latest(): RateTable {
            if (fail) throw IOException("offline")
            return RateTable(name, "EUR", "2026-11-26", mapOf("USD" to "US Dollar", "INR" to "Indian Rupee", "EUR" to "Euro"),
                mapOf("EUR" to BigDecimal.ONE, "USD" to BigDecimal("1.1"), "INR" to BigDecimal("99")))
        }
    }

    @Test fun ratesCacheSurvivesFailedRefresh() = runTest {
        val provider = FakeProvider()
        val rates = ExchangeRateRepository(provider, db.currency())
        assertNull(rates.cached.first().table)
        assertTrue(rates.refresh().isSuccess)
        assertEquals(BigDecimal("99"), rates.cached.first().table!!.perBase["INR"])
        provider.fail = true
        assertTrue(rates.refresh().isFailure)
        val after = rates.cached.first()
        assertEquals("2026-11-26", after.table!!.date) // old rates still there, still labelled with their date
        assertEquals(3, after.table!!.perBase.size)
    }
}
