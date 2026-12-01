package com.yourstudio.calculatorhub.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yourstudio.calculatorhub.data.CachedRates
import com.yourstudio.calculatorhub.data.CalculatorHubRepository
import com.yourstudio.calculatorhub.data.ExchangeRateRepository
import com.yourstudio.calculatorhub.data.TariffProfile
import com.yourstudio.calculatorhub.domain.TariffSlab
import com.yourstudio.shared.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject

/** State for Calculator Hub tools that keep records (profiles, measurements, tariffs, cached rates). */
@HiltViewModel
class ToolsViewModel @Inject constructor(
    private val repo: CalculatorHubRepository,
    private val rates: ExchangeRateRepository,
    prefs: UserPreferencesRepository,
) : ViewModel() {
    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val use24h = prefs.preferences.map { it.use24HourClock }.state(false)

    val ageProfiles = repo.ageProfiles.state(emptyList())
    fun saveAgeProfile(name: String, dob: LocalDate, onResult: (Boolean) -> Unit) = viewModelScope.launch { onResult(repo.saveAgeProfile(name, dob)) }
    fun deleteAgeProfile(id: Long) = viewModelScope.launch { repo.deleteAgeProfile(id) }

    val bmiRecords = repo.bmiRecords.state(emptyList())
    fun saveBmi(h: Double, w: Double, bmi: Double) = viewModelScope.launch { repo.saveBmi(h, w, bmi) }
    fun deleteBmi(id: Long) = viewModelScope.launch { repo.deleteBmi(id) }

    val tariffs: StateFlow<List<TariffProfile>> = repo.tariffs.map { list -> list.mapNotNull { runCatching { repo.toProfile(it) }.getOrNull() } }.state(emptyList())
    fun saveTariff(name: String, slabs: List<TariffSlab>, fixed: BigDecimal, duty: BigDecimal) = viewModelScope.launch { repo.saveTariff(name, slabs, fixed, duty) }
    fun deleteTariff(id: Long) = viewModelScope.launch { repo.deleteTariff(id) }

    val cachedRates: StateFlow<CachedRates?> = rates.cached.state(null)
    private val _refreshing = MutableStateFlow(false)
    val refreshing = _refreshing.asStateFlow()
    private val _rateError = MutableStateFlow<String?>(null)
    val rateError = _rateError.asStateFlow()

    fun refreshRates() {
        if (_refreshing.value) return
        viewModelScope.launch {
            _refreshing.value = true
            _rateError.value = rates.refresh().exceptionOrNull()?.let { "Couldn't update rates. Check your internet connection." }
            _refreshing.value = false
        }
    }
}

private typealias Flow<T> = kotlinx.coroutines.flow.Flow<T>
