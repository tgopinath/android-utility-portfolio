# AdMob setup

Debug builds always use Google's published test IDs. Release builds read real IDs from Gradle properties
**outside the repo** (`~/.gradle/gradle.properties`). A missing unit ID means that ad format is simply not shown.

```properties
# ~/.gradle/gradle.properties — one block per app key (calculatorhub, lifeorganizer, moneytools, …)
admob.calculatorhub.appId=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
admob.calculatorhub.banner=ca-app-pub-XXXXXXXXXXXXXXXX/NNNNNNNNNN
admob.calculatorhub.interstitial=ca-app-pub-…
admob.calculatorhub.rewarded=ca-app-pub-…
admob.calculatorhub.native=ca-app-pub-…
```

## Placement rules implemented

- **Banner**: bottom of the dashboard only; takes no space until loaded; collapses on failure.
- **Native**: one card between dashboard sections, labelled "Ad", styled unlike tool cards.
- **Interstitial**: only when leaving a tool (natural break), at most every 4th exit and 4 minutes apart. Never during typing or calculation.
- **Rewarded**: only from Settings → Premium when the user taps "Watch ad"; grants 24 h ad-free, stated up front.
- Consent (UMP) runs before any ad request; "Ad privacy choices" appears in Settings when required.
- `tagForChildDirectedTreatment = false`, max content rating PG (general-audience apps).
- Premium / ad-free users never load ads.
