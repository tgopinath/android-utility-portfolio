package com.yourstudio.shared.ads

import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.yourstudio.shared.designsystem.theme.Portfolio

/**
 * Banner slot. It takes no space until an ad has loaded, and collapses again if loading
 * fails, so there is never an empty box on screen.
 */
@Composable
fun AdContainer(ads: AdsManager, modifier: Modifier = Modifier) {
    val allowed by ads.adsAllowed.collectAsStateWithLifecycle()
    val unitId = ads.bannerUnitId
    if (!allowed || unitId == null) return
    var loaded by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value.toInt()
        AnimatedVisibility(visible = true) {
            Column {
                if (loaded) Text("Advertisement", style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary, modifier = Modifier.padding(start = 16.dp, bottom = 2.dp))
                AndroidView(
                    modifier = Modifier.fillMaxWidth(),
                    factory = { ctx ->
                        AdView(ctx).apply {
                            adUnitId = unitId
                            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(ctx, widthDp))
                            adListener = object : AdListener() {
                                override fun onAdLoaded() { loaded = true }
                                override fun onAdFailedToLoad(error: LoadAdError) { loaded = false }
                            }
                            loadAd(ads.request())
                        }
                    },
                    update = { it.visibility = if (loaded) android.view.View.VISIBLE else android.view.View.GONE },
                    onRelease = { it.destroy() },
                )
            }
        }
    }
}

/**
 * Native ad card for discovery lists. Labelled "Ad" and styled differently from tool
 * cards so it can't be mistaken for app functionality. Hidden until loaded.
 */
@Composable
fun NativeAdCard(ads: AdsManager, modifier: Modifier = Modifier) {
    val allowed by ads.adsAllowed.collectAsStateWithLifecycle()
    val unitId = ads.nativeUnitId
    if (!allowed || unitId == null) return
    val context = LocalContext.current
    var nativeAd by remember { mutableStateOf<NativeAd?>(null) }
    DisposableEffect(unitId) {
        val loader = AdLoader.Builder(context, unitId)
            .forNativeAd { ad -> nativeAd?.destroy(); nativeAd = ad }
            .withAdListener(object : AdListener() { override fun onAdFailedToLoad(error: LoadAdError) { nativeAd = null } })
            .build()
        loader.loadAd(ads.request())
        onDispose { nativeAd?.destroy(); nativeAd = null }
    }
    val ad = nativeAd ?: return
    val textColor = Portfolio.colors.textPrimary.toArgb()
    val secondary = Portfolio.colors.textSecondary.toArgb()
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = Portfolio.colors.surfaceMuted, border = BorderStroke(1.dp, Portfolio.colors.border)) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            factory = { ctx ->
                NativeAdView(ctx).apply {
                    val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                    val badge = TextView(ctx).apply { text = "Ad"; setTextColor(secondary); textSize = 11f }
                    val headline = TextView(ctx).apply { setTextColor(textColor); textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD) }
                    val body = TextView(ctx).apply { setTextColor(secondary); textSize = 13f; maxLines = 2 }
                    val cta = TextView(ctx).apply { setTextColor(textColor); textSize = 13f; setPadding(0, 12, 0, 0) }
                    listOf(badge, headline, body, cta).forEach { column.addView(it) }
                    addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    headlineView = headline; bodyView = body; callToActionView = cta
                }
            },
            update = { view ->
                (view.headlineView as TextView).text = ad.headline
                (view.bodyView as TextView).text = ad.body.orEmpty()
                (view.callToActionView as TextView).text = ad.callToAction?.let { "$it ›" }.orEmpty()
                view.setNativeAd(ad)
            },
        )
    }
}
